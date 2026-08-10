package com.shanyan.common.validation;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AmountValidatorTest {

    @Test
    void acceptsValidAmount() {
        assertDoesNotThrow(() -> AmountValidator.validate(new BigDecimal("99.99")));
    }

    @Test
    void rejectsZeroAndNegativeAmounts() {
        assertThrows(IllegalArgumentException.class,
                () -> AmountValidator.validate(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> AmountValidator.validate(new BigDecimal("-1.00")));
    }

    @Test
    void rejectsExcessivePrecisionAndUpperBound() {
        assertThrows(IllegalArgumentException.class,
                () -> AmountValidator.validate(new BigDecimal("1.001")));
        assertThrows(IllegalArgumentException.class,
                () -> AmountValidator.validate(new BigDecimal("100000.01")));
    }
}
