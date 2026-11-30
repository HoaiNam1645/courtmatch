package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 2.3.27 - ly do chu san chua nhan duoc tien nguoi choi bao da tra. */
public record RejectOwnerPaymentRequest(
        @NotBlank(message = "Vui lòng nhập lý do từ chối")
        @Size(min = 3, max = 500, message = "Lý do từ 3 đến 500 ký tự")
        String reason) {

    public RejectOwnerPaymentRequest {
        reason = reason == null ? null : reason.trim();
    }
}
