package com.shanyan.order.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record CreateOrderRequest(
        @NotNull(message = "金额不能为空")
        @DecimalMin(value = "0.01", message = "金额必须大于 0")
        @DecimalMax(value = "100000.00", message = "单笔金额超过上限")
        @Digits(integer = 6, fraction = 2, message = "金额最多保留两位小数")
        BigDecimal amount,

        @NotNull(message = "取件经度不能为空")
        @DecimalMin(value = "-180.0", message = "取件经度超出合法范围")
        @DecimalMax(value = "180.0", message = "取件经度超出合法范围")
        @Digits(integer = 3, fraction = 6, message = "取件经度最多保留六位小数")
        BigDecimal pickupLongitude,

        @NotNull(message = "取件纬度不能为空")
        @DecimalMin(value = "-90.0", message = "取件纬度超出合法范围")
        @DecimalMax(value = "90.0", message = "取件纬度超出合法范围")
        @Digits(integer = 2, fraction = 6, message = "取件纬度最多保留六位小数")
        BigDecimal pickupLatitude) {
}
