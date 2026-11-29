package com.courtly.service.owner;

import com.courtly.api.owner.dto.BookingRequestResponse;
import com.courtly.api.owner.dto.OwnerOverviewResponse;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.payment.BookingDisputeRepository;
import com.courtly.domain.payment.PaymentRepository;
import com.courtly.domain.payment.RefundRepository;
import com.courtly.domain.venue.VenueRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** S1 - dem viec can xu ly cua chu san; chi doc, dung chung quy tac dem voi cac man chi tiet. */
@Service
@RequiredArgsConstructor
public class OwnerOverviewService {

    /** Cung moc "sap het han" voi danh sach bao cao cua chu san (2.3.93). */
    private static final Duration DISPUTE_EXPIRING = Duration.ofHours(6);

    private final VenueRepository venueRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final BookingDisputeRepository disputeRepository;
    private final RefundRepository refundRepository;

    @Transactional(readOnly = true)
    public OwnerOverviewResponse get(UUID ownerId) {
        Instant now = Instant.now();
        List<UUID> venueIds = venueRepository.findIdsByOwnerId(ownerId);
        long pending = venueIds.isEmpty() ? 0 : bookingRepository.countAwaitingOwner(venueIds);
        long expiring = venueIds.isEmpty() ? 0 : bookingRepository.countExpiringSoon(venueIds, now,
                now.plus(Duration.ofMinutes(BookingRequestResponse.EXPIRING_SOON_MINUTES)));
        return new OwnerOverviewResponse(pending, expiring,
                paymentRepository.countForOwner(ownerId, PaymentStatus.PAYER_REPORTED),
                disputeRepository.countAwaitingForOwner(ownerId),
                disputeRepository.countAwaitingBetween(ownerId, now, now.plus(DISPUTE_EXPIRING)),
                refundRepository.countAwaitingOwnerRefund(ownerId), nextRefundRoute(ownerId));
    }

    private String nextRefundRoute(UUID ownerId) {
        List<Object[]> oldest = refundRepository.findOldestAwaitingOwnerRefund(ownerId);
        if (oldest.isEmpty()) {
            return null;
        }
        Object disputeId = oldest.getFirst()[0];
        return disputeId != null ? "/owner/disputes/" + disputeId : "/owner/bookings?booking=" + oldest.getFirst()[1];
    }
}
