package com.courtly.api.owner.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 2.3.7 - gio hoat dong cua ca tuan; phai gui du 7 ngay, moi ngay mot lan. */
public record UpdateOperatingHoursRequest(
        @NotNull(message = "Thiếu giờ hoạt động")
        @Size(min = 7, max = 7, message = "Phải khai báo đủ 7 ngày trong tuần")
        List<@Valid OperatingHoursInput> days) {
}
