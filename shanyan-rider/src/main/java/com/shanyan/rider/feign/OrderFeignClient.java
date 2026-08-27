package com.shanyan.rider.feign;

import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "shanyan-order", path = "/order/internal")
public interface OrderFeignClient {

    @PostMapping("/{orderId}/assign")
    Result<OrderAssignmentResult> assignRider(@PathVariable("orderId") Long orderId,
                                               @RequestParam("riderId") Long riderId);
}
