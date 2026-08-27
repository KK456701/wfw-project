package com.shanyan.rider.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class DispatchRetryBackoff {

    private final long initialDelayMillis;
    private final long maxDelayMillis;

    public DispatchRetryBackoff(
            @Value("${shanyan.dispatch.initial-delay:2s}") Duration initialDelay,
            @Value("${shanyan.dispatch.max-delay:60s}") Duration maxDelay) {
        this.initialDelayMillis = initialDelay.toMillis();
        this.maxDelayMillis = maxDelay.toMillis();
    }

    public long delayMillis(String msgId, int failureCount) {
        if (failureCount < 1) {
            throw new IllegalArgumentException("失败次数必须大于 0");
        }
        int shift = Math.min(failureCount - 1, 30);
        long exponential;
        try {
            exponential = Math.multiplyExact(initialDelayMillis, 1L << shift);
        } catch (ArithmeticException exception) {
            exponential = maxDelayMillis;
        }
        long base = Math.min(exponential, maxDelayMillis);
        long jitterRange = Math.min(base / 5, maxDelayMillis - base);
        if (jitterRange <= 0) {
            return base;
        }
        long seed = 31L * (msgId == null ? 0 : msgId.hashCode()) + failureCount;
        return base + Math.floorMod(seed, jitterRange + 1);
    }
}
