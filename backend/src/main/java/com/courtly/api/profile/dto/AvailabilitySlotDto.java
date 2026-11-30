package com.courtly.api.profile.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;

/**
 * Mot khung gio ranh trong tuan (2.1.10).
 *
 * @param dayOfWeek 1 = Thu hai ... 7 = Chu nhat
 */
public record AvailabilitySlotDto(

        @NotNull(message = "Thiếu thứ trong tuần")
        @Min(value = 1, message = "Thứ trong tuần từ 1 đến 7")
        @Max(value = 7, message = "Thứ trong tuần từ 1 đến 7")
        Short dayOfWeek,

        @NotNull(message = "Thiếu giờ bắt đầu")
        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @NotNull(message = "Thiếu giờ kết thúc")
        @JsonFormat(pattern = "HH:mm")
        LocalTime endTime) {

    @JsonIgnore
    @AssertTrue(message = "Giờ kết thúc phải sau giờ bắt đầu")
    public boolean isTimeRangeValid() {
        return startTime == null || endTime == null || endTime.isAfter(startTime);
    }
}
