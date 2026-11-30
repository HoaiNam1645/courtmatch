package com.courtly.api.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Huy dat san (2.1.31). Giao dien co modal chon ly do. */
public record CancelBookingRequest(

        @NotBlank(message = "Vui lòng chọn lý do hủy")
        @Size(max = 255, message = "Lý do tối đa 255 ký tự")
        String reason) {

    public CancelBookingRequest {
        reason = reason == null ? null : reason.trim();
    }
}
