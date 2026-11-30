package com.courtly.api.owner.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 2.3.3 - them san cau long moi. San moi luon cho quan tri vien duyet.
 *
 * <p>Gio hoat dong (2.3.7), bang gia (2.3.5) va hinh anh (2.3.6) duoc khai bao o cac buoc
 * rieng sau khi san da duoc tao.
 */
public record CreateVenueRequest(

        @NotBlank(message = "Vui lòng nhập tên sân")
        @Size(min = 3, max = 200, message = "Tên sân từ 3 đến 200 ký tự")
        String name,

        @Size(max = 2000, message = "Mô tả tối đa 2000 ký tự")
        String description,

        @NotBlank(message = "Vui lòng nhập địa chỉ")
        @Size(max = 300, message = "Địa chỉ tối đa 300 ký tự")
        String address,

        @Size(max = 100, message = "Phường/xã tối đa 100 ký tự")
        String ward,

        @NotBlank(message = "Vui lòng chọn quận/huyện")
        String district,

        @NotNull(message = "Vui lòng chọn vị trí sân trên bản đồ")
        BigDecimal latitude,

        @NotNull(message = "Vui lòng chọn vị trí sân trên bản đồ")
        BigDecimal longitude,

        @NotBlank(message = "Vui lòng nhập số điện thoại của sân")
        @Pattern(regexp = "^[0-9+ .\\-()]{8,20}$", message = "Số điện thoại không đúng định dạng")
        String phone,

        @Email(message = "Email không đúng định dạng")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String email,

        @Valid
        @Size(max = 20, message = "Tối đa 20 tiện ích")
        List<VenueServiceInput> services,

        @NotEmpty(message = "Sân phải có ít nhất một sân con")
        @Size(max = 30, message = "Tối đa 30 sân con")
        List<@Valid CourtInput> courts) {

    public CreateVenueRequest {
        name = trimToNull(name);
        description = trimToNull(description);
        address = trimToNull(address);
        ward = trimToNull(ward);
        district = trimToNull(district);
        phone = trimToNull(phone);
        email = trimToNull(email);
        services = services == null ? List.of() : services;
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
