package com.courtly.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Bam "Gui lai ma" o man hinh nhap ma xac minh (2.1.1). */
public record ResendVerificationRequest(

        @NotBlank(message = "Thiếu email đã đăng ký")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email) {
}
