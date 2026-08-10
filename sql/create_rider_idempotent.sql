USE shanyan_rider;

CREATE TABLE IF NOT EXISTS tb_rider_idempotent (
    msg_id VARCHAR(128) NOT NULL PRIMARY KEY,
    create_time DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手微服务MQ消费防重幂等表';
