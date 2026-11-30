package com.courtly.api.admin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * 2.3.49 - quan tri vien ghi nhan chu san da thanh toan cong no ngoai he thong. Co settlementId thi tinh vao ky do,
 * khong co thi tinh vao cong no chung (hoa hong cu nhat chua thuoc ky).
 */
public record RecordPaymentRequest(
        @NotNull(message = "Chủ sân là bắt buộc") UUID ownerId,
        UUID settlementId,
        @NotNull(message = "Số tiền là bắt buộc")
        @DecimalMin(value = "1", message = "Số tiền tối thiểu 1 đồng")
        @Digits(integer = 10, fraction = 0, message = "Số tiền phải là số nguyên đồng") BigDecimal amount,
        @NotNull(message = "Ngày thanh toán là bắt buộc") LocalDate paidOn,
        @NotBlank(message = "Mã tham chiếu là bắt buộc")
        @Size(min = 3, max = 100, message = "Mã tham chiếu từ 3 đến 100 ký tự") String referenceCode,
        @Size(max = 500, message = "Đường dẫn bằng chứng tối đa 500 ký tự") String proofUrl,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {
}
