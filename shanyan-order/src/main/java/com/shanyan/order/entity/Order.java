package com.shanyan.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

@Data
@TableName("tb_order")
public class Order {
    // 采用分布式雪花算法生成全局唯一ID，替代单机自增主键
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long riderId;
    private Integer status; // 0:待接单 1:已接单 2:配送中 3:已完成 4:已取消
    private BigDecimal amount;
    private BigDecimal pickupLongitude;
    private BigDecimal pickupLatitude;
    private Date createTime;
}
