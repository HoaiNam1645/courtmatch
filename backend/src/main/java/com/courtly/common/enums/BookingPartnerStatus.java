package com.courtly.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;

/** S5 - doi tac B duoc gan vao booking: duoc moi, da tham gia hoac khong tham gia. */
public enum BookingPartnerStatus implements PersistableEnum {
    INVITED("invited"),
    ACCEPTED("accepted"),
    DECLINED("declined");

    private final String value;

    BookingPartnerStatus(String value) {
        this.value = value;
    }

    @Override
    @JsonValue
    public String getValue() {
        return value;
    }
}
