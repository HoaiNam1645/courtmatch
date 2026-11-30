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
        @NotBlank(message = "Hãy chọn đối tượng báo cáo")
        @Pattern(regexp = "user|partner_review", message = "Chỉ báo cáo người chơi hoặc đánh giá đối tác") String targetType,
        @NotNull(message = "Hãy chọn đối tượng báo cáo") UUID targetId,
        @NotBlank(message = "Hãy chọn lý do") String reason,
        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự") String description) {
}
