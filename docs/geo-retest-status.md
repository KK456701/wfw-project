# GEO 公平性重测记录

## 2026-09-03：本地预检发现结果数量不一致

- 原版本 1 的 MySQL 未复用连接，旧的 36.61% 降幅已撤回。
- 版本 2 测试已改为 MySQL HikariCP 单连接池、Redis Lettuce 共享连接；每轮校验 MySQL 连接 ID，计时前检查结果数量、在线状态、半径和 Top20。
- 本地真实 MySQL 8.4.6 / Redis 7.4.5 Testcontainers 预检失败：在 50 万骑手档位，查询坐标 `(116.3955, 39.9005)` 时，MySQL 返回 20 名在线骑手，现有 Redis 查询只返回 10 名。
- 用固定数据生成公式独立计算，该点最近 100 名骑手中仅 10 名在线；Redis 当前固定截取最近 100 名后过滤心跳，没有继续扩大候选。全局 30% 在线不代表每个局部候选集合都恰好 30% 在线。
- 旧测试只断言“结果非空”，因此没有发现该问题。版本 2 在结果等价校验阶段失败，未发布新性能降幅。

## 修复与验证

- 查询改为 100→200→400… 逐步扩大候选数量，每轮批量读取在线心跳；找到最近 20 名在线骑手或耗尽半径内候选后返回，不扩大搜索半径。
- 增加四个真实 Redis 回归用例：前 100 名仅 10 名在线、连续两次扩查、半径内在线人数不足 20、恰好 100 名全部离线时终止。
- 修复前执行新增测试，前三个用例失败，确认能够复现漏查问题。修复后本地 6 项 Redis 集成测试、11 项 common/rider 单元测试全部通过；完整三档 benchmark 结果待记录。
- 不降低结果数量断言，不筛掉失败查询点；扩查成本计入 Redis 延迟，正式指标只采用 GitHub Runner 报告。

## 本地复现（PowerShell）

准备 JDK 17、Maven 和正在运行的 Docker，在仓库根目录执行。命令只启动临时 MySQL/Redis 容器，不连接业务虚拟机。

```powershell
mvn --batch-mode --no-transfer-progress -pl shanyan-rider -am -Pintegration '-Dit.test=RedisRiderLocationIT' '-Dfailsafe.failIfNoSpecifiedTests=false' verify
mvn --batch-mode --no-transfer-progress -pl shanyan-rider -am -Pbenchmark '-DskipUnitTests=true' '-Dit.test=GeoSearchBenchmarkIT' '-Dfailsafe.failIfNoSpecifiedTests=false' verify
```

本地性能报告位于 `shanyan-rider/target/benchmark/geo-search.{md,json}`，仅用于预检，不替代 GitHub Runner 的正式证据。GitHub 中手动运行 `Reliability and GEO Benchmarks` 工作流可复现完整实验，成功后下载 `benchmark-evidence` artifact；报告包含源代码提交号、运行 ID、连接复用方式、正确性检查和三轮原始指标。
