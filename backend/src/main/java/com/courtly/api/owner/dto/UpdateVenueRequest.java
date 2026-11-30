package com.courtly.api.owner.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 2.3.4 - cap nhat thong tin chung va tien ich cua san.
 *
 * <p>San con duoc them / sua qua API rieng vi moi san con co trang thai va booking rieng.
 * Danh sach tien ich gui len thay the toan bo danh sach cu.
 */
public record UpdateVenueRequest(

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
        List<VenueServiceInput> services) {

    public UpdateVenueRequest {
        name = CreateVenueRequest.trimToNull(name);
        description = CreateVenueRequest.trimToNull(description);
        address = CreateVenueRequest.trimToNull(address);
        ward = CreateVenueRequest.trimToNull(ward);
        district = CreateVenueRequest.trimToNull(district);
        phone = CreateVenueRequest.trimToNull(phone);
        email = CreateVenueRequest.trimToNull(email);
        services = services == null ? List.of() : services;
    }
}
