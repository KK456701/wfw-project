package com.shanyan.order.feign;

import com.shanyan.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;

/**
 * 核心技术亮点一：OpenFeign 声明式调用
 * 订单服务通过此接口，像调本地方法一样调 账户微服务 (shanyan-account)
 */
@FeignClient(name = "shanyan-account", path = "/account")
public interface AccountFeignClient {

    /**
     * 调取账户服务扣减余额接口
     */
    @PostMapping("/api/deduct")
    Result<String> deductBalance(@RequestParam("userId") Long userId, @RequestParam("amount") BigDecimal amount, @RequestParam(value = "bizId", required = false) String bizId);
}
