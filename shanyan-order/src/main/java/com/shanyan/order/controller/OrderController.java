package com.shanyan.order.controller;

import com.shanyan.common.result.Result;
import com.shanyan.order.entity.Order;
import com.shanyan.order.service.OrderService;
import com.shanyan.common.context.UserContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/order/api")
public class OrderController {

    @Autowired
    private OrderService orderService;

    /**
     * 用户的点击【去发单】的请求接口
     */
    @PostMapping("/create")
    public Result<String> createOrder(@RequestParam("amount") BigDecimal amount) {
        // [极度高斯逼格] 不再需要从方法参数里接 @RequestParam("userId")
        // 直接从当前线程内存里强行拿！这才是无侵入传参！
        Long userId = UserContextHolder.getUserId();
        
        // 调用包含 Seata 分布式事务和 Sentinel 熔断保护的核心 Service 方法
        return orderService.createOrderAndPay(userId, amount);
    }

    /**
     * [规范CRUD接口] 分页/列表查询订单
     */
    @GetMapping("/list")
    public Result<List<Order>> listOrders() {
        return Result.success(orderService.list());
    }

    /**
     * [规范CRUD接口] 根据ID获取订单详情
     */
    @GetMapping("/{id}")
    public Result<Order> getOrderById(@PathVariable("id") Long id) {
        return Result.success(orderService.getById(id));
    }

    /**
     * [规范CRUD接口] 更新订单状态
     */
    @PostMapping("/update")
    public Result<Boolean> updateOrder(@RequestBody Order order) {
        return Result.success(orderService.updateById(order));
    }

    /**
     * [规范CRUD接口] 根据ID物理或逻辑删除订单
     */
    @DeleteMapping("/{id}")
    public Result<Boolean> deleteOrderById(@PathVariable("id") Long id) {
        return Result.success(orderService.removeById(id));
    }
}
