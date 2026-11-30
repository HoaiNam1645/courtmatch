package com.courtly.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Du lieu dang nhap (2.1.2).
 *
 * @param emailOrPhone giao dien /login co hai tab, gui email hoac so dien thoai vao cung truong nay
 */
public record LoginRequest(

        @NotBlank(message = "Vui lòng nhập email hoặc số điện thoại")
        @Size(max = 255, message = "Giá trị quá dài")
        String emailOrPhone,

        @NotBlank(message = "Vui lòng nhập mật khẩu")
        @Size(max = 72, message = "Mật khẩu tối đa 72 ký tự")
        String password) {

    public LoginRequest {
        emailOrPhone = emailOrPhone == null ? null : emailOrPhone.trim();
    }
}
