# 闪燕项目简历亮点与证据状态

本文只维护可核验的简历口径。下列数据来自 GitHub 托管 Runner 的 `Reliability and GEO Benchmarks` 工作流，原始 Markdown、JSON 和 Runner 环境信息保存在 [`benchmark-results/latest`](benchmark-results/latest)。

## 1. 下单一致性与幂等扣款

基于 Seata AT 协调订单创建与账户扣款，以雪花订单 ID 作为扣款业务幂等号，结合 MySQL 唯一键和余额条件更新防止 RPC 重试造成重复扣款；在 32 并发、同一业务号重放 1000 次的 Testcontainers 测试中，余额仅扣减 1 次，重复扣款 0 次。

证据：`AccountIdempotencyBenchmarkIT` 与 [`account-idempotency.json`](benchmark-results/latest/account-idempotency.json)；本次实测总耗时 1.608 秒，最终余额 99.00 元。

## 2. 可靠事件投递与故障恢复

将订单与待发布事件写入同一数据库事务，基于事务发件箱、Publisher Confirm、mandatory 路由回退及指数退避重试实现至少一次投递，消费端以 `msgId` 唯一键保证业务幂等；在 RabbitMQ 中断 60 秒、积压 1000 条消息的故障演练中，消息丢失 0 条，恢复后 5.870 秒完成补发；另以 1000 条唯一事件各重复投递 1 次，2000 次投递仅触发 1000 次业务执行，重复业务执行 0 次。

证据：[`outbox-recovery.json`](benchmark-results/latest/outbox-recovery.json) 与 [`dispatch-idempotency.json`](benchmark-results/latest/dispatch-idempotency.json)。故障恢复和重复消费是两组独立实验，面试时不得表述为同一条端到端故障用例。

## 3. LBS 骑手调度闭环

基于 Redis GEO、在线心跳和批量状态过滤实现附近骑手检索，通过 CAS 完成骑手抢占与订单绑定；在 50 万骑手、30% 在线的数据集上，查询 P95 由 MySQL 边界框 + Haversine 方案的 33.440ms 降至 21.199ms，降低 36.61%，查询吞吐量由 30.6 QPS 提升至 72.6 QPS。

证据：[`geo-search.json`](benchmark-results/latest/geo-search.json) 与 [`geo-search.md`](benchmark-results/latest/geo-search.md)。每档 100 次预热、1000 次正式查询、共 3 轮，上述数据取三轮中位数。

## 面试展开口径

- 指数退避：失败间隔按约 2、4、8、16、32 秒增长，最长 60 秒，并以消息 ID 生成不超过 20% 的确定性抖动，避免大量积压消息在恢复瞬间同时重试。
- Publisher Confirm 只证明 Broker 已接收消息；mandatory return 用于发现无法路由的消息；二者都不代表消费者只执行一次。
- 消费端通过 `msgId` 唯一键把重复投递收敛为一次业务执行，因此准确说法是“至少一次投递、业务效果幂等”。
