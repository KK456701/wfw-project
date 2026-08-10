USE shanyan_rider;

CREATE TABLE IF NOT EXISTS tb_rider_idempotent (
    msg_id VARCHAR(128) NOT NULL PRIMARY KEY,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0:处理中 1:已成功',
    create_time DATETIME NOT NULL,
    update_time DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手微服务MQ消费防重幂等表';
