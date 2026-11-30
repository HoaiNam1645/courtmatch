package com.courtly.api.admin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 2.3.51 - dieu chinh hoa hong cua mot booking: so tien moi chu san phai tra va ly do bat buoc. */
public record AdjustCommissionRequest(
        @NotNull(message = "Số tiền mới là bắt buộc")
        @DecimalMin(value = "0", message = "Số tiền không được âm")
        @Digits(integer = 10, fraction = 0, message = "Số tiền phải là số nguyên đồng") BigDecimal newAmount,
        @NotBlank(message = "Lý do điều chỉnh là bắt buộc")
        @Size(min = 5, max = 500, message = "Lý do từ 5 đến 500 ký tự") String reason) {
}
