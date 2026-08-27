package com.shanyan.order.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.result.Result;
import com.shanyan.order.entity.Order;

import java.math.BigDecimal;

public interface OrderService extends IService<Order> {

    /**
     * 核心业务：用户点击发单 (不仅要创建订单，还要扣钱)
     */
    Result<String> createOrderAndPay(Long userId, BigDecimal amount,
                                     BigDecimal pickupLongitude, BigDecimal pickupLatitude);

    OrderAssignmentResult assignRider(Long orderId, Long riderId);
}
