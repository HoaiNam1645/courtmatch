package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 2.3.10 - khoa mot khoang gio tren mot hoac nhieu san con cua cung mot san.
 *
 * @param startTime thoi diem bat dau (ISO-8601 UTC)
 * @param endTime   thoi diem ket thuc, phai sau startTime
 */
public record CreateCourtBlockRequest(

        @NotEmpty(message = "Vui lòng chọn ít nhất một sân con")
        @Size(max = 30, message = "Tối đa 30 sân con")
        List<@NotNull(message = "Mã sân con không hợp lệ") UUID> courtIds,

        @NotNull(message = "Vui lòng nhập thời điểm bắt đầu")
        Instant startTime,

        @NotNull(message = "Vui lòng nhập thời điểm kết thúc")
        Instant endTime,

        @NotBlank(message = "Vui lòng nhập lý do khóa")
        @Size(min = 3, max = 255, message = "Lý do từ 3 đến 255 ký tự")
        String reason) {

    public CreateCourtBlockRequest {
        reason = reason == null ? null : reason.trim();
    }
}
