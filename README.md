# 闪燕同城配送平台

这是一个 Vue 3 + Java 17 + Spring Boot/Spring Cloud 的同城配送平台，包含调度前端、网关、订单、账户和骑手服务。

## 开发环境

1. 安装 JDK 17、Maven 3.9+ 和 MySQL 8；如需运行集成测试，再安装并启动 Docker Desktop。
2. 复制环境变量示例：

   ```powershell
   Copy-Item -LiteralPath '.env.example' -Destination '.env'
   ```

3. 编辑 `.env`，配置强随机的 `SHANYAN_JWT_SECRET` 和 `SHANYAN_INTERNAL_SECRET`，不要将 `.env` 提交到 Git。
4. 新环境依次执行 `sql/shanyan.sql`、`sql/shanyan_rider.sql` 和 `sql/insert_test_data.sql`；已有旧数据库只执行 `sql/migrate_20260810_security_reliability.sql` 一次。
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

JaCoCo HTML 报告位于各模块的 `target/site/jacoco/index.html`。GitHub Actions 会在每次 push/PR 自动运行三个独立任务：前端任务执行 `npm ci` 和 Vue 生产构建；后端主任务执行 12 个不连接中间件的 JUnit/Mock 测试、打包、JaCoCo 和 SpotBugs；集成任务用 Testcontainers 执行 6 个真实中间件测试。CodeQL 会做源码安全分析，OWASP Dependency-Check 每周扫描已知依赖漏洞。

### 两层自动化测试

第一层始终运行且速度较快。现有 12 个普通 JUnit 测试通过 Mockito 模拟数据库、Redis 等依赖，不要求 Docker 或虚拟机开机，也不会修改真实数据。

第二层仅在 `integration` Maven Profile 中运行，测试类统一以 `IT` 结尾：

- MySQL：验证账户扣款、业务幂等和异常回滚。
- Redis：验证骑手 GEO 附近查询、在线心跳与 TTL。
- RabbitMQ：验证订单路由、拒绝消息和死信队列。

每个中间件使用独立临时容器，测试结束即销毁，不读取或修改虚拟机数据。测试报告位于各模块的 `target/failsafe-reports`。

当前普通测试的行覆盖率基线仍较低：Common 36%、Account 23.7%、Rider 5%、Order 1.2%。因此暂未设置覆盖率强制门槛；下一步应继续补 Controller 权限和订单 Outbox 消费链路测试，再逐步提高门槛。

OWASP 建议在 GitHub 仓库的 `Settings -> Secrets and variables -> Actions` 中配置 `NVD_API_KEY`，否则首次漏洞库同步可能因公共 API 限流而非常慢。

## 测试账号

新 SQL 脚本中的临时密码仅用于本地开发：

- `admin` / `admin-change-me`
- `test` / `test-change-me`
- `rider9001` / `test-change-me`

首次登录后应立即更换。
