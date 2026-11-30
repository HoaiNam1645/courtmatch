package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 2.3.2 - cap nhat ho so chu san.
 *
 * <p>Email la danh tinh dang nhap nen khong sua o day. Trang thai xac minh do quan tri
 * vien quyet dinh, request co gui len cung bi bo qua vi khong co truong tuong ung.
 */
public record UpdateOwnerProfileRequest(

        @NotBlank(message = "Vui lòng nhập tên người liên hệ")
        @Size(min = 2, max = 150, message = "Tên người liên hệ từ 2 đến 150 ký tự")
        String fullName,

        // Kiem tra long o day; chuan hoa va kiem tra chat o service.
        @NotBlank(message = "Vui lòng nhập số điện thoại liên hệ")
        @Pattern(regexp = "^[0-9+ .\\-()]{9,20}$", message = "Số điện thoại không đúng định dạng")
        String phone,

        @NotBlank(message = "Vui lòng nhập tên doanh nghiệp hoặc hộ kinh doanh")
        @Size(max = 200, message = "Tên doanh nghiệp tối đa 200 ký tự")
        String businessName,

        @Pattern(regexp = "^$|^\\d{10}(-\\d{3})?$",
                message = "Mã số thuế gồm 10 số, hoặc 10 số kèm -3 số chi nhánh")
        String taxCode,

        @NotBlank(message = "Vui lòng nhập tên ngân hàng")
        @Size(max = 100, message = "Tên ngân hàng tối đa 100 ký tự")
        String bankName,

        @NotBlank(message = "Vui lòng nhập số tài khoản")
        @Pattern(regexp = "^\\d{6,20}$", message = "Số tài khoản gồm 6 đến 20 chữ số")
        String bankAccountNo,

        @NotBlank(message = "Vui lòng nhập tên chủ tài khoản")
        @Size(max = 150, message = "Tên chủ tài khoản tối đa 150 ký tự")
        String bankAccountName) {

    public UpdateOwnerProfileRequest {
        fullName = trim(fullName);
        phone = trim(phone);
        businessName = trim(businessName);
        taxCode = trim(taxCode);
        bankName = trim(bankName);
        bankAccountNo = bankAccountNo == null ? null : bankAccountNo.replaceAll("\\s", "");
        bankAccountName = trim(bankAccountName);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
