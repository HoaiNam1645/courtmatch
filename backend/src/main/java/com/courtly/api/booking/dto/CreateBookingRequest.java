package com.courtly.api.booking.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * Tao yeu cau dat san (2.1.28).
 *
 * <p>Khong nhan so tien tu client. Server tu tinh lai tu court_price_rules.
 */
public record CreateBookingRequest(

        @NotNull(message = "Thiếu sân con")
        UUID courtId,

        @NotNull(message = "Thiếu giờ bắt đầu")
        @Future(message = "Giờ bắt đầu phải ở tương lai")
        Instant startTime,

        @NotNull(message = "Thiếu thời lượng")
        Integer durationMinutes,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note,

        @Size(max = 40, message = "Mã voucher tối đa 40 ký tự")
        String voucherCode,

        UUID partnerUserId) {

    public CreateBookingRequest {
        note = note == null || note.isBlank() ? null : note.trim();
        voucherCode = voucherCode == null || voucherCode.isBlank() ? null : voucherCode.trim();
    }
}
