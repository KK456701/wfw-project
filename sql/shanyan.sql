-- 1. 创建订单数据库
CREATE DATABASE IF NOT EXISTS shanyan_order DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE shanyan_order;

-- 订单表
CREATE TABLE `tb_order` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) NOT NULL COMMENT '发件人ID',
  `rider_id` bigint(20) DEFAULT NULL COMMENT '接单骑手ID',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0:待接单 1:已接单 2:配送中 3:已完成 4:已取消',
  `amount` decimal(10,2) NOT NULL COMMENT '订单金额',
  `pickup_longitude` decimal(9,6) DEFAULT NULL COMMENT '取件经度',
  `pickup_latitude` decimal(8,6) DEFAULT NULL COMMENT '取件纬度',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `tb_local_message` (
  `id` bigint NOT NULL,
  `exchange` varchar(255) NOT NULL,
  `routing_key` varchar(255) NOT NULL,
  `message_content` text NOT NULL,
  `status` int NOT NULL DEFAULT 0 COMMENT '0:待发送 1:已发布 2:待重试 3:发送中 4:最终失败',
  `retry_count` int NOT NULL DEFAULT 0,
  `next_retry_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `last_error` varchar(500) DEFAULT NULL,
  `published_at` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_local_message_relay` (`status`, `next_retry_time`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Seata AT 模式必须的回滚日志表 (订单库)
CREATE TABLE `undo_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `branch_id` bigint(20) NOT NULL,
  `xid` varchar(100) NOT NULL,
  `context` varchar(128) NOT NULL,
  `rollback_info` longblob NOT NULL,
  `log_status` int(11) NOT NULL,
  `log_created` datetime NOT NULL,
  `log_modified` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_undo_log` (`xid`,`branch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 2. 创建账户数据库
CREATE DATABASE IF NOT EXISTS shanyan_account DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE shanyan_account;

-- 账户余额表
CREATE TABLE `tb_account` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `username` varchar(50) NOT NULL COMMENT '登录账号',
  `password` varchar(100) NOT NULL COMMENT 'BCrypt 密码摘要',
  `role` varchar(20) NOT NULL DEFAULT 'USER' COMMENT 'USER/ADMIN/RIDER',
  `balance` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '余额',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`),
  UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `tb_account_idempotent` (
  `biz_id` varchar(128) NOT NULL COMMENT '业务唯一流水号',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`biz_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 初始化一个测试用户 (拥有 100 块钱)
INSERT INTO `tb_account` (`user_id`, `username`, `password`, `role`, `balance`) VALUES
(1001, 'admin', '$2b$10$L00XuFMwPXMijh28I0f11ODsfcY5lXNtEiTU0JXHkIWgzXJ/OIqHC', 'ADMIN', 100.00);

-- Seata AT 模式必须的回滚日志表 (账户库)
CREATE TABLE `undo_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `branch_id` bigint(20) NOT NULL,
  `xid` varchar(100) NOT NULL,
  `context` varchar(128) NOT NULL,
  `rollback_info` longblob NOT NULL,
  `log_status` int(11) NOT NULL,
  `log_created` datetime NOT NULL,
  `log_modified` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_undo_log` (`xid`,`branch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
