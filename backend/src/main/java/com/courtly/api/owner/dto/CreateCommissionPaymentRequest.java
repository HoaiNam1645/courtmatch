package com.courtly.api.owner.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * 2.3.24 - chu san gui thong tin thanh toan cong no hoa hong cho Courtly.
 *
 * @param settlementId ky doi soat dang tra; null = tra chung vao cong no hien tai
 * @param proofUrl     duong dan anh chung tu chuyen khoan, co the bo trong
 */
public record CreateCommissionPaymentRequest(
        UUID settlementId,

        @NotNull(message = "Vui lòng nhập số tiền đã thanh toán")
        @DecimalMin(value = "1", message = "Số tiền phải lớn hơn 0")
        @DecimalMax(value = "999999999", message = "Số tiền tối đa 999.999.999 đồng")
        @Digits(integer = 9, fraction = 2, message = "Số tiền không hợp lệ")
        BigDecimal amount,

        @NotNull(message = "Vui lòng nhập ngày thanh toán")
        LocalDate paidOn,

        @NotBlank(message = "Vui lòng nhập mã tham chiếu giao dịch")
        @Size(min = 3, max = 100, message = "Mã tham chiếu từ 3 đến 100 ký tự")
        String referenceCode,

        @Size(max = 1000, message = "Đường dẫn bằng chứng tối đa 1000 ký tự")
        @Pattern(regexp = "^$|^https?://\\S+$", message = "Đường dẫn bằng chứng phải bắt đầu bằng http:// hoặc https://")
        String proofUrl,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note) {

    public CreateCommissionPaymentRequest {
        referenceCode = referenceCode == null ? null : referenceCode.trim();
        proofUrl = proofUrl == null || proofUrl.isBlank() ? null : proofUrl.trim();
        note = note == null || note.isBlank() ? null : note.trim();
    }
}
