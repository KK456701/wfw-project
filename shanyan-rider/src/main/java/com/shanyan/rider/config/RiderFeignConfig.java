package com.shanyan.rider.config;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RiderFeignConfig {

    @Bean
    public RequestInterceptor internalServiceRequestInterceptor(
            @Value("${shanyan.internal-secret}") String internalSecret) {
        return template -> template.header("X-Internal-Secret", internalSecret);
    }
}
