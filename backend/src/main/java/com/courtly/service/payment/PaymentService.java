package com.courtly.service.payment;

import com.courtly.api.payment.dto.PaymentDetailResponse;
import com.courtly.api.payment.dto.RejectPaymentRequest;
import com.courtly.api.payment.dto.ReportPaymentRequest;
import com.courtly.common.enums.BookingItemStatus;
import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.CourtOwnerProfile;
import com.courtly.domain.account.CourtOwnerProfileRepository;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingStatusHistory;
import com.courtly.domain.payment.Payment;
import com.courtly.domain.payment.PaymentRepository;
import com.courtly.domain.payment.PaymentStatusHistory;
import com.courtly.domain.payment.PaymentStatusHistoryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records payments made directly to the venue owner; Courtly never receives the funds. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    public static final int PAYMENT_WINDOW_MINUTES = 30;
    public static final String CASH = "cash";

    private final com.courtly.service.notification.BookingNotifier bookingNotifier;
    private final com.courtly.service.notification.PaymentNotifier paymentNotifier;
    private final PaymentRepository paymentRepository;
    private final PaymentStatusHistoryRepository historyRepository;
    private final CourtOwnerProfileRepository ownerProfileRepository;
    private final UserRepository userRepository;
    private final com.courtly.domain.payment.RefundRepository refundRepository;

    /** Creates payment instructions only after the owner accepts the booking. */
    public Payment createFor(Booking booking, Instant now) {
        User owner = booking.getVenue().getOwner();
        CourtOwnerProfile profile = ownerProfileRepository.findById(owner.getId()).orElse(null);

        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setBooking(booking);
        payment.setRecipientOwner(owner);
        payment.setMethod("owner_bank_transfer");
        // Nguoi choi tra phan sau giam voucher (B4); phan giam do Courtly chiu.
        payment.setAmount(booking.getPayableAmount());
        payment.setStatus(PaymentStatus.AWAITING_PAYMENT);
        payment.setBankName(profile == null ? null : profile.getBankName());
        payment.setBankAccountNo(profile == null ? null : profile.getBankAccountNo());
        payment.setBankAccountName(profile == null ? null : profile.getBankAccountName());
        payment.setReferenceContent(referenceContentOf(booking.getBookingCode()));
        payment.setExpiredAt(booking.getPaymentExpiresAt());
        payment.setCreatedAt(now);
        payment = paymentRepository.save(payment);
        addHistory(payment, null, PaymentStatus.AWAITING_PAYMENT, "Chủ sân đã chấp nhận booking", owner, now);
        return payment;
    }

    @Transactional(readOnly = true)
    public PaymentDetailResponse getDetail(UUID userId, UUID paymentId) {
        return toResponse(requireVisiblePayment(userId, paymentId), Instant.now());
    }

    @Transactional(readOnly = true)
    public PaymentDetailResponse getByBooking(UUID userId, UUID bookingId) {
        Payment payment = paymentRepository.findFirstByBookingIdOrderByCreatedAtDesc(bookingId)
                .orElseThrow(() -> ApiException.notFound("Đơn này chưa có hướng dẫn thanh toán."));
        requireParticipant(userId, payment);
        return toResponse(payment, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<PaymentDetailResponse> listForOwner(UUID ownerId, String statusValue) {
        PaymentStatus status;
        try {
            status = PaymentStatus.from(statusValue);
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED,
                    "Trạng thái thanh toán không hợp lệ.", Map.of("status", exception.getMessage()));
        }
        Instant now = Instant.now();
        return paymentRepository.findForOwnerByStatus(ownerId, status).stream()
                .map(payment -> toResponse(payment, now))
                .toList();
    }

    /** Player reports a direct payment; this alone does not confirm the booking. */
    @Transactional
    public PaymentDetailResponse reportPaid(UUID userId, UUID paymentId, ReportPaymentRequest request) {
        Payment payment = requireVisiblePayment(userId, paymentId);
        if (!payment.getBooking().getUser().getId().equals(userId)) {
            throw ApiException.notFound("Không tìm thấy giao dịch thanh toán.");
        }
        if (payment.getStatus() != PaymentStatus.AWAITING_PAYMENT
                && payment.getStatus() != PaymentStatus.REJECTED) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Giao dịch không ở trạng thái có thể báo đã thanh toán.", Map.of());
        }

        Instant now = Instant.now();
        if (payment.getExpiredAt() != null && !payment.getExpiredAt().isAfter(now)) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Giao dịch đã quá hạn thanh toán.", Map.of());
        }
        PaymentStatus previous = payment.getStatus();
        payment.setMethod(request.method());
        payment.setProofUrl(blankToNull(request.proofUrl()));
        payment.setPayerReportedAt(now);
        payment.setRejectedBy(null);
        payment.setRejectedAt(null);
        payment.setRejectionReason(null);
        payment.setStatus(PaymentStatus.PAYER_REPORTED);
        addHistory(payment, previous, PaymentStatus.PAYER_REPORTED,
                "Người chơi báo đã thanh toán", payment.getBooking().getUser(), now);
        paymentNotifier.playerReported(payment);
        return toResponse(payment, now);
    }

    /**
     * S3 - nguoi choi chon tra tien mat tai san: bo han bao da thanh toan, booking giu cho toi gio choi.
     * Chu san xac nhan da thu khi khach toi; het gio choi chua xac nhan thi booking tu hoan thanh va van tinh hoa hong (B1).
     * Doi y muon chuyen khoan thi van bao da thanh toan duoc nhu binh thuong.
     */
    @Transactional
    public PaymentDetailResponse payAtVenue(UUID userId, UUID paymentId) {
        Payment payment = requireVisiblePayment(userId, paymentId);
        if (!payment.getBooking().getUser().getId().equals(userId)) {
            throw ApiException.notFound("Không tìm thấy giao dịch thanh toán.");
        }
        Instant now = Instant.now();
        if (payment.getStatus() != PaymentStatus.AWAITING_PAYMENT && payment.getStatus() != PaymentStatus.REJECTED) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Chỉ chọn trả tiền mặt được khi booking đang chờ thanh toán.", Map.of());
        }
        if (payment.getExpiredAt() != null && !payment.getExpiredAt().isAfter(now)) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID, "Giao dịch đã quá hạn thanh toán.", Map.of());
        }
        if (isHeldForCash(payment)) {
            return toResponse(payment, now);
        }
        PaymentStatus previous = payment.getStatus();
        payment.setMethod(CASH);
        payment.setExpiredAt(null);
        payment.setStatus(PaymentStatus.AWAITING_PAYMENT);
        payment.setRejectedBy(null);
        payment.setRejectedAt(null);
        payment.setRejectionReason(null);
        payment.getBooking().setPaymentExpiresAt(null);
        addHistory(payment, previous, PaymentStatus.AWAITING_PAYMENT, "Người chơi chọn trả tiền mặt tại sân",
                payment.getBooking().getUser(), now);
        paymentNotifier.payAtVenue(payment);
        return toResponse(payment, now);
    }

    /** S3 - booking dang giu cho cho khach tra tien mat tai san (chua thu). */
    public static boolean isHeldForCash(Payment payment) {
        return payment.getStatus() == PaymentStatus.AWAITING_PAYMENT && CASH.equals(payment.getMethod())
                && payment.getExpiredAt() == null;
    }

    /** Khoan thanh toan moi nhat cua booking (neu chu san da chap nhan). */
    @Transactional(readOnly = true)
    public java.util.Optional<Payment> latestForBooking(UUID bookingId) {
        return paymentRepository.findFirstByBookingIdOrderByCreatedAtDesc(bookingId);
    }

    /**
     * S4 - nguoi choi huy booking: khoan chua thu thi dong lai (cancelled); khoan da thu thi tao khoan hoan cho chu san hoan
     * truc tiep (luong 2.3.108). Goi trong transaction huy booking.
     *
     * @return khoan hoan vua tao, hoac null neu khong co gi phai hoan
     */
    @Transactional
    public com.courtly.domain.payment.Refund settleForCancelledBooking(Booking booking, BigDecimal refundAmount, int refundPercent,
                                                                       User player, Instant now) {
        Payment payment = paymentRepository.findFirstByBookingIdOrderByCreatedAtDesc(booking.getId()).orElse(null);
        if (payment == null) {
            return null;
        }
        if (payment.getStatus() == PaymentStatus.CONFIRMED) {
            if (refundAmount == null || refundAmount.signum() <= 0) {
                return null;
            }
            com.courtly.domain.payment.Refund refund = new com.courtly.domain.payment.Refund();
            refund.setId(UUID.randomUUID());
            refund.setPayment(payment);
            refund.setBooking(booking);
            refund.setAmount(refundAmount);
            refund.setStatus(com.courtly.common.enums.RefundStatus.AWAITING_OWNER_REFUND);
            refund.setRequestedBy(player);
            refund.setReason("Người chơi hủy trước giờ chơi, hoàn " + refundPercent + "%");
            return refundRepository.saveAndFlush(refund);
        }
        if (payment.getStatus() == PaymentStatus.AWAITING_PAYMENT || payment.getStatus() == PaymentStatus.REJECTED) {
            PaymentStatus previous = payment.getStatus();
            payment.setStatus(PaymentStatus.CANCELLED);
            payment.setExpiredAt(null);
            addHistory(payment, previous, PaymentStatus.CANCELLED, "Booking bị người chơi hủy", player, now);
        }
        return null;
    }

    /** Owner confirms receipt; this is the only payment action that confirms the booking. */
    @Transactional
    public PaymentDetailResponse confirmReceived(UUID ownerId, UUID paymentId) {
        Payment payment = requireOwnerPayment(ownerId, paymentId);
        boolean heldForCash = isHeldForCash(payment);
        if (payment.getStatus() != PaymentStatus.PAYER_REPORTED && !heldForCash) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Chỉ xác nhận được khi người chơi đã báo thanh toán hoặc chọn trả tiền mặt tại sân.", Map.of());
        }
        PaymentStatus previousStatus = payment.getStatus();

        User owner = requireUser(ownerId);
        Instant now = Instant.now();
        if (payment.getExpiredAt() != null && !payment.getExpiredAt().isAfter(now)) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Giao dịch đã quá hạn; cần xử lý thủ công nếu tiền đến muộn.", Map.of());
        }
        payment.setStatus(PaymentStatus.CONFIRMED);
        payment.setConfirmedBy(owner);
        payment.setConfirmedAt(now);
        addHistory(payment, previousStatus, PaymentStatus.CONFIRMED,
                heldForCash ? "Chủ sân xác nhận đã thu tiền mặt tại sân" : "Chủ sân xác nhận đã thu tiền", owner, now);

        Booking booking = payment.getBooking();
        if (booking.getStatus() == BookingStatus.COMPLETED) {
            // Da tu hoan thanh sau gio choi: chi ghi nhan da thu tien, khong dua booking ve confirmed.
            bookingNotifier.paymentConfirmed(booking);
            return toResponse(payment, now);
        }
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(now);
        booking.setPaymentExpiresAt(null);
        booking.getItems().forEach(item -> item.setStatus(BookingItemStatus.CONFIRMED));
        addBookingHistory(booking, BookingStatus.AWAITING_PAYMENT, BookingStatus.CONFIRMED,
                "Chủ sân xác nhận đã thu tiền", owner, now);
        bookingNotifier.paymentConfirmed(booking);
        return toResponse(payment, now);
    }

    @Transactional
    public PaymentDetailResponse rejectReport(UUID ownerId, UUID paymentId, RejectPaymentRequest request) {
        Payment payment = requireOwnerPayment(ownerId, paymentId);
        if (payment.getStatus() != PaymentStatus.PAYER_REPORTED) {
            throw ApiException.conflict(ErrorCode.PAYMENT_STATUS_INVALID,
                    "Chỉ từ chối được báo cáo thanh toán đang chờ xác nhận.", Map.of());
        }

        User owner = requireUser(ownerId);
        Instant now = Instant.now();
        payment.setStatus(PaymentStatus.REJECTED);
        payment.setRejectedBy(owner);
        payment.setRejectedAt(now);
        payment.setRejectionReason(request.reason().trim());
        addHistory(payment, PaymentStatus.PAYER_REPORTED, PaymentStatus.REJECTED,
                request.reason().trim(), owner, now);
        paymentNotifier.ownerRejected(payment, request.reason().trim());
        return toResponse(payment, now);
    }

    @Transactional
    public int expireOverduePayments() {
        Instant now = Instant.now();
        List<Payment> overdue = paymentRepository.findExpiredAwaiting(now);
        for (Payment payment : overdue) {
            PaymentStatus previous = payment.getStatus();
            payment.setStatus(PaymentStatus.EXPIRED);
            addHistory(payment, previous, PaymentStatus.EXPIRED, "Quá hạn thanh toán", null, now);
        }
        if (!overdue.isEmpty()) {
            log.info("Dong {} giao dich qua han", overdue.size());
        }
        return overdue.size();
    }

    static String referenceContentOf(String bookingCode) {
        return bookingCode.replaceAll("[^A-Za-z0-9]", "");
    }

    private Payment requireVisiblePayment(UUID userId, UUID paymentId) {
        Payment payment = paymentRepository.findDetailById(paymentId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giao dịch thanh toán."));
        requireParticipant(userId, payment);
        return payment;
    }

    private Payment requireOwnerPayment(UUID ownerId, UUID paymentId) {
        Payment payment = paymentRepository.findDetailById(paymentId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy giao dịch thanh toán."));
        if (!payment.getRecipientOwner().getId().equals(ownerId)) {
            throw ApiException.notFound("Không tìm thấy giao dịch thanh toán.");
        }
        return payment;
    }

    private User requireUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
    }

    private static void requireParticipant(UUID userId, Payment payment) {
        if (!payment.getBooking().getUser().getId().equals(userId)
                && !payment.getRecipientOwner().getId().equals(userId)) {
            throw ApiException.notFound("Không tìm thấy giao dịch thanh toán.");
        }
    }

    private void addHistory(Payment payment, PaymentStatus from, PaymentStatus to,
                            String reason, User changedBy, Instant at) {
        PaymentStatusHistory history = new PaymentStatusHistory();
        history.setId(UUID.randomUUID());
        history.setPayment(payment);
        history.setOldStatus(from);
        history.setNewStatus(to);
        history.setReason(reason);
        history.setChangedBy(changedBy);
        history.setCreatedAt(at);
        historyRepository.save(history);
    }

    private static void addBookingHistory(Booking booking, BookingStatus from, BookingStatus to,
                                          String reason, User changedBy, Instant at) {
        BookingStatusHistory history = new BookingStatusHistory();
        history.setId(UUID.randomUUID());
        history.setBooking(booking);
        history.setOldStatus(from);
        history.setNewStatus(to);
        history.setReason(reason);
        history.setChangedBy(changedBy);
        history.setActorRole("owner");
        history.setCreatedAt(at);
        booking.getStatusHistory().add(history);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static PaymentDetailResponse toResponse(Payment payment, Instant now) {
        long secondsRemaining = 0;
        if ((payment.getStatus() == PaymentStatus.AWAITING_PAYMENT
                || payment.getStatus() == PaymentStatus.REJECTED)
                && payment.getExpiredAt() != null) {
            secondsRemaining = Math.max(0, ChronoUnit.SECONDS.between(now, payment.getExpiredAt()));
        }
        Booking booking = payment.getBooking();
        return new PaymentDetailResponse(
                payment.getId(), booking.getId(), booking.getBookingCode(), payment.getMethod(),
                payment.getAmount(), payment.getStatus(), payment.getBankName(),
                payment.getBankAccountNo(), payment.getBankAccountName(), payment.getReferenceContent(),
                payment.getProofUrl(), payment.getPayerReportedAt(), payment.getConfirmedAt(),
                payment.getRejectionReason(), payment.getExpiredAt(), secondsRemaining,
                payment.getCreatedAt(), payment.getUpdatedAt());
    }
}
