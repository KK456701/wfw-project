package com.shanyan.common.aspect;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 简历亮点六：利用 Spring AOP 实现无侵入式的全局性能监控与接口日志审计
 * 注：该 Aspect 已沉淀到 shanyan-common 公共模块，供所有微服务自动装配并拦截统计
 */
@Aspect
@Component
@Slf4j
public class WebLogAspect {

    /**
     * 定义切入点：拦截项目中所有微服务 (order, account, rider 等) 下 controller 包中的所有方法
     */ 
    @Pointcut("execution(public * com.shanyan..controller.*.*(..))")
    public void webLog() {
    }

    /**
     * 环绕通知：不仅能在方法前后加逻辑，还能决定是否放行方法，同时统计执行时间
     */
    @Around("webLog()")
    public Object doAround(ProceedingJoinPoint joinPoint) throws Throwable {
        long startTime = System.currentTimeMillis();

        String methodName = joinPoint.getSignature().getDeclaringTypeName() + "." + joinPoint.getSignature().getName();
        String simpleMethodName = joinPoint.getSignature().getName().toLowerCase();
        String params = simpleMethodName.contains("login")
                ? "[SENSITIVE PARAMETERS REDACTED]"
                : Arrays.toString(joinPoint.getArgs());

        log.info("======> AOP 请求开始 | 目标接口: {} | 入参: {}", methodName, params);

        try {
            // 放行，执行真实的 Controller 对应方法
            Object result = joinPoint.proceed();
            
            long costTime = System.currentTimeMillis() - startTime;
            log.info("<====== AOP 请求结束 | 目标接口: {} | 耗时: {}ms", methodName, costTime);

            // 【高端玩法】慢查询预警
            if (costTime > 500) {
                log.warn("【警告】检测到系统跨服务接口性能预警！接口: {} 执行时间超过 500ms ({})，请结合运维排查是否需要加索引或缓存优化！", methodName, costTime);
            }

            return result;
        } catch (Throwable e) {
            long costTime = System.currentTimeMillis() - startTime;
            log.error("<====== AOP 接口异常 | 目标接口: {} | 耗时: {}ms | 异常原因: {}", methodName, costTime, e.getMessage());
            // 继续向外抛出交给各微服务的全局异常处理器
            throw e;
        }
    }
}
