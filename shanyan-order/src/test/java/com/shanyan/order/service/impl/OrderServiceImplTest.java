package com.shanyan.order.service.impl;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderServiceImplTest {

    @Test
    void rejectsNegativeAmountBeforeStartingOrderFlow() {
        OrderServiceImpl service = new OrderServiceImpl();

        assertThrows(IllegalArgumentException.class,
                () -> service.createOrderAndPay(1001L, new BigDecimal("-1.00")));
    }
}
