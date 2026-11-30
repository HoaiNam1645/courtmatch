package com.courtly.api.booking.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/**
 * Tam tinh tien cho mot lua chon dat san (2.1.27).
 *
 * @param durationMinutes giao dien cho chon 60, 90 hoac 120 phut
 */
public record QuoteRequest(

        @NotNull(message = "Thiếu sân con")
        UUID courtId,

        @NotNull(message = "Thiếu giờ bắt đầu")
        @Future(message = "Giờ bắt đầu phải ở tương lai")
        Instant startTime,

        @NotNull(message = "Thiếu thời lượng")
        @Min(value = 30, message = "Thời lượng tối thiểu 30 phút")
        Integer durationMinutes) {
}
