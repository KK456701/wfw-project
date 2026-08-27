package com.shanyan.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shanyan.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {

    @Update("UPDATE tb_order SET rider_id = #{riderId}, status = 1 " +
            "WHERE id = #{orderId} AND status = 0 AND rider_id IS NULL")
    int assignRider(@Param("orderId") Long orderId, @Param("riderId") Long riderId);
}
