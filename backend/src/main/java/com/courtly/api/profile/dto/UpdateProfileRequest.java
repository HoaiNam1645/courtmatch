package com.courtly.api.profile.dto;

import com.courtly.common.enums.Gender;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Chinh sua ho so nguoi choi (2.1.7) - man hinh /profile/edit.
 *
 * <p>Gom thong tin o bang users (ho ten, email, so dien thoai) va thong tin ca nhan
 * o bang player_profiles (gioi tinh, ngay sinh, gioi thieu).
 */
public record UpdateProfileRequest(

        @NotBlank(message = "Vui lòng nhập họ và tên")
        @Size(min = 2, max = 150, message = "Họ và tên từ 2 đến 150 ký tự")
        String fullName,

        @Email(message = "Email không đúng định dạng")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email,

        @Pattern(regexp = "^$|^[0-9+ .\\-()]{9,20}$", message = "Số điện thoại không đúng định dạng")
        String phone,

        Gender gender,

        @Past(message = "Ngày sinh phải ở quá khứ")
        LocalDate dateOfBirth,

        // Giao dien /profile/edit gioi han o textarea 240 ky tu.
        @Size(max = 240, message = "Giới thiệu tối đa 240 ký tự")
        String bio) {

    public UpdateProfileRequest {
        fullName = trimToNull(fullName);
        email = trimToNull(email);
        phone = trimToNull(phone);
        bio = trimToNull(bio);
    }

    @JsonIgnore
    @AssertTrue(message = "Vui lòng nhập email hoặc số điện thoại")
    public boolean isIdentityProvided() {
        return email != null || phone != null;
    }

    @JsonIgnore
    @AssertTrue(message = "Người chơi phải từ 10 tuổi trở lên")
    public boolean isAgeReasonable() {
        if (dateOfBirth == null) {
            return true;
        }
        LocalDate today = LocalDate.now();
        return !dateOfBirth.isAfter(today.minusYears(10)) && dateOfBirth.isAfter(today.minusYears(100));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
