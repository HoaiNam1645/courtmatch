package com.courtly.api.match.dto;

import java.time.Instant;
import java.util.UUID;

public record MatchSuggestionResponse(
        UUID bookingId,
        String bookingCode,
        UUID venueId,
        String venueName,
        UUID courtId,
        String courtName,
        Instant playedAt,
        int durationMinutes,
        UUID partnerUserId,
        String partnerName,
        /* Moi nguoi con lai cua booking (nguoi dat, nguoi choi cung chua tu choi); partnerUserId la nguoi dau tien. */
        java.util.List<Mate> mates) {

    public record Mate(UUID id, String fullName) {
    }
}
