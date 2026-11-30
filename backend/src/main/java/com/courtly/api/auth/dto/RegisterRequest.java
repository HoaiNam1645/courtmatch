package com.courtly.api.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Du lieu dang ky tai khoan (2.1.1).
 *
 * <p>Email la bat buoc vi tai khoan moi phai xac minh qua ma gui ve email truoc khi
 * dang nhap duoc. So dien thoai van tuy chon. Rang buoc {@code users_identity_check} cua
 * database (phai co email hoac phone) van duoc thoa man.
 */
public record RegisterRequest(

        @NotBlank(message = "Vui lòng nhập họ và tên")
        @Size(min = 2, max = 150, message = "Họ và tên từ 2 đến 150 ký tự")
        String fullName,

        // Bat buoc tu khi co xac minh email (2.1.1): khong co email thi khong gui duoc ma.
        @NotBlank(message = "Vui lòng nhập email")
        @Email(message = "Email không đúng định dạng")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email,

        // Kiem tra long o day; chuan hoa va kiem tra chat o AuthService.
        @Pattern(regexp = "^$|^[0-9+ .\\-()]{9,20}$", message = "Số điện thoại không đúng định dạng")
        String phone,

        @NotBlank(message = "Vui lòng nhập mật khẩu")
        @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "Mật khẩu phải có ít nhất một chữ cái và một chữ số")
        String password,

        @NotBlank(message = "Vui lòng nhập lại mật khẩu")
        String confirmPassword) {

    /** Chuan hoa chuoi rong thanh null de khop cot nullable trong database. */
    public RegisterRequest {
        fullName = trimToNull(fullName);
        email = trimToNull(email);
        phone = trimToNull(phone);
    }

    @JsonIgnore
    @AssertTrue(message = "Mật khẩu nhập lại không khớp")
    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
