package com.shanyan.order.config;

import com.shanyan.common.context.UserContextHolder;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;

/**
 * 简历最值钱的一步：Feign 服务间调用的全局透传拦截器
 */
@Slf4j
@Configuration
public class FeignConfig {

    @Value("${shanyan.internal-secret}")
    private String internalSecret;

    @Bean
    public RequestInterceptor userInfoRequestInterceptor() {
        return new RequestInterceptor() {
            @Override
            public void apply(RequestTemplate template) {
                // 每当 OpenFeign 准备向外发 HTTP 请求（比如去调扣款服务）时，自动触发
                Long userId = UserContextHolder.getUserId();
                if (userId != null) {
                    // 把我自己内存 ThreadLocal 里的 userId，重新塞到新的 Feign HTTP Header 里！
                    template.header("X-User-Id", String.valueOf(userId));
                    template.header("X-User-Role", UserContextHolder.getRole());
                    log.info("Feign 拦截器：发起微服务调用前，将当前用户 {} 隐式写入 HTTP Header 中", userId);
                }
                template.header("X-Internal-Secret", internalSecret);
            }
        };
    }
}
