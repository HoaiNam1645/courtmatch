package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 2.3.14 - tu choi yeu cau dat san: bat buoc chon ly do trong danh muc.
 *
 * @param reasonCode ma ly do (xem RejectReasons); "other" bat buoc co ghi chu
 * @param note       ghi chu them, hien cho nguoi choi
 */
public record RejectBookingRequestRequest(

        @NotBlank(message = "Vui lòng chọn lý do từ chối")
        @Size(max = 50, message = "Mã lý do không hợp lệ")
        String reasonCode,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note) {

    public RejectBookingRequestRequest {
        note = note == null || note.isBlank() ? null : note.trim();
    }
}
