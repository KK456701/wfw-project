USE shanyan_account;

CREATE TABLE IF NOT EXISTS `tb_account_idempotent` (
  `xid` varchar(128) NOT NULL COMMENT '全局事务XID',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`xid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账户扣款幂等记录表';