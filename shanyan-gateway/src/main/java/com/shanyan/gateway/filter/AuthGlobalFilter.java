package com.shanyan.gateway.filter;

import com.alibaba.fastjson2.JSON;
import com.shanyan.common.result.Result;
import com.shanyan.common.utils.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 全局统一鉴权过滤器 (剥离了单体架构中的 Interceptor)
 * 拦截未登录的请求，确保微服务的安全隔离
 */
@Component
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    // 不需要拦截的 URI (如登录接口)
    @Value("${shanyan.auth.exclude-paths}")
    private List<String> excludePaths;

    @Value("${shanyan.auth.internal-paths}")
    private List<String> internalPaths;

    @Value("${shanyan.internal-secret}")
    private String internalSecret;

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 1. 判断是否是放行的白名单路径
        for (String excludePath : excludePaths) {
            if (antPathMatcher.match(excludePath, path)) {
                return chain.filter(exchange);
            }
        }

        for (String internalPath : internalPaths) {
            if (antPathMatcher.match(internalPath, path)) {
                return writeError(exchange.getResponse(), HttpStatus.NOT_FOUND,
                        "资源不存在");
            }
        }

        // 2. 获取 Request Header 中的 token
        String token = request.getHeaders().getFirst("Authorization");
        if (StringUtils.hasText(token) && token.startsWith("Bearer ")) {
            // 支持 OAuth2 的 Bearer 标准格式，去除前7位
            token = token.substring(7);
        }

        // 3. 基本非空校验
        if (!StringUtils.hasText(token)) {
            // 没有 token，拦截并返回 401 状态码
            return unAuth(exchange.getResponse(), "Token为空或已失效，请先登录！");
        }

        // 4. 解析 JWT Token 并提取 userId
        Long userIdValue = JwtUtil.getUserId(token);
        String role = JwtUtil.getRole(token);
        if (userIdValue == null || !StringUtils.hasText(role)) {
            // Token被篡改、不合法或已过期
            return unAuth(exchange.getResponse(), "Token不合法或已过期，请重新登录！");
        }

        // 5. Token 校验成功，将真实解析出的 userId 塞进 Header 向下游 "透传"，
        //    这样下游微服务就不必再解析校验一遍 Token，提升性能
        String userId = String.valueOf(userIdValue); 
        ServerHttpRequest modifiedRequest = request.mutate()
                .headers(headers -> {
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Role");
                    headers.remove("X-Internal-Secret");
                    headers.set("X-User-Id", userId);
                    headers.set("X-User-Role", role);
                    headers.set("X-Internal-Secret", internalSecret);
                })
                .build();
        
        // 6. 放行到下游具体的微服务 (如 order, rider 等)
        return chain.filter(exchange.mutate().request(modifiedRequest).build());
    }

    /**
     * 构建无权限的响应数据体
     */
    private Mono<Void> unAuth(ServerHttpResponse response, String msg) {
        return writeError(response, HttpStatus.UNAUTHORIZED, msg);
    }

    private Mono<Void> writeError(ServerHttpResponse response, HttpStatus status, String msg) {
        response.setStatusCode(status);
        response.getHeaders().add("Content-Type", "application/json;charset=UTF-8");
        Result<Object> result = Result.error(status.value(), msg);
        String resultString = JSON.toJSONString(result);
        DataBuffer dataBuffer = response.bufferFactory().wrap(resultString.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(dataBuffer));
    }

    @Override
    public int getOrder() {
        return 0; // 过滤器的优先级 (越小越先执行)
    }
}
