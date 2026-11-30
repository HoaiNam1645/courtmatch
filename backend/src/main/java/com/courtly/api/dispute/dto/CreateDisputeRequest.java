package com.courtly.api.dispute.dto;

import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import jakarta.validation.constraints.Size;

/** Noi dung bao cao ve don dat san (2.3.85, 2.3.86). */
public record CreateDisputeRequest(
        @NotBlank(message = "Vui lòng chọn loại báo cáo") String category,
        @NotBlank(message = "Vui lòng mô tả vấn đề")
        @Size(max = 2000, message = "Mô tả tối đa 2000 ký tự") String description,
        Boolean refundRequested,
        BigDecimal refundAmount) {
}
