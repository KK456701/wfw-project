package com.shanyan.order.config;

import com.shanyan.common.interceptor.InternalAuthInterceptor;
import com.shanyan.common.interceptor.UserInfoInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册自定义的 MVC 拦截器，让它对所有请求生效
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${shanyan.internal-secret}")
    private String internalSecret;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 注册刚刚写好的 ThreadLocal 隐式传参拦截器
        registry.addInterceptor(new InternalAuthInterceptor(internalSecret))
                .addPathPatterns("/**")
                .excludePathPatterns("/error");
        registry.addInterceptor(new UserInfoInterceptor())
                .addPathPatterns("/**")  // 拦截所有进来的请求
                .excludePathPatterns("/error"); // 排除基础异常路径
    }
}
