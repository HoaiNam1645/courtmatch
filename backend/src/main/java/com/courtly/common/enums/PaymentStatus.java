package com.courtly.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Trang thai giao dich thanh toan. */
public enum PaymentStatus implements PersistableEnum {

    AWAITING_PAYMENT("awaiting_payment"),
    PAYER_REPORTED("payer_reported"),
    CONFIRMED("confirmed"),
    REJECTED("rejected"),
    EXPIRED("expired"),
    DISPUTED("disputed"),
    PARTIALLY_REFUNDED("partially_refunded"),
    REFUNDED("refunded"),
    /** S4 - booking bi huy truoc khi tien duoc thu: khoan thanh toan dong lai, khong con cho thanh toan. */
    CANCELLED("cancelled");

    private final String value;

    PaymentStatus(String value) {
        this.value = value;
    }

    @Override
    @JsonValue
    public String getValue() {
        return value;
    }

    @JsonCreator
    public static PaymentStatus from(String value) {
        for (PaymentStatus item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("Giá trị '" + value + "' không hợp lệ cho PaymentStatus");
    }
}
