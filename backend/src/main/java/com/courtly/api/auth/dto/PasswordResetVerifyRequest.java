package com.courtly.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Buoc 2 cua 2.1.5: doi ma xac minh lay token dat mat khau. */
public record PasswordResetVerifyRequest(

        @NotBlank(message = "Thiếu email đã nhập ở bước trước")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String destination,

        @NotBlank(message = "Vui lòng nhập mã xác minh")
        @Pattern(regexp = "^\\d{6}$", message = "Mã xác minh gồm 6 chữ số")
        String code) {
}
