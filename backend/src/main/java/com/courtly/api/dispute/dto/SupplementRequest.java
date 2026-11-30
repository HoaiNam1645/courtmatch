package com.courtly.api.dispute.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Noi dung bo sung thong tin cho bao cao dang xu ly (2.3.91). */
public record SupplementRequest(
        @NotBlank(message = "Vui lòng nhập nội dung bổ sung")
        @Size(max = 2000, message = "Nội dung tối đa 2000 ký tự") String content) {
}
