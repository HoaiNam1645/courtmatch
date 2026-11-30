package com.courtly.api.partner.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;

/** Dieu kien tim doi tac cho mot buoi choi cu the (2.2.20 - 2.2.23). */
public record PartnerSearchQuery(

        @NotNull(message = "Vui lòng chọn khu vực chơi")
        UUID preferredLocationId,

        @NotNull(message = "Vui lòng chọn ngày giờ chơi")
        @Future(message = "Thời gian chơi phải ở tương lai")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
        Instant scheduledAt,

        @NotNull(message = "Vui lòng chọn thời lượng")
        @Min(value = 30, message = "Thời lượng tối thiểu 30 phút")
        @Max(value = 240, message = "Thời lượng tối đa 240 phút")
        Integer durationMinutes,

        @Min(value = 50, message = "Độ lệch Elo từ 50 đến 500")
        @Max(value = 500, message = "Độ lệch Elo từ 50 đến 500")
        Integer maxRatingDifference,

        @Min(value = 0, message = "Số trang bắt đầu từ 0")
        Integer page,

        @Min(value = 1, message = "Kích thước trang từ 1 đến 100")
        @Max(value = 100, message = "Kích thước trang từ 1 đến 100")
        Integer size,

        /** Danh sach da xep hang cua lan tim truoc (tu trang 1); gui lai de cac trang sau dung dung mot model va thu tu. */
        UUID listId) {

    public int ratingDifference() {
        return maxRatingDifference == null ? 200 : maxRatingDifference;
    }

    public int pageNumber() {
        return page == null ? 0 : page;
    }

    public int pageSize() {
        return size == null ? 20 : size;
    }
}
