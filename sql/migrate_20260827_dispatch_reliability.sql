-- 已执行过旧版建表脚本的环境只运行一次；全新环境直接使用 shanyan.sql 和 shanyan_rider.sql。
USE shanyan_order;

ALTER TABLE tb_order
    ADD COLUMN pickup_longitude DECIMAL(9,6) DEFAULT NULL COMMENT '取件经度' AFTER amount,
    ADD COLUMN pickup_latitude DECIMAL(8,6) DEFAULT NULL COMMENT '取件纬度' AFTER pickup_longitude;

ALTER TABLE tb_local_message
    DROP INDEX idx_local_message_relay,
    ADD COLUMN next_retry_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP AFTER retry_count,
    ADD COLUMN last_error VARCHAR(500) DEFAULT NULL AFTER next_retry_time,
    ADD COLUMN published_at DATETIME DEFAULT NULL AFTER last_error,
    ADD INDEX idx_local_message_relay (status, next_retry_time, create_time);

UPDATE tb_local_message SET next_retry_time = COALESCE(update_time, create_time, NOW());
UPDATE tb_local_message
SET status = 4,
    last_error = 'legacy text payload cannot be retried as a structured dispatch event',
    update_time = NOW()
WHERE status IN (0, 2, 3) AND JSON_VALID(message_content) = 0;

USE shanyan_rider;

ALTER TABLE tb_rider_idempotent
    ADD COLUMN order_id BIGINT DEFAULT NULL AFTER status,
    ADD COLUMN rider_id BIGINT DEFAULT NULL AFTER order_id,
    ADD COLUMN event_payload TEXT DEFAULT NULL AFTER rider_id,
    ADD COLUMN retry_count INT NOT NULL DEFAULT 0 AFTER event_payload,
    ADD COLUMN next_retry_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP AFTER retry_count,
    ADD COLUMN last_error VARCHAR(500) DEFAULT NULL AFTER next_retry_time,
    ADD INDEX idx_dispatch_retry (status, next_retry_time);

-- 旧格式消息无法安全还原为结构化事件，保留幂等记录但不参与自动补偿。
UPDATE tb_rider_idempotent SET status = 1 WHERE event_payload IS NULL;
