package com.shanyan.rider.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchRetryBackoffTest {

    private final DispatchRetryBackoff backoff = new DispatchRetryBackoff(
            Duration.ofSeconds(2), Duration.ofSeconds(60));

    @Test
    void usesExponentialDelayAndCapsAtSixtySeconds() {
        assertTrue(backoff.delayMillis("1001", 1) >= 2_000);
        assertTrue(backoff.delayMillis("1001", 1) <= 2_400);
        assertTrue(backoff.delayMillis("1001", 5) >= 32_000);
        assertTrue(backoff.delayMillis("1001", 5) <= 38_400);
        assertEquals(60_000, backoff.delayMillis("1001", 10));
    }
}
