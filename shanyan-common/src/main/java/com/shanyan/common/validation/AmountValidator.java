package com.shanyan.common.validation;

import java.math.BigDecimal;

public final class AmountValidator {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("100000.00");

    private AmountValidator() {
    }

    public static void validate(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("金额必须大于 0");
        }
        if (amount.scale() > 2) {
            throw new IllegalArgumentException("金额最多保留两位小数");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("单笔金额不能超过 " + MAX_AMOUNT);
        }
    }
}
