package com.shanyan.account.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("tb_account_idempotent")
public class AccountIdempotent {
    @TableId
    private String bizId;
    private Date createTime;
}