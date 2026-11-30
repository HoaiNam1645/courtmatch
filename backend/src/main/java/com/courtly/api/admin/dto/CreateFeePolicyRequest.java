package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Tao chinh sach phi nen tang (2.3.39). Chinh sach moi co hieu luc ngay khi tao.
 *
 * @param feeType  percentage (feeValue tu 0 den 100) hoac fixed (so tien VND moi booking)
 */
public record CreateFeePolicyRequest(
        @NotBlank(message = "Vui lòng nhập tên chính sách") @Size(min = 2, max = 150, message = "Tên chính sách từ 2 đến 150 ký tự") String name,
        @NotBlank(message = "Vui lòng chọn loại phí") String feeType,
        @NotNull(message = "Vui lòng nhập giá trị phí") BigDecimal feeValue) {
}
