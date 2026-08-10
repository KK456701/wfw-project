package com.shanyan.common.context;

/**
 * 核心技术落地：基于 ThreadLocal 的全链路用户上下文
 */
public class UserContextHolder {

    // 使用 ThreadLocal 在同一个线程（同一个HTTP请求）内共享 userId
    private static final ThreadLocal<Long> USER_THREAD_LOCAL = new ThreadLocal<>();
    private static final ThreadLocal<String> ROLE_THREAD_LOCAL = new ThreadLocal<>();

    public static void setUserId(Long userId) {
        USER_THREAD_LOCAL.set(userId);
    }

    public static Long getUserId() {
        return USER_THREAD_LOCAL.get();
    }

    public static void setRole(String role) {
        ROLE_THREAD_LOCAL.set(role);
    }

    public static String getRole() {
        return ROLE_THREAD_LOCAL.get();
    }

    public static boolean isAdmin() {
        return "ADMIN".equals(ROLE_THREAD_LOCAL.get());
    }

    /**
     * 极度重要：请求结束必须清理内存，否则不仅会串号（越权），还会导致 Tomcat 线程池内存泄漏 (OOM)！
     */
    public static void clear() {
        USER_THREAD_LOCAL.remove();
        ROLE_THREAD_LOCAL.remove();
    }
}
