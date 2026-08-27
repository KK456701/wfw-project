SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `shanyan_rider` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `shanyan_rider`;

CREATE TABLE IF NOT EXISTS `tb_rider` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `phone` varchar(20) NOT NULL COMMENT '骑手手机号',
  `name` varchar(50) NOT NULL COMMENT '骑手姓名',
  `status` int(11) NOT NULL DEFAULT '0' COMMENT '骑手状态：0-离线，1-在线，2-派单中',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手信息表';

CREATE TABLE IF NOT EXISTS `tb_rider_idempotent` (
  `msg_id` varchar(128) NOT NULL,
  `status` tinyint NOT NULL DEFAULT 0 COMMENT '0:处理中 1:已成功 2:待补偿 3:最终失败',
  `order_id` bigint NOT NULL,
  `rider_id` bigint DEFAULT NULL,
  `event_payload` text NOT NULL,
  `retry_count` int NOT NULL DEFAULT 0,
  `next_retry_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `last_error` varchar(500) DEFAULT NULL,
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`msg_id`),
  KEY `idx_dispatch_retry` (`status`, `next_retry_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消费幂等表';

INSERT INTO `tb_rider` (`id`, `phone`, `name`, `status`) VALUES
(9001, '13800138001', '张三', 1),
(9002, '13800138002', '李四', 1),
(9003, '13800138003', '王五', 1),
(9527, '13800138527', '周星驰', 1);
