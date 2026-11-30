package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ghi chu bat buoc khi ket luan hoac khoi phuc (2.3.37). */
public record ReviewReportNoteRequest(
        @NotBlank(message = "Vui lòng nhập ghi chú") @Size(min = 3, max = 1000, message = "Ghi chú từ 3 đến 1000 ký tự") String note) {
}
