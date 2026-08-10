package com.shanyan.order.config;

import com.shanyan.order.interceptor.UserInfoInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册自定义的 MVC 拦截器，让它对所有请求生效
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 注册刚刚写好的 ThreadLocal 隐式传参拦截器
        registry.addInterceptor(new UserInfoInterceptor())
                .addPathPatterns("/**")  // 拦截所有进来的请求
                .excludePathPatterns("/error"); // 排除基础异常路径
    }
}