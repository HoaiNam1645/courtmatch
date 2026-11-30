package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Sua ten, loai phi hoac gia tri cua mot chinh sach (2.3.40); cung quy tac kiem tra voi 2.3.39. */
public record UpdateFeePolicyRequest(
        @NotBlank(message = "Vui lòng nhập tên chính sách") @Size(min = 2, max = 150, message = "Tên chính sách từ 2 đến 150 ký tự") String name,
        @NotBlank(message = "Vui lòng chọn loại phí") String feeType,
        @NotNull(message = "Vui lòng nhập giá trị phí") BigDecimal feeValue) {
}
