package com.shanyan.order.feign;

import com.shanyan.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;

/**
 * 订单服务到账户服务的声明式内部客户端。
 */
@FeignClient(name = "shanyan-account", path = "/account")
public interface AccountFeignClient {

    /**
     * 调取账户服务扣减余额接口
     */
    @PostMapping("/api/deduct")
    Result<String> deductBalance(@RequestParam("userId") Long userId, @RequestParam("amount") BigDecimal amount, @RequestParam("bizId") String bizId);
}
