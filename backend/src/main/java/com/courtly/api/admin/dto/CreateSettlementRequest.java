package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** 2.3.45 - chot ky: gom hoa hong chua doi soat cua mot chu san trong khoang ngay thanh mot ky. */
public record CreateSettlementRequest(
        @NotNull(message = "Chủ sân là bắt buộc") UUID ownerId,
        @NotNull(message = "Ngày bắt đầu là bắt buộc") LocalDate periodFrom,
        @NotNull(message = "Ngày kết thúc là bắt buộc") LocalDate periodTo,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {
}
