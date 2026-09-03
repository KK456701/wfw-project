# 闪燕项目简历亮点与证据状态

本文只维护可核验的简历口径。下列数据来自 2026-09-03 的 [GitHub benchmark 运行 33733040052](https://github.com/KK456701/wfw-project/actions/runs/33733040052)，测试代码提交为 `2171750`。本次原始 Markdown、JSON 和 Runner 环境信息固定保存在 [证据提交 85caea6](https://github.com/KK456701/wfw-project/tree/85caea6/docs/benchmark-results/latest)；[`benchmark-results/latest`](benchmark-results/latest) 会随之后的成功运行更新。

## 1. 下单一致性与幂等扣款

基于 Seata AT 协调订单创建与账户扣款，以雪花订单 ID 作为扣款业务幂等号，结合 MySQL 唯一键和余额条件更新防止 RPC 重试造成重复扣款；在 32 并发、同一业务号重放 1000 次的 Testcontainers 测试中，余额仅扣减 1 次，重复扣款 0 次。

证据：`AccountIdempotencyBenchmarkIT` 与 [`account-idempotency.json`](benchmark-results/latest/account-idempotency.json)；本次实测总耗时 1.470 秒，最终余额 99.00 元。

## 2. 可靠事件投递与故障恢复

将订单与待发布事件写入同一数据库事务，基于事务发件箱、Publisher Confirm、mandatory 路由回退及指数退避重试实现至少一次投递，消费端以 `msgId` 唯一键保证业务幂等；在 RabbitMQ 中断 60 秒、积压 1000 条消息的故障演练中，消息丢失 0 条，恢复后 5.239 秒完成补发；另以 1000 条唯一事件各重复投递 1 次，2000 次投递仅触发 1000 次业务执行，重复业务执行 0 次。

证据：[`outbox-recovery.json`](benchmark-results/latest/outbox-recovery.json) 与 [`dispatch-idempotency.json`](benchmark-results/latest/dispatch-idempotency.json)。故障恢复和重复消费是两组独立实验，面试时不得表述为同一条端到端故障用例。

## 3. LBS 骑手调度闭环

基于 Redis GEO、批量心跳过滤与候选扩查实现附近骑手检索，通过 CAS 完成骑手抢占与订单绑定；在 GitHub Runner 的 50 万骑手、30% 在线数据集测试中，相较 MySQL 连接池与索引边界框距离查询方案，查询 P95 由 28.759ms 降至 24.614ms，降低 14.41%。

证据与边界：[`geo-search.json`](benchmark-results/latest/geo-search.json)，版本 2、并发度 1、每轮预热 100 次和测量 1000 次、三轮指标中位数；两端均复用连接。50 万档位 100 个查询点全部通过数量和 1m 容差下的 Top20 校验，其中 79 个精确 ID 集合一致。此结果仅对应本次 Runner 和数据分布，不是生产容量或跨环境的普遍性能保证；本地同组测试的 50 万档位 Redis 更慢，已在 [`geo-retest-status.md`](geo-retest-status.md) 如实记录。旧版 36.61% 及其 QPS 对比不再采用。

## 面试展开口径

- 指数退避：失败间隔按约 2、4、8、16、32 秒增长，最长 60 秒，并以消息 ID 生成不超过 20% 的确定性抖动，避免大量积压消息在恢复瞬间同时重试。
- Publisher Confirm 只证明 Broker 已接收消息；mandatory return 用于发现无法路由的消息；二者都不代表消费者只执行一次。
- 消费端通过 `msgId` 唯一键把重复投递收敛为一次业务执行，因此准确说法是“至少一次投递、业务效果幂等”。
