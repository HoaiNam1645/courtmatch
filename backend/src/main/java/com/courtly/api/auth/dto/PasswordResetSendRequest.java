package com.courtly.api.auth.dto;

import com.courtly.common.enums.ResetChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Buoc 1 cua 2.1.5: xin gui ma xac minh.
 *
 * @param channel     kenh nhan ma; hien chi ho tro {@code email}
 * @param destination email da dang ky
 */
public record PasswordResetSendRequest(

        @NotNull(message = "Vui lòng chọn cách nhận mã xác minh")
        ResetChannel channel,

        @NotBlank(message = "Vui lòng nhập email đã đăng ký")
        @Size(max = 255, message = "Email tối đa 255 ký tự")
        String destination) {
}
