-- 仅对已按旧脚本建库的环境执行一次；新环境直接使用最新建表脚本。
USE shanyan_account;

ALTER TABLE tb_account MODIFY COLUMN password VARCHAR(100) NOT NULL;
ALTER TABLE tb_account ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER' AFTER password;
ALTER TABLE tb_account ADD UNIQUE KEY uk_username (username);
UPDATE tb_account SET password = '$2b$10$L00XuFMwPXMijh28I0f11ODsfcY5lXNtEiTU0JXHkIWgzXJ/OIqHC',
role = 'ADMIN' WHERE username = 'admin';
UPDATE tb_account SET password = '$2b$10$MnGtll2QocqE2xJ0l4QeAeVolmX3HRwCfar7GcyRb7kuo3G4/b51y'
WHERE username IN ('test', 'user1', 'user2', 'rider9001');
UPDATE tb_account SET role = 'RIDER' WHERE username = 'rider9001';
ALTER TABLE tb_account_idempotent CHANGE COLUMN xid biz_id VARCHAR(128) NOT NULL
COMMENT '业务唯一流水号(如订单ID)';

USE shanyan_order;

ALTER TABLE tb_local_message MODIFY COLUMN status INT NOT NULL DEFAULT 0
COMMENT '0:待发送 1:已发布 2:失败 3:发送中';
ALTER TABLE tb_local_message ADD INDEX idx_local_message_relay (status, retry_count, create_time);

USE shanyan_rider;

ALTER TABLE tb_rider_idempotent ADD COLUMN status TINYINT NOT NULL DEFAULT 0 AFTER msg_id;
ALTER TABLE tb_rider_idempotent ADD COLUMN update_time DATETIME NOT NULL AFTER create_time;
