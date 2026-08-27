USE shanyan_rider;

CREATE TABLE IF NOT EXISTS tb_rider_idempotent (
    msg_id VARCHAR(128) NOT NULL PRIMARY KEY,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0:处理中 1:已成功 2:待补偿 3:最终失败',
    order_id BIGINT NOT NULL,
    rider_id BIGINT DEFAULT NULL,
    event_payload TEXT NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_error VARCHAR(500) DEFAULT NULL,
    create_time DATETIME NOT NULL,
    update_time DATETIME NOT NULL,
    INDEX idx_dispatch_retry (status, next_retry_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手微服务MQ消费防重幂等表';
