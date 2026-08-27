package com.shanyan.common.dto;

import java.math.BigDecimal;

public record OrderCreatedEvent(
        Long msgId,
        Long orderId,
        Long userId,
        BigDecimal pickupLongitude,
        BigDecimal pickupLatitude,
        long occurredAtEpochMillis) {
}
