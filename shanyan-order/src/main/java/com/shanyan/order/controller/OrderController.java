package com.shanyan.order.controller;

import com.shanyan.common.result.Result;
import com.shanyan.order.dto.CreateOrderRequest;
import com.shanyan.order.entity.Order;
import com.shanyan.order.mapper.LocalMessageMapper;
import com.shanyan.order.service.OrderService;
import com.shanyan.common.context.UserContextHolder;
import com.shanyan.common.exception.ForbiddenException;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/order/api")
@Validated
public class OrderController {

    @Autowired
    private OrderService orderService;

    @Autowired
    private LocalMessageMapper localMessageMapper;

    /**
     * 用户的点击【去发单】的请求接口
     */
    @PostMapping("/create")
    public ResponseEntity<Result<String>> createOrder(@Valid @RequestBody CreateOrderRequest request) {
        // 用户身份由网关验签后写入受保护的内部请求头，再由拦截器放入线程上下文。
        Long userId = UserContextHolder.getUserId();
        
        // 调用包含 Seata 分布式事务和 Sentinel 熔断保护的核心 Service 方法
        Result<String> result = orderService.createOrderAndPay(
                userId, request.amount(), request.pickupLongitude(), request.pickupLatitude());
        return ResponseEntity.status(result.getCode()).body(result);
    }

    @PostMapping("/outbox/{messageId}/replay")
    public Result<Boolean> replayOutboxMessage(@PathVariable Long messageId) {
        requireAdmin();
        return Result.success(localMessageMapper.replay(messageId, new java.util.Date()) == 1);
    }

    /**
     * [规范CRUD接口] 分页/列表查询订单
     */
    @GetMapping("/list")
    public Result<List<Order>> listOrders() {
        Long userId = requireUser();
        if (UserContextHolder.isAdmin()) {
            return Result.success(orderService.list());
        }
        return Result.success(orderService.lambdaQuery().eq(Order::getUserId, userId).list());
    }

    /**
     * [规范CRUD接口] 根据ID获取订单详情
     */
    @GetMapping("/{id}")
    public Result<Order> getOrderById(@PathVariable("id") Long id) {
        Order order = orderService.getById(id);
        assertOrderOwner(order);
        return Result.success(order);
    }

    /**
     * [规范CRUD接口] 更新订单状态
     */
    @PostMapping("/update")
    public Result<Boolean> updateOrder(@RequestBody Order order) {
        requireAdmin();
        return Result.success(orderService.updateById(order));
    }

    /**
     * [规范CRUD接口] 根据ID物理或逻辑删除订单
     */
    @DeleteMapping("/{id}")
    public Result<Boolean> deleteOrderById(@PathVariable("id") Long id) {
        requireAdmin();
        return Result.success(orderService.removeById(id));
    }

    private Long requireUser() {
        Long userId = UserContextHolder.getUserId();
        if (userId == null) {
            throw new ForbiddenException("缺少用户上下文");
        }
        return userId;
    }

    private void assertOrderOwner(Order order) {
        Long userId = requireUser();
        if (order != null && !UserContextHolder.isAdmin() && !userId.equals(order.getUserId())) {
            throw new ForbiddenException("无权查看其他用户的订单");
        }
    }

    private void requireAdmin() {
        if (!UserContextHolder.isAdmin()) {
            throw new ForbiddenException("该操作仅限管理员");
        }
    }
}
