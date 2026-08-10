package com.shanyan.account.config;

import com.shanyan.common.interceptor.InternalAuthInterceptor;
import com.shanyan.common.interceptor.UserInfoInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${shanyan.internal-secret}")
    private String internalSecret;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new InternalAuthInterceptor(internalSecret))
                .addPathPatterns("/**")
                .excludePathPatterns("/account/api/login", "/error");
        registry.addInterceptor(new UserInfoInterceptor())
                .addPathPatterns("/**")
                .excludePathPatterns("/account/api/login", "/error");
    }
}
