package com.shanyan.rider.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("tb_rider_idempotent")
public class RiderIdempotent {
    @TableId
    private String msgId;
    private Date createTime;
}