package com.courtly.api.voucher.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Xem truoc muc giam cua voucher cho mot lua chon dat san (B4); khong ghi gi. */
public record VoucherPreviewRequest(
        @NotBlank(message = "Vui lòng nhập mã voucher") @Size(max = 40, message = "Mã voucher tối đa 40 ký tự") String voucherCode,
        @NotNull(message = "Thiếu sân con") UUID courtId,
        @NotNull(message = "Thiếu giờ bắt đầu") Instant startTime,
        @NotNull(message = "Thiếu thời lượng") Integer durationMinutes) {
}
