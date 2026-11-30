package com.courtly.service.match;

import com.courtly.api.match.dto.MatchSuggestionResponse;
import com.courtly.common.PageResponse;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Booking hoan tat chi tao goi y ghi ket qua, khong tu sinh tran rong (2.2.1). */
@Service
@RequiredArgsConstructor
public class MatchSuggestionService {

    private static final int SUGGESTION_DAYS = 30;

    private final BookingRepository bookingRepository;

    @Transactional(readOnly = true)
    public PageResponse<MatchSuggestionResponse> suggestions(UUID userId, int page, int size) {
        Page<Booking> bookings = bookingRepository.findMatchSuggestions(userId,
                Instant.now().minus(SUGGESTION_DAYS, ChronoUnit.DAYS), PageRequest.of(page, size));
        List<MatchSuggestionResponse> content = bookings.getContent().stream()
                .map(booking -> toSuggestion(booking, userId))
                .toList();
        return PageResponse.from(bookings, content);
    }

    /** Nguoi choi cung goi y cho nguoi xem: voi nguoi dat la doi tac B da tham gia, voi B la nguoi dat (S5). */
    private static MatchSuggestionResponse toSuggestion(Booking booking, UUID viewerId) {
        // Nhung nguoi con lai cua booking voi nguoi xem: nguoi dat va nguoi choi cung chua tu choi (toi da 3 nguoi).
        java.util.List<com.courtly.domain.account.User> mates = new java.util.ArrayList<>();
        if (!booking.getUser().getId().equals(viewerId)) {
            mates.add(booking.getUser());
        }
        booking.activePartners().stream().map(com.courtly.domain.booking.BookingPartner::getUser)
                .filter(user -> !user.getId().equals(viewerId)).forEach(mates::add);
        com.courtly.domain.account.User mate = mates.isEmpty() ? null : mates.getFirst();
        BookingItem first = booking.getItems().stream()
                .min(Comparator.comparing(BookingItem::getStartTime))
                .orElse(null);
        return new MatchSuggestionResponse(booking.getId(), booking.getBookingCode(),
                booking.getVenue().getId(), booking.getVenue().getName(),
                first == null ? null : first.getCourt().getId(),
                first == null ? null : first.getCourt().getName(),
                first == null ? booking.getCompletedAt() : first.getStartTime(),
                first == null ? 0 : Math.toIntExact(Duration.between(
                        first.getStartTime(), first.getEndTime()).toMinutes()),
                mate == null ? null : mate.getId(),
                mate == null ? null : mate.getFullName(),
                mates.stream().map(user -> new MatchSuggestionResponse.Mate(user.getId(), user.getFullName())).toList());
    }
}
