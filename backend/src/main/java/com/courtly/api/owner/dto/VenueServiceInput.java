package com.courtly.api.owner.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Tien ich cua san (venue_services).
 *
 * @param price null = khong niem yet gia, 0 = mien phi
 */
public record VenueServiceInput(

        @NotBlank(message = "Thiếu mã tiện ích")
        @Size(max = 80, message = "Mã tiện ích không hợp lệ")
        String code,

        @DecimalMin(value = "0", message = "Giá tiện ích không được âm")
        @DecimalMax(value = "10000000", message = "Giá tiện ích tối đa 10.000.000đ")
        BigDecimal price,

        @Size(max = 255, message = "Ghi chú tối đa 255 ký tự")
        String note) {
}
