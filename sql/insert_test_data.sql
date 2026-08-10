USE shanyan_account;

INSERT IGNORE INTO `tb_account` (`user_id`, `username`, `password`, `balance`) VALUES 
(1001, 'admin', '123', 10000.00),
(1002, 'test', '123', 5000.00),
(1003, 'user1', '123', 1000.00),
(1004, 'user2', '123', 100.00);

UPDATE `tb_account` SET `balance` = 10000.00, `password` = '123' WHERE `username` = 'admin';


USE shanyan_rider;

INSERT IGNORE INTO `tb_rider` (`id`, `phone`, `name`, `status`) VALUES 
(9001, '13800138001', '张三', 1),
(9002, '13800138002', '李四', 1),
(9003, '13800138003', '王五', 1),
(9527, '13800138527', '周星驰', 1);

-- 清理测试数据相关的表，方便从头开始观察整个流转
TRUNCATE TABLE `tb_rider_idempotent`;

USE shanyan_order;
TRUNCATE TABLE `tb_order`;
TRUNCATE TABLE `tb_local_message`;