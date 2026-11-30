package com.courtly.api.payment.dto;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ReportPaymentRequest(
        @NotBlank(message = "Vui lòng chọn phương thức thanh toán")
        @Pattern(regexp = "cash|owner_bank_transfer", message = "Phương thức thanh toán không hợp lệ")
        String method,
        @Size(max = 1000, message = "Đường dẫn bằng chứng tối đa 1000 ký tự") String proofUrl) {
}
