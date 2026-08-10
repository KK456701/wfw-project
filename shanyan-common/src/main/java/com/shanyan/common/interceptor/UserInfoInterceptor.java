package com.shanyan.common.interceptor;

import com.shanyan.common.context.UserContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

public class UserInfoInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String userId = request.getHeader("X-User-Id");
        if (StringUtils.hasText(userId)) {
            try {
                UserContextHolder.setUserId(Long.valueOf(userId));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("用户上下文不合法");
            }
        }

        String role = request.getHeader("X-User-Role");
        if (StringUtils.hasText(role)) {
            UserContextHolder.setRole(role);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception exception) {
        UserContextHolder.clear();
    }
}
