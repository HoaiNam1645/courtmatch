package com.courtly.api.report.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** S8 - bao cao vua gui, va danh muc ly do de chon. */
public record PlayerReportResponse(UUID id, String targetType, UUID targetId, String reason, String reasonLabel, String status,
                                   Instant createdAt) {

    public record Reason(String code, String label, boolean descriptionRequired) {
    }

    public record Reasons(List<Reason> user, List<Reason> partnerReview) {
    }
}
