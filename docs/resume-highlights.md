# 闪燕项目简历亮点与证据状态

本文只用于维护可核验的简历口径。带 `【待测】` 的内容不能复制到正式简历；GitHub `Reliability and GEO Benchmarks` 工作流成功后，以 `benchmark-evidence` 中的 JSON/Markdown 报告替换占位符。

## 1. 下单一致性与幂等扣款

基于 Seata AT 协调订单创建与账户扣款，以雪花订单 ID 作为扣款业务幂等号，结合 MySQL 唯一键和余额条件更新防止 RPC 重试造成重复扣款；在 32 并发、同一业务号重放 1000 次的 Testcontainers 测试中，余额仅扣减 1 次，重复扣款 0 次。

证据：`AccountIdempotencyBenchmarkIT` 以及工作流产出的 `account-idempotency.json`。在 GitHub 工作流首次成功前，1000 次结果状态为 `【待测】`。

## 2. 可靠事件投递与故障恢复

将订单与待发布事件写入同一数据库事务，基于事务发件箱、Publisher Confirm、mandatory 路由回退及指数退避重试实现至少一次投递，消费端以 `msgId` 唯一键保证业务幂等；在 RabbitMQ 中断 60 秒、积压 1000 条消息的故障演练中，消息丢失 0 条、重复业务执行 0 次，恢复后 `【待测】` 秒完成补发。

证据：`outbox-recovery.json`、`dispatch-idempotency.json`。恢复耗时、0 丢失和 0 重复执行在 GitHub 工作流首次成功前均不得作为已完成结果对外使用。

## 3. LBS 骑手调度闭环

基于 Redis GEO、在线心跳和批量状态过滤实现附近骑手检索，通过 CAS 完成骑手抢占与订单绑定；在 `【待测规模】` 骑手数据集上，查询 P95 由 MySQL 方案的 `【待测】ms` 降至 `【待测】ms`，降低 `【待测】%`。

证据：`geo-search.json` 和 `geo-search.md`。最终优先采用 50 万骑手档位；如果该档 Redis 未取得正向结果，则如实选用数据稳定且有正向收益的档位，或者只描述绝对 P95，不反向包装。

## 面试展开口径

- 指数退避：失败间隔按约 2、4、8、16、32 秒增长，最长 60 秒，并以消息 ID 生成不超过 20% 的确定性抖动，避免大量积压消息在恢复瞬间同时重试。
- Publisher Confirm 只证明 Broker 已接收消息；mandatory return 用于发现无法路由的消息；二者都不代表消费者只执行一次。
- 消费端通过 `msgId` 唯一键把重复投递收敛为一次业务执行，因此准确说法是“至少一次投递、业务效果幂等”。
