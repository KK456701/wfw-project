package com.shanyan.order.job;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OutboxRetryBackoff {

    private final long initialDelayMillis;
    private final long maxDelayMillis;

    public OutboxRetryBackoff(
            @Value("${shanyan.outbox.initial-delay:2s}") java.time.Duration initialDelay,
            @Value("${shanyan.outbox.max-delay:60s}") java.time.Duration maxDelay) {
        this.initialDelayMillis = initialDelay.toMillis();
        this.maxDelayMillis = maxDelay.toMillis();
    }

    public long delayMillis(Long messageId, int failureCount) {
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
        long seed = 31L * (messageId == null ? 0L : messageId) + failureCount;
        return base + Math.floorMod(seed, jitterRange + 1);
    }
}
