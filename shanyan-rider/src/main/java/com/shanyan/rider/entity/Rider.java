package com.shanyan.rider.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("tb_rider")
public class Rider {

    /**主键 (采用分布式雪花算法，防止业务规模数据泄露与为分库分表做准备)*/
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**骑手手机号*/
    private String phone;

    /**骑手姓名*/
    private String name;

    /**骑手状态：0-离线，1-在线，2-派单中*/
    private Integer status;
}
