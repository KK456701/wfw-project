package com.shanyan.order.service.impl;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.shanyan.common.result.Result;
import com.shanyan.common.dto.OrderAssignmentResult;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.order.feign.AccountFeignClient;
import io.seata.spring.annotation.GlobalTransactional;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.shanyan.order.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shanyan.order.entity.Order;
import com.shanyan.order.entity.LocalMessage;
import com.shanyan.order.mapper.LocalMessageMapper;
import com.shanyan.order.mapper.OrderMapper;
import com.shanyan.common.validation.AmountValidator;

import java.math.BigDecimal;
import java.util.Date;

@Slf4j
@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements OrderService {

    @Autowired
    private AccountFeignClient accountFeignClient;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private LocalMessageMapper localMessageMapper;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 核心业务：用户点击发单 (不仅要创建订单，还要扣钱)
     * 
     * Seata AT 协调订单与扣款，Sentinel 保护核心下单资源。
     */
    @Override
    @GlobalTransactional(name = "create-order-tx", rollbackFor = Exception.class)
    @Transactional(rollbackFor = Exception.class)
    @SentinelResource(value = "createOrderResource", blockHandler = "createOrderBlockHandler")
    public Result<String> createOrderAndPay(Long userId, BigDecimal amount,
                                            BigDecimal pickupLongitude, BigDecimal pickupLatitude) {
        if (userId == null) {
            throw new IllegalArgumentException("用户 ID 不能为空");
        }
        AmountValidator.validate(amount);
        validateCoordinates(pickupLongitude, pickupLatitude);
        log.info("开始全局事务，XID: {}", io.seata.core.context.RootContext.getXID());
        
        log.info("1. 本地事务：订单微服务 -> 往 shanyan_order 库插入订单流水...");
        Order order = new Order();
        order.setUserId(userId);
        order.setAmount(amount);
        order.setPickupLongitude(pickupLongitude);
        order.setPickupLatitude(pickupLatitude);
        order.setStatus(0); // 0: 待接单
        order.setCreateTime(new Date());
        orderMapper.insert(order);
        log.info("本地订单插入成功！生成的订单ID: {}", order.getId());
        
        log.info("2. RPC调用：订单微服务 -> 账户微服务(跨进程)，准备扣减余额...");
        Result<String> accountResult = accountFeignClient.deductBalance(userId, amount, String.valueOf(order.getId()));

        // 判断 feign 调用是否失败，如果抛出异常，Seata 会利用 undo_log 把刚才第1步创建的订单给回滚（抹除）！
        if (accountResult.getCode() != 200) {
            log.error("扣款失败，即将触发分布式事务回滚！");
            throw new RuntimeException("扣款失败: " + accountResult.getMessage());
        }

        log.info("3. 【优化重构】解决事务双写一致性 -> 落库本地消息表...");
        // 将成功创建的订单当作“待发布消息”插入本地消息表中。
        // 这条消息和上方的 tb_order 处于【同一个本地事务】下，同生共死！
        LocalMessage localMessage = new LocalMessage();
        localMessage.setId(IdWorker.getId());
        localMessage.setExchange("order.event.exchange");
        localMessage.setRoutingKey("order.created");
        OrderCreatedEvent event = new OrderCreatedEvent(
                localMessage.getId(), order.getId(), userId,
                pickupLongitude, pickupLatitude, System.currentTimeMillis());
        localMessage.setMessageContent(toJson(event));
        localMessage.setStatus(0);
        localMessage.setRetryCount(0);
        Date now = new Date();
        localMessage.setNextRetryTime(now);
        localMessage.setCreateTime(now);
        localMessage.setUpdateTime(now);
        localMessageMapper.insert(localMessage);
        
        return Result.success("订单创建并支付成功！消息已安全落库等待调度");
    }

    /**
     * Sentinel 触发限流时的兜底降级方法 (排队人太多，或者请求太快时进入此方法)
     */
    public Result<String> createOrderBlockHandler(Long userId, BigDecimal amount,
                                                   BigDecimal pickupLongitude,
                                                   BigDecimal pickupLatitude,
                                                   BlockException ex) {
        log.warn("当前发单请求过多，触发 Sentinel 限流！被拒绝的用户: {}", userId);
        // 不抛出异常让系统崩溃，而是优雅地返回提示让前端显示“人太多”
        return Result.error(503, "当前遇到发单早高峰或暴雨天气，下单人数过多，请稍后再试！");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderAssignmentResult assignRider(Long orderId, Long riderId) {
        if (orderId == null || riderId == null) {
            throw new IllegalArgumentException("订单 ID 和骑手 ID 不能为空");
        }
        if (orderMapper.assignRider(orderId, riderId) == 1) {
            return new OrderAssignmentResult(OrderAssignmentResult.Status.ASSIGNED, riderId);
        }
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            return new OrderAssignmentResult(OrderAssignmentResult.Status.NOT_FOUND, null);
        }
        if (riderId.equals(order.getRiderId())) {
            return new OrderAssignmentResult(OrderAssignmentResult.Status.ALREADY_ASSIGNED, riderId);
        }
        return new OrderAssignmentResult(OrderAssignmentResult.Status.CONFLICT, order.getRiderId());
    }

    private void validateCoordinates(BigDecimal longitude, BigDecimal latitude) {
        if (longitude == null || latitude == null
                || longitude.compareTo(new BigDecimal("-180")) < 0
                || longitude.compareTo(new BigDecimal("180")) > 0
                || latitude.compareTo(new BigDecimal("-90")) < 0
                || latitude.compareTo(new BigDecimal("90")) > 0) {
            throw new IllegalArgumentException("取件经纬度超出合法范围");
        }
    }

    private String toJson(OrderCreatedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("订单事件序列化失败", exception);
        }
    }
}
