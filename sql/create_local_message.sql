USE shanyan_order;

CREATE TABLE IF NOT EXISTS tb_local_message (
    id BIGINT NOT NULL PRIMARY KEY,
    exchange VARCHAR(255) NOT NULL,
    routing_key VARCHAR(255) NOT NULL,
    message_content TEXT NOT NULL,
    status INT NOT NULL DEFAULT 0 COMMENT '0:待发送 1:已发布 2:失败 3:发送中',
    retry_count INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL,
    update_time DATETIME NOT NULL,
    INDEX idx_local_message_relay (status, retry_count, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='本地消息表（事务发件箱模式）';
