package com.courtly.api.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * S8 - nguoi choi bao cao mot nguoi choi khac (user) hoac mot danh gia doi tac minh nhan duoc (partner_review).
 *
 * @param description mo ta them, bat buoc tu 10 ky tu khi chon ly do khac
 */
public record CreatePlayerReportRequest(
        @NotBlank(message = "Hay chon doi tuong bao cao")
        @Pattern(regexp = "user|partner_review", message = "Chi bao cao nguoi choi hoac danh gia doi tac") String targetType,
        @NotNull(message = "Hay chon doi tuong bao cao") UUID targetId,
        @NotBlank(message = "Hay chon ly do") String reason,
        @Size(max = 1000, message = "Mo ta toi da 1000 ky tu") String description) {
}
