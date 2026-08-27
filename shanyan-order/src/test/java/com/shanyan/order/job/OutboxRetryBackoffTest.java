package com.shanyan.order.job;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutboxRetryBackoffTest {

    private final OutboxRetryBackoff backoff = new OutboxRetryBackoff(
            Duration.ofSeconds(2), Duration.ofSeconds(60));

    @Test
    void growsExponentiallyWithBoundedDeterministicJitter() {
        long first = backoff.delayMillis(1001L, 1);
        long second = backoff.delayMillis(1001L, 2);
        long fifth = backoff.delayMillis(1001L, 5);

        assertTrue(first >= 2_000 && first <= 2_400);
        assertTrue(second >= 4_000 && second <= 4_800);
        assertTrue(fifth >= 32_000 && fifth <= 38_400);
        assertEquals(first, backoff.delayMillis(1001L, 1));
    }

    @Test
    void capsDelayAtSixtySeconds() {
        assertEquals(60_000, backoff.delayMillis(1001L, 10));
    }
}
