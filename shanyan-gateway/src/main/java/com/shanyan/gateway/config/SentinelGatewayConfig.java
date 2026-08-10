package com.shanyan.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.adapter.gateway.sc.SentinelGatewayFilter;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.BlockRequestHandler;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.GatewayCallbackManager;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.HashSet;
import java.util.Set;

/**
 * 简历亮点三（增强）：网关级 Sentinel 全局限流与兜底返回
 */
@Slf4j
@Configuration
public class SentinelGatewayConfig {

    @PostConstruct
    public void init() {
        log.info(">>>> 初始化 Sentinel 网关层全局限流配置 <<<<");
        // 1. 加载网关全局限流规则
        initGatewayRules();
        
        // 2. 自定义限流降级响应（以友好的 JSON 全局返回，代替原生报错页面）
        initBlockHandler();
    }

    private void initGatewayRules() {
        Set<GatewayFlowRule> rules = new HashSet<>();
        
        // 压测时，先将网关层的“全局大闸”阈值调得非常高（如 20000），避免在入口处就把压力拦截了。
        // 这样压力才能真正透穿到你的内部 order 微服务去！
        rules.add(new GatewayFlowRule("order_route") 
                .setCount(350)             // 压测时大幅放开全局网关限制
                .setIntervalSec(1)
        );
        rules.add(new GatewayFlowRule("account_route")
                .setCount(20)
                .setIntervalSec(1)
        );
        
        GatewayRuleManager.loadRules(rules);
    }

    private void initBlockHandler() {
        // 自定义被限流后的 JSON 响应
        BlockRequestHandler blockRequestHandler = new BlockRequestHandler() {
            @Override
            public Mono<ServerResponse> handleRequest(ServerWebExchange exchange, Throwable t) {
                // 获取被阻挡的请求路径，方便排查
                String path = exchange.getRequest().getURI().getPath();
                log.warn("网关拦截到高频流量，触发全局 Sentinel 限流！被拦路径: {}", path);
                
                String jsonResult = "{\"code\":429, \"message\":\"当前平台正处于接单早高峰阶段，网关实施全局大闸保护，请稍后刷新重试！\", \"data\":null}";
                return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(BodyInserters.fromValue(jsonResult));
            }
        };
        GatewayCallbackManager.setBlockHandler(blockRequestHandler);
    }
}
