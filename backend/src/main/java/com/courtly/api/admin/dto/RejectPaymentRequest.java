package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 2.3.48 - tu choi hoac yeu cau bo sung bang chung; ly do bat buoc de chu san biet can sua gi. */
public record RejectPaymentRequest(
        @NotBlank(message = "Lý do từ chối là bắt buộc")
        @Size(min = 5, max = 500, message = "Lý do từ 5 đến 500 ký tự") String reason) {
}
