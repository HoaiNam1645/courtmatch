package com.courtly.api.profile.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Khu vuc choi uu tien (2.1.11).
 *
 * @param id        chi co trong response; request bo qua vi moi lan luu la thay toan bo danh sach
 * @param latitude  chua dung o giao dien hien tai, de san cho buoc ghep cap theo khoang cach
 */
public record PreferredLocationDto(

        UUID id,

        @NotBlank(message = "Vui lòng nhập tên địa điểm")
        @Size(max = 100, message = "Tên địa điểm tối đa 100 ký tự")
        String label,

        @Size(max = 500, message = "Địa chỉ tối đa 500 ký tự")
        String address,

        @DecimalMin(value = "-90.0", message = "Vĩ độ không hợp lệ")
        @DecimalMax(value = "90.0", message = "Vĩ độ không hợp lệ")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Kinh độ không hợp lệ")
        @DecimalMax(value = "180.0", message = "Kinh độ không hợp lệ")
        BigDecimal longitude,

        @NotNull(message = "Thiếu bán kính")
        @DecimalMin(value = "1", message = "Bán kính từ 1 đến 30 km")
        @DecimalMax(value = "30", message = "Bán kính từ 1 đến 30 km")
        BigDecimal radiusKm,

        boolean isDefault) {
}
