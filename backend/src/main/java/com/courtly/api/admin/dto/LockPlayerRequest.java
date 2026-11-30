package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 2.3.31 - khoa nguoi choi, bat buoc co ly do. */
public record LockPlayerRequest(
        @NotBlank(message = "Vui lòng nhập lý do khóa")
        @Size(min = 3, max = 500, message = "Lý do từ 3 đến 500 ký tự")
        String reason) {

    public LockPlayerRequest {
        reason = reason == null ? null : reason.trim();
    }
}
