USE shanyan_account;
ALTER TABLE tb_account_idempotent CHANGE COLUMN xid biz_id VARCHAR(128) NOT NULL COMMENT '业务唯一流水号(如订单ID)';
