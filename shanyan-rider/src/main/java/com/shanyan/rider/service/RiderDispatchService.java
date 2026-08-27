package com.shanyan.rider.service;

import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.common.result.Result;
import com.shanyan.rider.feign.OrderFeignClient;
import com.shanyan.rider.mapper.RiderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
public class RiderDispatchService {

    @Autowired
    private RiderLocationService riderLocationService;

    @Autowired
    private RiderMapper riderMapper;

    @Autowired
    private OrderFeignClient orderFeignClient;

    public Long dispatch(OrderCreatedEvent event) {
        List<String> candidates = riderLocationService.getNearbyRiders(
                event.pickupLongitude().doubleValue(),
                event.pickupLatitude().doubleValue(), 3.0);
        for (String candidate : candidates) {
            Long riderId;
            try {
                riderId = Long.valueOf(candidate);
            } catch (NumberFormatException exception) {
                log.warn("忽略非法骑手 ID: {}", candidate);
                continue;
            }
            if (riderMapper.claimForDispatch(riderId) == 0) {
                continue;
            }
            try {
                Result<OrderAssignmentResult> result = orderFeignClient.assignRider(event.orderId(), riderId);
                if (result == null || result.getCode() != 200 || result.getData() == null) {
                    throw new IllegalStateException("订单绑定接口返回异常");
                }
                OrderAssignmentResult assignment = result.getData();
                if ((assignment.status() == OrderAssignmentResult.Status.ASSIGNED
                        || assignment.status() == OrderAssignmentResult.Status.ALREADY_ASSIGNED)
                        && riderId.equals(assignment.riderId())) {
                    return riderId;
                }
                if (assignment.status() == OrderAssignmentResult.Status.NOT_FOUND) {
                    throw new IllegalStateException("订单不存在: " + event.orderId());
                }
                riderMapper.releaseDispatch(riderId);
                if (assignment.status() == OrderAssignmentResult.Status.CONFLICT
                        && assignment.riderId() != null) {
                    return assignment.riderId();
                }
            } catch (RuntimeException exception) {
                riderMapper.releaseDispatch(riderId);
                throw exception;
            }
        }
        return null;
    }
}
