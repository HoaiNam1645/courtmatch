package com.courtly.api.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Buoc 3 cua 2.1.5: dat mat khau moi.
 *
 * <p>Rang buoc mat khau giong het {@link RegisterRequest} - hai cho cung mot quy tac
 * thi nguoi dung khong bi tu choi o mot cho ma duoc chap nhan o cho kia.
 */
public record PasswordResetConfirmRequest(

        @NotBlank(message = "Thiếu mã đặt lại mật khẩu")
        @Size(max = 200, message = "Mã không hợp lệ")
        String resetToken,

        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
        @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "Mật khẩu phải có ít nhất một chữ cái và một chữ số")
        String password,

        @NotBlank(message = "Vui lòng nhập lại mật khẩu mới")
        String confirmPassword) {

    @JsonIgnore
    @AssertTrue(message = "Mật khẩu nhập lại không khớp")
    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }
}
