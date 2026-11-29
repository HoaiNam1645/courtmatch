package com.courtly.common.converter;

import com.courtly.common.enums.BookingPartnerStatus;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class BookingPartnerStatusConverter extends AbstractEnumConverter<BookingPartnerStatus> {
    public BookingPartnerStatusConverter() {
        super(BookingPartnerStatus.class);
    }
}
