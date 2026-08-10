# 闪燕同城配送平台

这是一个 Java 17 + Spring Boot/Spring Cloud 的多模块微服务项目，包含网关、订单、账户和骑手服务。

## 开发环境

1. 安装 JDK 17、Maven 3.9+ 和 MySQL 8。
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

GitHub 托管的 CI 机器无法访问 `192.168.x.x` 局域网虚拟机。当前 CI 运行不需要中间件的单元测试；后续需要自动化集成测试时，优先使用 Testcontainers 在 CI 内临时启动 MySQL/Redis/RabbitMQ，或部署一台能访问虚拟机的 GitHub self-hosted runner。

RabbitMQ 的 `rider.dispatch.queue` 现在包含死信参数。如果虚拟机里已存在无死信参数的旧队列，需在无待处理消息时删除旧队列，再由骑手服务自动重建。

## 工程质量命令

### 这些概念分别是什么

- **JUnit 测试**：用 Java 写的可自动执行验收条件。例如“负数金额必须报错”，以后有人改坏时测试会立即失败。
- **CI（持续集成）**：每次 push 或提交 Pull Request 时，GitHub 自动在一台干净机器上编译、测试和扫描。它解决“我电脑上可以运行”但仓库中实际已损坏的问题。
- **覆盖率**：JaCoCo 统计测试执行时走过了多少代码行和判断分支。覆盖率高不代表一定没有 Bug，但覆盖率低说明很多关键逻辑从未被自动验证。
- **静态扫描**：不启动应用，直接检查源码或字节码中的危险模式。本项目使用 SpotBugs 和 CodeQL，可以发现空指针、错误 API 用法、注入风险等。
- **依赖漏洞扫描**：对比 Maven 引入的 Spring、Netty、Fastjson 等第三方库版本与已公开 CVE 数据库。它找的是“依赖中的已知漏洞”，与扫描自己业务代码的 SpotBugs/CodeQL 互补。

```powershell
# JUnit 测试 + 打包 + JaCoCo 覆盖率报告
mvn verify

# 额外运行 SpotBugs 静态扫描
mvn -Pquality verify

# OWASP 依赖 CVE 扫描（首次需下载 NVD 数据，可能较慢）
mvn -Psecurity-scan -DskipTests verify
```

JaCoCo HTML 报告位于各模块的 `target/site/jacoco/index.html`。GitHub Actions 会在每次 push/PR 自动构建和测试，CodeQL 会做源码安全分析，OWASP Dependency-Check 每周扫描已知依赖漏洞。

当前 12 个测试是第一批关键回归测试，行覆盖率基线仍较低：Common 36%、Account 23.7%、Rider 5%、Order 1.2%。因此暂未设置覆盖率强制门槛；下一步应补 Controller 权限测试、Outbox/MQ 测试和 Testcontainers 集成测试，再逐步将门槛提高。

OWASP 建议在 GitHub 仓库的 `Settings -> Secrets and variables -> Actions` 中配置 `NVD_API_KEY`，否则首次漏洞库同步可能因公共 API 限流而非常慢。

## 测试账号

新 SQL 脚本中的临时密码仅用于本地开发：

- `admin` / `admin-change-me`
- `test` / `test-change-me`
- `rider9001` / `test-change-me`

首次登录后应立即更换。
