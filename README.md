# 闪燕同城配送平台

这是一个 Vue 3 + Java 17 + Spring Boot/Spring Cloud 的同城配送平台，包含调度前端、网关、订单、账户和骑手服务。

## 开发环境

1. 安装 JDK 17、Maven 3.9+ 和 MySQL 8；如需运行集成测试，再安装并启动 Docker Desktop。
2. 复制环境变量示例：

   ```powershell
   Copy-Item -LiteralPath '.env.example' -Destination '.env'
   ```

3. 编辑 `.env`，配置强随机的 `SHANYAN_JWT_SECRET` 和 `SHANYAN_INTERNAL_SECRET`，不要将 `.env` 提交到 Git。
4. 新环境依次执行 `sql/shanyan.sql`、`sql/shanyan_rider.sql` 和 `sql/insert_test_data.sql`；已有旧数据库按日期依次执行 `sql/migrate_20260810_security_reliability.sql`、`sql/migrate_20260827_dispatch_reliability.sql`，每个迁移只执行一次。
5. 先构建并安装公共模块：

   ```powershell
   mvn verify
   mvn install -DskipTests
   ```

6. 分别在四个终端中启动：

   ```powershell
   mvn -f '.\shanyan-account\pom.xml' spring-boot:run
   mvn -f '.\shanyan-order\pom.xml' spring-boot:run
   mvn -f '.\shanyan-rider\pom.xml' spring-boot:run
   mvn -f '.\shanyan-gateway\pom.xml' spring-boot:run
   ```

7. 启动 Vue 3 调度前端：

   ```powershell
   Set-Location -LiteralPath '.\shanyan-web'
   npm ci
   npm run dev
   ```

   浏览器打开 `http://127.0.0.1:5173`。开发服务器会把 `/api` 请求代理到 `http://localhost:8080` 网关；如果后端尚未启动，可以点击“进入演示工作台”，演示数据只保存在当前页面内。

   生产构建使用：

   ```powershell
   npm run build
   ```

   构建结果位于 `shanyan-web/dist`，部署时需由反向代理将 `/api` 转发到网关。

## 使用虚拟机中的中间件

不需要把 Redis、Nacos、RabbitMQ、Seata 搬回 Windows。应用默认支持“外部中间件”模式，只需在本地 `.env` 中指向虚拟机 IP。例如虚拟机是 `192.168.100.128`：

```properties
SHANYAN_NACOS_ADDR=192.168.100.128:8848
SHANYAN_SEATA_ADDR=192.168.100.128:8091
SHANYAN_SENTINEL_ADDR=192.168.100.128:8858
SHANYAN_RABBITMQ_HOST=192.168.100.128
SHANYAN_REDIS_HOST=192.168.100.128
```

MySQL 也在虚拟机时，再配置三个 JDBC URL：

```properties
SHANYAN_ACCOUNT_DB_URL=jdbc:mysql://192.168.100.128:3306/shanyan_account?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai
SHANYAN_ORDER_DB_URL=jdbc:mysql://192.168.100.128:3306/shanyan_order?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai
SHANYAN_RIDER_DB_URL=jdbc:mysql://192.168.100.128:3306/shanyan_rider?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai
```

Windows 上可先检查端口：

```powershell
Test-NetConnection -ComputerName '192.168.100.128' -Port 8848
Test-NetConnection -ComputerName '192.168.100.128' -Port 6379
Test-NetConnection -ComputerName '192.168.100.128' -Port 5672
Test-NetConnection -ComputerName '192.168.100.128' -Port 8091
```

虚拟机端需确保服务监听局域网网卡、防火墙仅允许开发机访问，并为 Redis、RabbitMQ、Nacos 配置密码。如果中间件已在虚拟机启动，不要再用本项目的 Docker Compose 启动同名实例。

GitHub 托管的 CI 机器无法访问 `192.168.x.x` 局域网虚拟机，因此自动化测试不会连接这些开发环境实例。普通 CI 用 Mock 隔离外部依赖；集成测试则由 Testcontainers 在 GitHub Runner 内临时启动 MySQL、Redis 和 RabbitMQ，测试结束后自动销毁。只有确实需要验证虚拟机内 Nacos、Seata 等整套环境时，才考虑部署一台能访问该虚拟机的 GitHub self-hosted runner。

RabbitMQ 的 `rider.dispatch.queue` 现在包含死信参数。如果虚拟机里已存在无死信参数的旧队列，需在无待处理消息时删除旧队列，再由骑手服务自动重建。

## 核心业务闭环

下单接口现在接收金额和真实取件坐标。订单服务在 Seata 全局事务中完成订单创建与账户扣款，并在订单本地事务中同时写入结构化 Outbox 事件。中继任务收到 RabbitMQ Publisher Confirm 且确认消息已路由后，才把事件标记为已发布。

骑手服务消费事件后，通过 Redis GEO 查询 3 公里内候选骑手，每轮批量读取在线心跳；在线候选不足 20 名时按 100→200→400… 扩查，直到找到 20 名或耗尽半径内候选。随后通过数据库条件更新抢占骑手，再调用订单内部接口执行 `待接单 -> 已接单` 的 CAS 绑定。多个实例并发处理时，只有一个骑手能够成功占用并绑定订单；没有可用骑手时，消费记录进入补偿队列并延迟重试。

Outbox 和派单补偿均采用指数退避：前几次等待约为 `2s、4s、8s、16s、32s`，附加不超过 20% 的确定性抖动，最长等待 60 秒。连续失败 10 次后转为最终失败，避免无限重试持续压垮故障中的服务。Outbox 最终失败记录可由管理员调用 `POST /order/api/outbox/{messageId}/replay` 重放。

