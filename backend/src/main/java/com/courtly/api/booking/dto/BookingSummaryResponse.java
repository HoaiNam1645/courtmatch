package com.courtly.api.booking.dto;

import com.courtly.common.enums.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Mot dong trong lich su dat san (2.1.32). */
public record BookingSummaryResponse(UUID id,
                                     String bookingCode,
                                     BookingStatus status,
                                     BigDecimal totalAmount,
                                     UUID venueId,
                                     String venueSlug,
                                     String venueName,
                                     String venueAddress,
                                     String venueCoverImageUrl,
                                     String courtName,
                                     Instant startTime,
                                     Instant endTime,
                                     Instant expiresAt,
                                     Instant createdAt,
                                     MyReview review,
                                     boolean canReview,
                                     Instant reviewDeadline,
                                     String viewerRole,
                                     String bookerName,
                                     /* Nguoi choi cung chua tu choi (toi da 3), kem trang thai tra loi. */
                                     List<Partner> partners) {

    public record Partner(UUID id, String fullName, String status) {
    }

    /** Nguoi choi cung chua tu choi cua booking, theo thu tu moi. */
    public static List<Partner> partnersOf(com.courtly.domain.booking.Booking booking) {
        return booking.activePartners().stream().map(partner -> new Partner(partner.getUser().getId(),
                partner.getUser().getFullName(), partner.getStatus().getValue())).toList();
    }


    /** Danh gia san cua chinh nguoi dat cho don nay (2.3.77); null khi chua danh gia. */
    public record MyReview(UUID id, int rating, String comment, String status, boolean locked) {
    }
}
