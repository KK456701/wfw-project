package com.shanyan.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("tb_local_message")
public class LocalMessage {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String exchange;
    private String routingKey;
    private String messageContent;
    private Integer status; // 0:待发送 1:已发布 2:待重试 3:发送中 4:最终失败
    private Integer retryCount;
    private Date nextRetryTime;
    private String lastError;
    private Date publishedAt;
    private Date createTime;
    private Date updateTime;
}