消息链路的准确语义是“至少一次投递 + 消费端业务幂等”，不是无法证明的“消息只投递一次”。即使 Publisher Confirm 超时造成 RabbitMQ 重复投递，`msgId` 主键也会阻止重复派单。

### 下单接口

`POST /order/api/create` 使用 JSON 请求体：

```json
{
  "amount": 36.80,
  "pickupLongitude": 116.397000,
  "pickupLatitude": 39.908000
}
```

`POST /order/internal/{orderId}/assign?riderId=9001` 仅供携带内部服务密钥的骑手服务调用，网关会隐藏该路径。

## 工程质量命令

### 这些概念分别是什么

- **JUnit 测试**：用 Java 写的可自动执行验收条件。例如“负数金额必须报错”，以后有人改坏时测试会立即失败。
- **CI（持续集成）**：每次 push 或提交 Pull Request 时，GitHub 自动分配一台临时的托管 Runner，在干净环境中编译、测试和扫描；任务结束后该 Runner 被回收。它解决“我电脑上可以运行”但仓库中实际已损坏的问题。
- **覆盖率**：JaCoCo 统计测试执行时走过了多少代码行和判断分支。覆盖率高不代表一定没有 Bug，但覆盖率低说明很多关键逻辑从未被自动验证。
- **静态扫描**：不启动应用，直接检查源码或字节码中的危险模式。本项目使用 SpotBugs 和 CodeQL，可以发现空指针、错误 API 用法、注入风险等。
- **依赖漏洞扫描**：对比 Maven 引入的 Spring、Netty、Fastjson 等第三方库版本与已公开 CVE 数据库。它找的是“依赖中的已知漏洞”，与扫描自己业务代码的 SpotBugs/CodeQL 互补。

```powershell
# JUnit 测试 + 打包 + JaCoCo 覆盖率报告
mvn verify

# 额外运行 SpotBugs 静态扫描
mvn -Pquality verify

# Testcontainers 集成测试；需要本机 Docker 正在运行
mvn -Pintegration -DskipUnitTests=true verify

# OWASP 依赖 CVE 扫描（首次需下载 NVD 数据，可能较慢）
mvn -Psecurity-scan -DskipTests verify
```

JaCoCo HTML 报告位于各模块的 `target/site/jacoco/index.html`。GitHub Actions 会在每次 push/PR 自动运行三个独立任务：前端任务执行 `npm ci` 和 Vue 生产构建；后端主任务执行 19 个不连接中间件的 JUnit/Mock 测试、打包、JaCoCo 和 SpotBugs；集成任务用 Testcontainers 执行 11 个真实中间件测试。CodeQL 会做源码安全分析，OWASP Dependency-Check 每周扫描已知依赖漏洞。

### 两层自动化测试

第一层始终运行且速度较快。现有 19 个普通 JUnit 测试通过 Mockito 模拟数据库、Redis 等依赖，不要求 Docker 或虚拟机开机，也不会修改真实数据。

第二层仅在 `integration` Maven Profile 中运行，测试类统一以 `IT` 结尾：

- MySQL：验证账户扣款、业务幂等和异常回滚。
- Redis：验证骑手 GEO 附近查询、在线心跳与 TTL。
- RabbitMQ：验证订单路由、拒绝消息和死信队列。
- Outbox：验证 Publisher Confirm 成功状态和 mandatory 路由失败退避。
- 派单消费：验证重复消息只执行一次业务，以及无骑手后的补偿恢复。

每个中间件使用独立临时容器，测试结束即销毁，不读取或修改虚拟机数据。测试报告位于各模块的 `target/failsafe-reports`。

### 可复现故障与性能实测

仓库的 `Reliability and GEO Benchmarks` 工作流可手动运行，也会在 benchmark 脚本首次提交时自动运行。它在 GitHub 临时 Runner 中执行四组独立实验：

- 32 并发重放同一扣款业务号 1000 次；
- RabbitMQ 中断 60 秒后恢复 1000 条 Outbox 积压消息；
- 1000 条唯一派单事件各重复投递一次，验证重复业务执行数；
- 1万、10万、50万骑手规模下，比较 Redis GEO 与 MySQL 连接池 + 索引边界框 + 球面距离查询。两端均复用连接，计时前校验返回结果，QPS 仅为单线程顺序查询观测值。

GEO 每档每轮各执行 100 次预热、1000 次正式查询，共 3 轮，报告 P50/P95/P99 和顺序查询 QPS，最终数字取三轮中位数。报告会上传为 `benchmark-evidence` artifact、展示在 Actions Summary 中，并在全部实验成功后提交到 `docs/benchmark-results/latest`（Markdown、JSON 和 Runner 环境信息）；失败运行不会覆盖上一份成功证据。共享 Runner 的绝对性能会波动，因此简历数字必须引用某次具体报告，不能根据代码预估。

本地 Docker 可用时也能执行相同实验：

```powershell
mvn -Pbenchmark -DskipUnitTests=true verify
```

报告位于各模块的 `target/benchmark`。普通 `integration` Profile 会排除这些长耗时实验。

覆盖率会随本次新增测试重新统计，因此暂不在文档中固定旧百分比，也不设置强制门槛；以每次 CI 上传的 JaCoCo 报告为准，待核心链路覆盖稳定后再逐步设置门槛。

OWASP 建议在 GitHub 仓库的 `Settings -> Secrets and variables -> Actions` 中配置 `NVD_API_KEY`，否则首次漏洞库同步可能因公共 API 限流而非常慢。

## 测试账号

新 SQL 脚本中的临时密码仅用于本地开发：

- `admin` / `admin-change-me`
- `test` / `test-change-me`
- `rider9001` / `test-change-me`

首次登录后应立即更换。
