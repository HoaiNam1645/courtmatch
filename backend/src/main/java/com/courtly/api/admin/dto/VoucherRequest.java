package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Tao hoac sua voucher (B4). Ma khong doi duoc sau khi tao; de trong cac dieu kien nghia la khong yeu cau.
 *
 * @param discountPercent    1 den 100
 * @param maxDiscountAmount  tran giam toi da moi booking (VND), null = khong gioi han
 * @param totalLimit         tong so luot phat hanh, null = khong gioi han
 */
public record VoucherRequest(
        @NotBlank(message = "Vui lòng nhập mã voucher") @Size(max = 40, message = "Mã voucher tối đa 40 ký tự") String code,
        @NotBlank(message = "Vui lòng nhập tên voucher") @Size(min = 2, max = 150, message = "Tên voucher từ 2 đến 150 ký tự") String name,
        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự") String description,
        @NotNull(message = "Vui lòng nhập phần trăm giảm") BigDecimal discountPercent,
        BigDecimal maxDiscountAmount,
        @NotNull(message = "Vui lòng chọn ngày bắt đầu") Instant validFrom,
        @NotNull(message = "Vui lòng chọn ngày hết hạn") Instant validUntil,
        Integer totalLimit,
        BigDecimal minElo,
        Integer minBookingMatches,
        Integer minActiveWeeks) {
}
