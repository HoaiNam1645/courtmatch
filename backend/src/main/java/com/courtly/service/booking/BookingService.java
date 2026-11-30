package com.courtly.service.booking;

import com.courtly.api.booking.dto.BookingDetailResponse;
import com.courtly.api.booking.dto.BookingSummaryResponse;
import com.courtly.api.booking.dto.CancelBookingRequest;
import com.courtly.api.booking.dto.CreateBookingRequest;
import com.courtly.api.booking.dto.QuoteRequest;
import com.courtly.api.booking.dto.QuoteResponse;
import com.courtly.api.booking.dto.RejectBookingRequest;
import com.courtly.common.PageResponse;
import com.courtly.common.enums.BookingItemStatus;
import com.courtly.common.enums.BookingStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.booking.BookingStatusHistory;
import com.courtly.domain.venue.Court;
import com.courtly.domain.venue.CourtRepository;
import com.courtly.domain.venue.VenueImageRepository;
import com.courtly.service.payment.PaymentService;
import com.courtly.service.finance.CommissionService;
import com.courtly.service.voucher.VoucherService;
import com.courtly.domain.venue.Venue;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import com.courtly.domain.review.VenueReview;
import com.courtly.domain.review.VenueReviewRepository;
import com.courtly.domain.payment.BookingDispute;
import com.courtly.service.dispute.BookingDisputeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dat san: tao don (2.1.28), xem (2.1.29, 2.1.30), huy (2.1.31), lich su (2.1.32). */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {


    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int MAX_CODE_ATTEMPTS = 5;

    /** Cac tab o man hinh lich su dat san (2.1.32). */
    private static final Map<String, List<BookingStatus>> TABS = Map.of(
            "upcoming", List.of(BookingStatus.CONFIRMED),
            "pending", List.of(BookingStatus.PENDING_OWNER_CONFIRMATION,
                    BookingStatus.AWAITING_PAYMENT),
            "completed", List.of(BookingStatus.COMPLETED),
            "cancelled", List.of(BookingStatus.REJECTED, BookingStatus.CANCELLED,
                    BookingStatus.EXPIRED, BookingStatus.REFUNDED),
            "all", List.of(BookingStatus.values()));

    private final com.courtly.service.notification.BookingNotifier bookingNotifier;
    private final BookingRepository bookingRepository;
    private final CourtRepository courtRepository;
    private final UserRepository userRepository;
    private final VenueImageRepository venueImageRepository;
    private final QuoteService quoteService;
    private final PaymentService paymentService;
    private final CommissionService commissionService;
    private final com.courtly.service.owner.OwnerRestrictionService restrictionService;
    private final VoucherService voucherService;
    private final VenueReviewRepository venueReviewRepository;
    private final BookingDisputeService disputeService;
    private final com.courtly.domain.review.ReportRepository reportRepository;
    private final com.courtly.service.review.VenueReviewService reviewService;
    private final com.courtly.domain.venue.VenueOperatingHoursRepository operatingHoursRepository;
    private final CancellationPolicy cancellationPolicy;
    private final com.courtly.service.notification.VoucherNotifier voucherNotifier;

    /**
     * Tao yeu cau dat san (2.1.28).
     *
     * <p>So tien duoc tinh lai o day tu court_price_rules, khong nhan tu client.
     * Lich trong cung duoc kiem tra lai; neu hai nguoi bam cung luc thi exclusion
     * constraint {@code booking_items_no_overlap} o database chan ban thua.
     */
    @Transactional
    public BookingDetailResponse create(UUID userId, CreateBookingRequest request) {
        QuoteResponse quote = quoteService.quote(new QuoteRequest(
                request.courtId(), request.startTime(), request.durationMinutes()));

        if (!quote.available()) {
            throw ApiException.conflict(ErrorCode.BOOKING_SLOT_TAKEN,
                    quote.unavailableReason(),
                    Map.of("startTime", quote.unavailableReason()));
        }
        if (quote.totalAmount() == null) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Khung giờ này chưa có bảng giá.", Map.of());
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        Court court = courtRepository.findById(request.courtId()).orElseThrow();
        Venue venue = court.getVenue();
        // B2 - chu san co cong no hoa hong qua han vuot nguong thi khong nhan booking moi.
        restrictionService.requireAcceptingBookings(venue.getOwner().getId());
        // S2 - han duyet chi dem trong gio mo cua va ket thuc truoc gio choi 15 phut; qua gan thi khong nhan dat.
        Instant responseDeadline = OwnerResponseDeadline.compute(Instant.now(), quote.startTime(),
                        operatingHoursRepository.findAllByVenueIdOrderByDayOfWeekAsc(venue.getId()))
                .orElseThrow(() -> ApiException.conflict(ErrorCode.BOOKING_TOO_SOON,
                        "Khung giờ này quá gần, chủ sân không kịp duyệt. Vui lòng chọn giờ khác hoặc gọi sân.",
                        Map.of("startTime", "Khung giờ quá gần giờ chơi")));
        // S5 + danh doi: toi da 3 nguoi choi cung, moi nguoi la nguoi choi khac dang hoat dong.
        List<UUID> partnerIds = request.allPartnerIds();
        if (partnerIds.size() > 3) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Mời tối đa 3 người chơi cùng.",
                    Map.of("partnerUserIds", "Mời tối đa 3 người chơi cùng"));
        }
        List<User> partners = partnerIds.stream().map(id -> requirePartner(user, id)).toList();
        // B4 - voucher: kiem tra va khoa truoc khi tao booking; Courtly chiu phan giam.
        VoucherService.Application voucher = request.voucherCode() == null ? null
                : voucherService.prepare(userId, request.voucherCode(), quote.totalAmount());
        Instant now = Instant.now();

        Booking booking = new Booking();
        booking.setId(UUID.randomUUID());
        booking.setBookingCode(nextBookingCode());
        booking.setUser(user);
        booking.setVenue(venue);
        booking.setStatus(BookingStatus.PENDING_OWNER_CONFIRMATION);
        booking.setTotalAmount(quote.totalAmount());
        // S5 - moi nguoi choi cung phai duoc bao va tra loi; chua tra loi thi o trang thai duoc moi.
        for (int index = 0; index < partners.size(); index++) {
            booking.getPartners().add(new com.courtly.domain.booking.BookingPartner(booking, partners.get(index), (short) (index + 1)));
        }
        if (voucher != null) {
            booking.setVoucher(voucher.voucher());
            booking.setDiscountAmount(voucher.discountAmount());
        }
        booking.setNote(request.note());
        booking.setCreatedAt(now);
        booking.setPriceLockedAt(now);
        booking.setOwnerResponseExpiresAt(responseDeadline);

        BookingItem item = new BookingItem();
        item.setId(UUID.randomUUID());
        item.setBooking(booking);
        item.setCourt(court);
        item.setStartTime(quote.startTime());
        item.setEndTime(quote.endTime());
        item.setPrice(quote.totalAmount());
        item.setStatus(BookingItemStatus.PENDING);
        item.setCreatedAt(now);
        booking.getItems().add(item);

        addHistory(booking, null, BookingStatus.PENDING_OWNER_CONFIRMATION,
                "Đã gửi yêu cầu cho chủ sân", user, now);

        try {
            bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException e) {
            // Hai nguoi cung dat mot khung gio: lop nghiep vu o tren da kiem tra nhung
            // van co the cung vuot qua. Exclusion constraint la chot chan cuoi cung.
            log.info("Dat trung khung gio tren san {}", court.getId());
            throw ApiException.conflict(ErrorCode.BOOKING_SLOT_TAKEN,
                    "Khung giờ này vừa có người đặt. Vui lòng chọn giờ khác.",
                    Map.of("startTime", "Khung giờ vừa bị giữ"));
        }

        if (voucher != null) {
            voucherService.record(voucher, user, booking);
        }
        // S1 - chu san phai biet ngay vi han duyet ngan; gui sau khi luu thanh cong de khong bao yeu cau bi trung gio.
        bookingNotifier.requested(booking);
        bookingNotifier.partnerInvited(booking);
        log.info("Tao don {} cho nguoi dung {}", booking.getBookingCode(), userId);
        return toDetail(booking, now);
    }

    /** Nguoi choi cung (B5) phai la mot nguoi choi khac dang hoat dong. */
    private User requirePartner(User user, UUID partnerId) {
        User partner = userRepository.findById(partnerId).orElse(null);
        if (partner == null || partner.getId().equals(user.getId()) || partner.getStatus() != com.courtly.common.enums.UserStatus.ACTIVE
                || !userRepository.hasPlayerRole(partnerId)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Người chơi cùng không hợp lệ.",
                    Map.of("partnerUserId", "Chỉ chọn được người chơi khác đang hoạt động"));
        }
        return partner;
    }

    /** Lich su dat san cua chinh nguoi dang dang nhap (2.1.32). */
    @Transactional(readOnly = true)
    public PageResponse<BookingSummaryResponse> list(UUID userId, String tab, String q, int page, int size) {
        List<BookingStatus> statuses = TABS.get(tab == null ? "all" : tab);
        if (statuses == null) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Tab không hợp lệ.",
                    Map.of("tab", "Chỉ nhận upcoming, pending, completed, cancelled hoặc all"));
        }

        // "%" nghia la khong loc. Khong truyen NULL - xem ghi chu o BookingRepository.
        String keyword = q == null || q.isBlank() ? "%" : "%" + q.trim() + "%";
        Page<Booking> bookings = bookingRepository.findForUser(
                userId, statuses, keyword, PageRequest.of(page, size));

        // Mot cau truy van cho tat ca anh bia, thay vi moi don mot cau.
        Map<UUID, String> covers = coversFor(bookings.getContent());

        // Mot cau truy van cho danh gia san cua nguoi dat, de nut "Danh gia san" hien dung trang thai (2.3.77).
        Map<UUID, VenueReview> reviews = bookings.isEmpty() ? Map.of()
                : venueReviewRepository.findByUserAndBookings(userId, bookings.getContent().stream().map(Booking::getId).toList())
                .stream().collect(java.util.stream.Collectors.toMap(review -> review.getBooking().getId(), review -> review));
        // Danh gia dang bi chu san bao cao (cho admin): khoa sua/xoa.
        java.util.Set<UUID> reviewsUnderReport = reviews.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(reportRepository.findTargetIdsWithStatus(com.courtly.common.enums.ReportTargetType.VENUE_REVIEW,
                reviews.values().stream().map(VenueReview::getId).toList(),
                java.util.List.of(com.courtly.common.enums.ReportStatus.PENDING, com.courtly.common.enums.ReportStatus.REVIEWING)));
        Instant now = Instant.now();
        return PageResponse.from(bookings, bookings.getContent().stream()
                .map(booking -> {
                    VenueReview review = reviews.get(booking.getId());
                    boolean completed = booking.getStatus() == BookingStatus.COMPLETED;
                    // S5 - B chi xem: khong danh gia san thay nguoi dat.
                    boolean booker = booking.getUser().getId().equals(userId);
                    return toSummary(booking, covers.get(booking.getVenue().getId()),
                            review == null ? null : new BookingSummaryResponse.MyReview(review.getId(), review.getRating(),
                                    review.getComment(), review.getStatus().getValue(), reviewsUnderReport.contains(review.getId())),
                            booker && reviewService.canReview(booking, review != null, now),
                            booker && completed ? reviewService.reviewDeadline(booking) : null, booker ? "booker" : "partner");
                })
                .toList());
    }

    /** Booking queue for the venue owner to review and operate. */
    @Transactional(readOnly = true)
    public PageResponse<BookingSummaryResponse> listForOwner(UUID ownerId, String status, int page, int size) {
        List<BookingStatus> statuses;
        if (status == null || status.isBlank() || "all".equals(status)) {
            statuses = List.of(BookingStatus.values());
        } else {
            try {
                statuses = List.of(BookingStatus.from(status));
            } catch (IllegalArgumentException exception) {
                throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                        "Trạng thái booking không hợp lệ.", Map.of("status", exception.getMessage()));
            }
        }
        Page<Booking> bookings = bookingRepository.findForOwner(
                ownerId, statuses, PageRequest.of(page, size));
        Map<UUID, String> covers = coversFor(bookings.getContent());
        return PageResponse.from(bookings, bookings.getContent().stream()
                .map(booking -> toSummary(booking, covers.get(booking.getVenue().getId()), null, false, null, "owner"))
                .toList());
    }

    /** Chi tiet don (2.1.29, 2.1.30). Chi chu don moi xem duoc. */
    @Transactional(readOnly = true)
    public BookingDetailResponse getDetail(UUID userId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn đặt sân."));
        if (booking.getUser().getId().equals(userId)) {
            return toDetail(booking, Instant.now(), true);
        }
        // S5 - doi tac B xem duoc (chi xem) khi chua tu choi; nguoi khac khong biet don co ton tai.
        if (isInvitedPartner(booking, userId)) {
            return toDetail(booking, Instant.now(), false, userId);
        }
        throw ApiException.notFound("Không tìm thấy đơn đặt sân.");
    }

    private static boolean isInvitedPartner(Booking booking, UUID userId) {
        return booking.partnerOf(userId).filter(partner -> !partner.isDeclined()).isPresent();
    }

    /**
     * S5 - doi tac B tra loi loi moi choi cung: tham gia hoac khong tham gia (kem ly do tuy chon).
     * Khong tham gia thi go B khoi booking (danh dau declined), booking giu nguyen. Nguoi dat duoc bao.
     * Tra loi duoc khi booking con dang xu ly va chua toi gio choi; da tham gia van doi sang khong tham gia duoc.
     */
    @Transactional
    public BookingDetailResponse respondAsPartner(UUID userId, UUID bookingId, boolean join, String reason) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn đặt sân."));
        if (!isInvitedPartner(booking, userId)) {
            throw ApiException.notFound("Không tìm thấy đơn đặt sân.");
        }
        Instant now = Instant.now();
        boolean active = booking.getStatus() == BookingStatus.PENDING_OWNER_CONFIRMATION
                || booking.getStatus() == BookingStatus.AWAITING_PAYMENT || booking.getStatus() == BookingStatus.CONFIRMED;
        Instant start = booking.getItems().stream().map(BookingItem::getStartTime).min(Comparator.naturalOrder()).orElse(now);
        if (!active || !start.isAfter(now)) {
            throw ApiException.conflict(ErrorCode.BOOKING_REVIEW_INVALID, "Booking này không còn nhận trả lời.", Map.of());
        }
        com.courtly.common.enums.BookingPartnerStatus next = join
                ? com.courtly.common.enums.BookingPartnerStatus.ACCEPTED : com.courtly.common.enums.BookingPartnerStatus.DECLINED;
        com.courtly.domain.booking.BookingPartner partner = booking.partnerOf(userId).orElseThrow();
        if (partner.getStatus() == next) {
            return toDetail(booking, now, false, userId);
        }
        partner.setStatus(next);
        partner.setRespondedAt(now);
        partner.setDeclineReason(join || reason == null || reason.isBlank() ? null : reason.trim());
        bookingRepository.save(booking);
        bookingNotifier.partnerResponded(booking, partner);
        return toDetail(booking, now, false, userId);
    }

    /**
     * Huy dat san (2.1.31).
     *
     * <p>Chi huy duoc khi don dang cho owner, cho thanh toan hoac confirmed, va chua toi gio choi.
     */
    @Transactional
    public BookingDetailResponse cancel(UUID userId, UUID bookingId, CancelBookingRequest request) {
        Booking booking = requireOwnBooking(userId, bookingId);
        Instant now = Instant.now();

        // S4 - moc huy va muc hoan theo gio choi; so tien hoan luon tinh lai o server.
        CancellationPolicy.Quote quote = cancellationQuote(booking, now);
        if (!quote.cancellable()) {
            throw ApiException.conflict(ErrorCode.BOOKING_NOT_CANCELLABLE, quote.reason(), Map.of());
        }

        BookingStatus previous = booking.getStatus();
        booking.setStatus(BookingStatus.CANCELLED);
        voucherService.release(booking);
        booking.setCancelledAt(now);
        booking.setCancellationReason(request.reason());
        // Doi trang thai tung khung gio de giai phong cho cho nguoi khac dat.
        booking.getItems().forEach(item -> item.setStatus(BookingItemStatus.CANCELLED));
        String note = quote.paid()
                ? "%s (hoan %d%%: %s d)".formatted(request.reason(), quote.refundPercent(), quote.refundAmount().toPlainString())
                : request.reason();
        addHistory(booking, previous, BookingStatus.CANCELLED, note, booking.getUser(), now);
        paymentService.settleForCancelledBooking(booking, quote.refundAmount(), quote.refundPercent(), booking.getUser(), now);
        bookingNotifier.cancelledByPlayer(booking, quote.refundAmount(), quote.refundPercent());

        bookingRepository.save(booking);
        log.info("Huy don {}", booking.getBookingCode());
        return toDetail(booking, now, true);
    }

    private CancellationPolicy.Quote cancellationQuote(Booking booking, Instant now) {
        return cancellationPolicy.quote(booking, paymentService.latestForBooking(booking.getId()).orElse(null), now);
    }

    private Booking requireOwnBooking(UUID userId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn đặt sân."));
        if (!booking.getUser().getId().equals(userId)) {
            // Khong tiet lo don co ton tai hay khong.
            throw ApiException.notFound("Không tìm thấy đơn đặt sân.");
        }
        return booking;
    }

    /**
     * Ma don dang CT-yyyyMMdd-NNNN.
     *
     * <p>Hai request cung luc co the ra cung so, khi do unique index se chan va vong lap
     * thu lai. Dung lai sau vai lan de khong quay vo han.
     */
    private String nextBookingCode() {
        LocalDate today = LocalDate.now(AvailabilityService.ZONE);
        Instant dayStart = today.atStartOfDay(AvailabilityService.ZONE).toInstant();
        Instant dayEnd = today.plusDays(1).atStartOfDay(AvailabilityService.ZONE).toInstant();
        long countToday = bookingRepository.countCreatedBetween(dayStart, dayEnd);

        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            String code = "CT-%s-%04d".formatted(today.format(CODE_DATE), countToday + 1 + attempt);
            if (!bookingRepository.existsByBookingCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Không sinh được mã đơn sau " + MAX_CODE_ATTEMPTS + " lan thu.");
    }

    private void addHistory(Booking booking, BookingStatus from, BookingStatus to,
                            String reason, User changedBy, Instant at) {
        BookingStatusHistory history = new BookingStatusHistory();
        history.setId(UUID.randomUUID());
        history.setBooking(booking);
        history.setOldStatus(from);
        history.setNewStatus(to);
        history.setReason(reason);
        history.setChangedBy(changedBy);
        history.setCreatedAt(at);
        booking.getStatusHistory().add(history);
    }

    private static BookingSummaryResponse toSummary(Booking booking, String coverImageUrl,
                                                    BookingSummaryResponse.MyReview review, boolean canReview, Instant reviewDeadline,
                                                    String viewerRole) {
        BookingItem first = booking.getItems().stream()
                .min(Comparator.comparing(BookingItem::getStartTime))
                .orElse(null);

        return new BookingSummaryResponse(
                booking.getId(),
                booking.getBookingCode(),
                booking.getStatus(),
                booking.getTotalAmount(),
                booking.getVenue().getId(),
                booking.getVenue().getSlug(),
                booking.getVenue().getName(),
                booking.getVenue().getAddress(),
                coverImageUrl,
                first == null ? null : first.getCourt().getName(),
                first == null ? null : first.getStartTime(),
                first == null ? null : first.getEndTime(),
                activeDeadline(booking),
                booking.getCreatedAt(),
                review,
                canReview,
                reviewDeadline,
                viewerRole,
                booking.getUser().getFullName(),
                BookingSummaryResponse.partnersOf(booking));
    }

    private Map<UUID, String> coversFor(List<Booking> bookings) {
        Set<UUID> venueIds = bookings.stream()
                .map(booking -> booking.getVenue().getId())
                .collect(Collectors.toSet());
        if (venueIds.isEmpty()) {
            return Map.of();
        }
        return venueImageRepository.findCoversByVenueIds(venueIds).stream()
                .collect(Collectors.toMap(
                        VenueImageRepository.VenueCoverView::getVenueId,
                        VenueImageRepository.VenueCoverView::getImageUrl));
    }

    private BookingDetailResponse toDetail(Booking booking, Instant now) {
        return toDetail(booking, now, false);
    }

    /** {@code forBooker}: chi nguoi dat moi thay bao cao dang xu ly va nut "Bao cao van de" (2.3.85). */
    private BookingDetailResponse toDetail(Booking booking, Instant now, boolean forBooker) {
        return toDetail(booking, now, forBooker, null);
    }

    /** @param partnerViewer nguoi xem la doi tac B (chi xem), null neu khong phai. */
    private BookingDetailResponse toDetail(Booking booking, Instant now, boolean forBooker, UUID partnerViewer) {
        Venue venue = booking.getVenue();
        BookingDispute activeDispute = forBooker ? disputeService.findActive(booking.getId()).orElse(null) : null;
        String coverImageUrl = coversFor(List.of(booking)).get(venue.getId());
        CancellationPolicy.Quote cancellation = cancellationQuote(booking, now);

        return new BookingDetailResponse(
                booking.getId(),
                booking.getBookingCode(),
                booking.getStatus(),
                booking.getTotalAmount(),
                booking.getDiscountAmount(),
                booking.getPayableAmount(),
                booking.getVoucher() == null ? null : booking.getVoucher().getCode(),
                booking.getNote(),
                activeDeadline(booking),
                booking.getConfirmedAt(),
                booking.getCancelledAt(),
                booking.getCancellationReason(),
                booking.getCreatedAt(),
                partnerViewer == null && cancellation.cancellable(),
                new BookingDetailResponse.VenueInfo(
                        venue.getId(), venue.getSlug(), venue.getName(),
                        venue.getAddress(), venue.getPhone(), coverImageUrl,
                        venue.getLatitude(), venue.getLongitude()),
                booking.getItems().stream()
                        .sorted(Comparator.comparing(BookingItem::getStartTime))
                        .map(item -> new BookingDetailResponse.Item(
                                item.getId(), item.getCourt().getId(), item.getCourt().getName(),
                                item.getStartTime(), item.getEndTime(), item.getPrice(), item.getStatus()))
                        .toList(),
                booking.getStatusHistory().stream()
                        .sorted(Comparator.comparing(BookingStatusHistory::getCreatedAt))
                        .map(history -> new BookingDetailResponse.StatusChange(
                                history.getOldStatus(), history.getNewStatus(), history.getReason(),
                                history.getChangedBy() == null, history.getCreatedAt()))
                        .toList(),
                booking.getPartners().stream().map(partner -> new BookingDetailResponse.Partner(partner.getUser().getId(),
                        partner.getUser().getFullName(), partner.getStatus().getValue(), partner.getRespondedAt(),
                        partner.getDeclineReason())).toList(),
                forBooker && disputeService.canReport(booking, activeDispute != null, now),
                forBooker && BookingDisputeService.REPORTABLE.contains(booking.getStatus()) ? disputeService.reportDeadline(booking) : null,
                forBooker && disputeService.hasConfirmedPayment(booking.getId()),
                activeDispute == null ? null : new BookingDetailResponse.Dispute(activeDispute.getId(), activeDispute.getStatus(),
                        activeDispute.getCategory(), activeDispute.getCreatedAt(), activeDispute.getOwnerResponseDeadline()),
                !forBooker ? null : new BookingDetailResponse.Cancellation(cancellation.cancellable(), cancellation.reason(),
                        cancellation.paid(), cancellation.paidAmount(), cancellation.refundPercent(), cancellation.refundAmount(),
                        cancellation.fullRefundUntil(), cancellation.cancelUntil()),
                partnerViewer != null ? "partner" : "booker",
                booking.getUser().getFullName());
    }

    /** Owner accepts the request and opens the direct-payment step. */
    @Transactional
    public BookingDetailResponse accept(UUID ownerId, UUID bookingId) {
        Booking booking = requireOwnerBooking(ownerId, bookingId);
        if (booking.getStatus() != BookingStatus.PENDING_OWNER_CONFIRMATION) {
            throw ApiException.conflict(ErrorCode.BOOKING_REVIEW_INVALID,
                    "Booking không còn chờ chủ sân duyệt.", Map.of());
        }

        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản chủ sân."));
        Instant now = Instant.now();
        if (booking.getOwnerResponseExpiresAt() != null
                && !booking.getOwnerResponseExpiresAt().isAfter(now)) {
            throw ApiException.conflict(ErrorCode.BOOKING_REVIEW_INVALID,
                    "Yêu cầu đã quá hạn phản hồi.", Map.of());
        }
        booking.setStatus(BookingStatus.AWAITING_PAYMENT);
        booking.setOwnerRespondedAt(now);
        booking.setOwnerRespondedBy(owner);
        booking.setOwnerResponseExpiresAt(null);
        booking.setPaymentExpiresAt(now.plus(PaymentService.PAYMENT_WINDOW_MINUTES, ChronoUnit.MINUTES));
        addHistory(booking, BookingStatus.PENDING_OWNER_CONFIRMATION, BookingStatus.AWAITING_PAYMENT,
                "Chủ sân đã chấp nhận, chờ người chơi thanh toán", owner, now);
        paymentService.createFor(booking, now);
        bookingNotifier.accepted(booking, PaymentService.PAYMENT_WINDOW_MINUTES);
        return toDetail(booking, now);
    }

    /** Owner rejects the request and immediately releases the court slot. */
    @Transactional
    public BookingDetailResponse reject(UUID ownerId, UUID bookingId, RejectBookingRequest request) {
        Booking booking = requireOwnerBooking(ownerId, bookingId);
        if (booking.getStatus() != BookingStatus.PENDING_OWNER_CONFIRMATION) {
            throw ApiException.conflict(ErrorCode.BOOKING_REVIEW_INVALID,
                    "Booking không còn chờ chủ sân duyệt.", Map.of());
        }

        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản chủ sân."));
        Instant now = Instant.now();
        booking.setStatus(BookingStatus.REJECTED);
        voucherService.release(booking);
        booking.setOwnerRespondedAt(now);
        booking.setOwnerRespondedBy(owner);
        booking.setOwnerResponseExpiresAt(null);
        booking.setRejectedAt(now);
        booking.setRejectionReason(request.reason().trim());
        booking.getItems().forEach(item -> item.setStatus(BookingItemStatus.CANCELLED));
        addHistory(booking, BookingStatus.PENDING_OWNER_CONFIRMATION, BookingStatus.REJECTED,
                request.reason().trim(), owner, now);
        bookingNotifier.rejected(booking, request.reason().trim());
        return toDetail(booking, now);
    }

    /** Dung cho job het han (2.1.42) va cac cho khac can doi trang thai he thong. */
    @Transactional
    public int expireOverdueBookings() {
        Instant now = Instant.now();
        List<Booking> overdue = bookingRepository.findExpiredPending(now);

        for (Booking booking : overdue) {
            BookingStatus previous = booking.getStatus();
            booking.setStatus(BookingStatus.EXPIRED);
            voucherService.release(booking);
            booking.getItems().forEach(item -> item.setStatus(BookingItemStatus.EXPIRED));
            String reason = previous == BookingStatus.PENDING_OWNER_CONFIRMATION
                    ? "Chủ sân không phản hồi đúng hạn"
                    : "Quá hạn thanh toán";
            addHistory(booking, previous, BookingStatus.EXPIRED, reason, null, now);
            bookingNotifier.expired(booking, previous == BookingStatus.PENDING_OWNER_CONFIRMATION);
        }

        if (!overdue.isEmpty()) {
            bookingRepository.saveAll(overdue);
            log.info("Da huy {} don qua han thanh toan", overdue.size());
        }
        return overdue.size();
    }

    /**
     * Marks played bookings completed and creates exactly one commission snapshot.
     *
     * <p>Booking chu san chua bam xac nhan thu tien nhung nguoi choi da bao thanh toan cung duoc
     * hoan thanh sau gio choi; thanh toan van o trang thai payer_reported nen giao dien danh dau
     * "chua xac nhan thu tien".
     */
    @Transactional
    public int completeFinishedBookings() {
        Instant now = Instant.now();
        int count = 0;
        for (Booking booking : bookingRepository.findConfirmedFinished(now)) {
            complete(booking, "Khung giờ chơi đã kết thúc", now);
            count++;
        }
        for (Booking booking : bookingRepository.findUnconfirmedFinished(now)) {
            complete(booking, "Khung giờ chơi đã kết thúc, chủ sân chưa xác nhận thu tiền", now);
            count++;
        }
        return count;
    }

    private void complete(Booking booking, String reason, Instant now) {
        BookingStatus previous = booking.getStatus();
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedAt(now);
        booking.setPaymentExpiresAt(null);
        booking.getItems().forEach(item -> item.setStatus(BookingItemStatus.COMPLETED));
        addHistory(booking, previous, BookingStatus.COMPLETED, reason, null, now);
        commissionService.createForCompletedBooking(booking, now);
        bookingNotifier.completed(booking, reviewService.reviewDeadline(booking));
        voucherNotifier.checkPlayer(booking.getUser().getId());
    }

    private Booking requireOwnerBooking(UUID ownerId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn đặt sân."));
        if (!booking.getVenue().getOwner().getId().equals(ownerId)) {
            throw ApiException.notFound("Không tìm thấy đơn đặt sân.");
        }
        return booking;
    }

    private static Instant activeDeadline(Booking booking) {
        return booking.getStatus() == BookingStatus.PENDING_OWNER_CONFIRMATION
                ? booking.getOwnerResponseExpiresAt()
                : booking.getPaymentExpiresAt();
    }
}
