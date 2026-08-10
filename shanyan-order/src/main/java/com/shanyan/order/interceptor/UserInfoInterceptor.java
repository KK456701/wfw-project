package com.shanyan.order.interceptor;

import com.shanyan.common.context.UserContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Spring MVC 拦截器：自动从网关透传来的 Header 里提取 userId，塞进 ThreadLocal
 */
@Slf4j
public class UserInfoInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 从网关过来的 HTTP Header 里取出解密好的用户 ID
        String userIdStr = request.getHeader("X-User-Id");
        if (StringUtils.hasText(userIdStr)) {
            // 存入当前线程上下文 ThreadLocal
            UserContextHolder.setUserId(Long.valueOf(userIdStr));
            log.info("MVC拦截器：已将用户 {} 存入 ThreadLocal 上下文", userIdStr);
        }
        // 直接放行，不阻拦业务
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        // 请求结束后，必须立刻清空 ThreadLocal，防止 OOM 和用户越权串号
        UserContextHolder.clear();
        log.info("MVC拦截器：请求结束，已清空 ThreadLocal");
    }
}