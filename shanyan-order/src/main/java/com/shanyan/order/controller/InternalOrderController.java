package com.shanyan.order.controller;

import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.result.Result;
import com.shanyan.order.service.OrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/order/internal")
public class InternalOrderController {

    @Autowired
    private OrderService orderService;

    @PostMapping("/{orderId}/assign")
    public Result<OrderAssignmentResult> assignRider(@PathVariable Long orderId,
                                                      @RequestParam Long riderId) {
        return Result.success(orderService.assignRider(orderId, riderId));
    }
}
