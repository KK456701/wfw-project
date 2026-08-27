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
    private Integer status; // 0:处理中 1:已成功 2:待补偿 3:最终失败
    private Long orderId;
    private Long riderId;
    private String eventPayload;
    private Integer retryCount;
    private Date nextRetryTime;
    private String lastError;
    private Date createTime;
    private Date updateTime;
}
