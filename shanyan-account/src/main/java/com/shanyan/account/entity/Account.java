package com.shanyan.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("tb_account")
public class Account {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String username;
    @JsonIgnore
    @ToString.Exclude
    private String password;
    private String role;
    private BigDecimal balance;
}
