package com.courtly.api.partner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Loi nhan moi choi gui toi mot ung vien doi tac (2.2.31). */
public record CreatePartnerRequestRequest(
        @NotNull(message = "Hãy chọn người nhận")
        UUID receiverId,

        @NotBlank(message = "Hãy nhập lời nhắn")
        @Size(max = 500, message = "Lời nhắn tối đa 500 ký tự")
        String message) {
}
