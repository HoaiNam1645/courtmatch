package com.courtly.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Nhap ma xac minh email sau khi dang ky (2.1.1). */
public record VerifyEmailRequest(

        @NotBlank(message = "Thiếu email đã đăng ký")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email,

        @NotBlank(message = "Vui lòng nhập mã xác minh")
        @Pattern(regexp = "^\\d{6}$", message = "Mã xác minh gồm 6 chữ số")
        String code) {
}
