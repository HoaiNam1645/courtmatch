package com.courtly.api.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreatePartnerReviewRequest(
        @NotNull(message = "Không được để trống") UUID matchId,
        @NotNull(message = "Không được để trống") UUID reviewedUserId,
        @NotNull(message = "Không được để trống")
        @Min(value = 1, message = "Điểm sao phải từ 1 đến 5")
        @Max(value = 5, message = "Điểm sao phải từ 1 đến 5") Integer rating,
        @Size(max = 1000, message = "Nhận xét tối đa 1000 ký tự") String comment) {
}
