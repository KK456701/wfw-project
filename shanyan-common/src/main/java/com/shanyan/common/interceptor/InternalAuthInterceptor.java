package com.shanyan.common.interceptor;

import com.shanyan.common.exception.ForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public class InternalAuthInterceptor implements HandlerInterceptor {

    private final String expectedSecret;

    public InternalAuthInterceptor(String expectedSecret) {
        if (!StringUtils.hasText(expectedSecret) || expectedSecret.length() < 32) {
            throw new IllegalStateException("SHANYAN_INTERNAL_SECRET must contain at least 32 characters");
        }
        this.expectedSecret = expectedSecret;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String actualSecret = request.getHeader("X-Internal-Secret");
        if (!constantTimeEquals(expectedSecret, actualSecret)) {
            throw new ForbiddenException("请求未通过内部服务身份校验");
        }
        return true;
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
