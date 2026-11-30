package com.courtly.service.review;

import com.courtly.api.review.dto.MyVenueReviewResponse;
import com.courtly.api.review.dto.VenueReviewRequest;
import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.ReviewStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.review.VenueReview;
import com.courtly.domain.review.VenueReviewRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Danh gia san cua nguoi choi (2.3.77 - 2.3.79).
 *
 * <p>Chi nguoi co don da hoan thanh moi viet duoc, moi don mot danh gia, trong han {@code window-days} ngay sau khi hoan
 * thanh. Moi lan viet/sua/xoa deu tinh lai diem trung binh cua san tu cac danh gia dang hien thi.
 */
@Service
@RequiredArgsConstructor
public class VenueReviewService {

    static final int MAX_COMMENT = 1000;
    static final java.util.List<com.courtly.common.enums.ReportStatus> UNDER_REVIEW =
            java.util.List.of(com.courtly.common.enums.ReportStatus.PENDING, com.courtly.common.enums.ReportStatus.REVIEWING);

    private final VenueReviewRepository reviewRepository;
    private final BookingRepository bookingRepository;
    private final com.courtly.domain.review.ReportRepository reportRepository;
    private final com.courtly.service.notification.ReviewNotifier reviewNotifier;
    @Value("${courtly.reviews.window-days:7}")
    private int windowDays;

    /** 2.3.77 - viet danh gia cho mot don da hoan thanh cua chinh minh. */
    @Transactional
    public MyVenueReviewResponse create(UUID userId, UUID bookingId, VenueReviewRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .filter(item -> item.getUser().getId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn đặt sân này."));
        if (booking.getStatus() != BookingStatus.COMPLETED) {
            throw ApiException.conflict(ErrorCode.VENUE_REVIEW_STATE_INVALID,
                    "Chỉ đánh giá được đơn đã hoàn thành.", java.util.Map.of());
        }
        if (reviewRepository.findByBookingAndUser(bookingId, userId).isPresent()) {
            throw ApiException.conflict(ErrorCode.VENUE_REVIEW_STATE_INVALID,
                    "Bạn đã đánh giá đơn này rồi.", java.util.Map.of());
        }
        if (!Instant.now().isBefore(reviewDeadline(booking))) {
            throw ApiException.conflict(ErrorCode.VENUE_REVIEW_STATE_INVALID,
                    "Đã quá " + windowDays + " ngày kể từ khi đơn hoàn thành, không thể đánh giá nữa.", java.util.Map.of());
        }

        VenueReview review = new VenueReview();
        review.setId(UUID.randomUUID());
        review.setVenue(booking.getVenue());
        review.setUser(booking.getUser());
        review.setBooking(booking);
        review.setRating(request.rating().shortValue());
        review.setComment(cleanComment(request.comment()));
        review.setStatus(ReviewStatus.VISIBLE);
        reviewRepository.saveAndFlush(review);
        // Bao truoc khi tinh lai diem: cau lenh tinh lai xoa bo dem JPA nen sau do khong doc duoc san va chu san.
        reviewNotifier.venueReviewed(review);
        reviewRepository.recalculateVenueRating(booking.getVenue().getId());
        return toResponse(review);
    }

    /** 2.3.78 - sua danh gia cua chinh minh; chi khi dang hien thi (khong sua danh gia dang bi bao cao hoac da bi an). */
    @Transactional
    public MyVenueReviewResponse update(UUID userId, UUID reviewId, VenueReviewRequest request) {
        VenueReview review = requireEditable(userId, reviewId);
        review.setRating(request.rating().shortValue());
        review.setComment(cleanComment(request.comment()));
        reviewRepository.saveAndFlush(review);
        UUID venueId = review.getVenue().getId();
        reviewRepository.recalculateVenueRating(venueId);
        return toResponse(reviewRepository.findOwnedByUser(reviewId, userId).orElseThrow());
    }

    /** 2.3.79 - xoa danh gia cua chinh minh (cung dieu kien nhu sua); nguoi choi viet lai duoc cho cung don. */
    @Transactional
    public void delete(UUID userId, UUID reviewId) {
        VenueReview review = requireEditable(userId, reviewId);
        UUID venueId = review.getVenue().getId();
        reviewRepository.delete(review);
        reviewRepository.flush();
        reviewRepository.recalculateVenueRating(venueId);
    }

    private VenueReview requireEditable(UUID userId, UUID reviewId) {
        VenueReview review = reviewRepository.findOwnedByUser(reviewId, userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đánh giá này."));
        if (review.getStatus() != ReviewStatus.VISIBLE) {
            throw ApiException.conflict(ErrorCode.VENUE_REVIEW_STATE_INVALID,
                    review.getStatus() == ReviewStatus.REPORTED
                            ? "Đánh giá đang bị báo cáo nên tạm thời không thể sửa hoặc xoá."
                            : "Đánh giá đã bị quản trị viên ẩn nên không thể sửa hoặc xoá.",
                    java.util.Map.of());
        }
        // Chu san da bao cao va dang cho xu ly: khoa sua/xoa de khong ne kiem duyet (danh gia van hien thi cong khai).
        if (reportRepository.existsByTargetTypeAndTargetIdAndStatusIn(com.courtly.common.enums.ReportTargetType.VENUE_REVIEW,
                reviewId, UNDER_REVIEW)) {
            throw ApiException.conflict(ErrorCode.VENUE_REVIEW_STATE_INVALID,
                    "Đánh giá đang bị báo cáo nên tạm thời không thể sửa hoặc xoá.", java.util.Map.of());
        }
        return review;
    }

    /** Han cuoi de viet danh gia cho don: moc hoan thanh + so ngay cho phep. */
    public Instant reviewDeadline(Booking booking) {
        return completedMoment(booking).plus(Duration.ofDays(windowDays));
    }

    /** Don co the viet danh gia ngay luc nay (chua danh gia, da hoan thanh, con han). */
    public boolean canReview(Booking booking, boolean alreadyReviewed, Instant now) {
        return booking.getStatus() == BookingStatus.COMPLETED && !alreadyReviewed && now.isBefore(reviewDeadline(booking));
    }

    private static Instant completedMoment(Booking booking) {
        if (booking.getCompletedAt() != null) return booking.getCompletedAt();
        return booking.getItems().stream().map(BookingItem::getEndTime).max(Comparator.naturalOrder())
                .orElse(booking.getCreatedAt());
    }

    static String cleanComment(String comment) {
        if (comment == null) return null;
        String trimmed = comment.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static MyVenueReviewResponse toResponse(VenueReview review) {
        return new MyVenueReviewResponse(review.getId(), review.getVenue().getId(),
                review.getBooking() == null ? null : review.getBooking().getId(), review.getRating(),
                review.getComment(), review.getStatus().getValue(), review.getCreatedAt(), review.getUpdatedAt());
    }
}
