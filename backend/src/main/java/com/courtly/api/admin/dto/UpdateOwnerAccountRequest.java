package com.courtly.api.admin.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Gop y #9 - quan tri vien sua ho ten, email dang nhap va so dien thoai lien he cua chu san. */
public record UpdateOwnerAccountRequest(
        @NotBlank(message = "Vui lòng nhập họ tên")
        @Size(min = 2, max = 150, message = "Họ tên từ 2 đến 150 ký tự")
        String fullName,

        @NotBlank(message = "Vui lòng nhập email")
        @Email(message = "Email không đúng định dạng")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email,

        @NotBlank(message = "Vui lòng nhập số điện thoại")
        @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự")
        String phone) {

    public UpdateOwnerAccountRequest {
        fullName = fullName == null ? null : fullName.trim();
        email = email == null ? null : email.trim();
        phone = phone == null ? null : phone.trim();
    }
}
