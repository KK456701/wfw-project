USE shanyan_account;

/* 考虑到重复执行，这里直接增加字段 */
ALTER TABLE tb_account ADD COLUMN username VARCHAR(50) COMMENT '登录账号' AFTER user_id;
ALTER TABLE tb_account ADD COLUMN password VARCHAR(100) COMMENT 'BCrypt 密码摘要' AFTER username;
ALTER TABLE tb_account ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER' COMMENT '角色' AFTER password;

/* 给已经存在的测试数据（比如1001、1002）更新一个默认的登录账号 */
UPDATE tb_account SET username = 'admin' WHERE user_id = 1001;
UPDATE tb_account SET username = 'test' WHERE user_id = 1002;
