USE shanyan_account;

CREATE TABLE IF NOT EXISTS `tb_account_idempotent` (
  `biz_id` varchar(128) NOT NULL COMMENT '业务唯一流水号(如订单ID)',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`biz_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账户扣款幂等记录表';
