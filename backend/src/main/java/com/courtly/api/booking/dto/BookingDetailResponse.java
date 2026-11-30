package com.courtly.api.booking.dto;

import com.courtly.common.enums.BookingItemStatus;
import com.courtly.common.enums.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiet mot don dat san (2.1.29) kem timeline trang thai (2.1.30).
 *
 * @param cancellable co duoc huy khong - server quyet dinh, giao dien khong tu suy (2.1.31)
 */
public record BookingDetailResponse(UUID id,
                                    String bookingCode,
                                    BookingStatus status,
                                    BigDecimal totalAmount,
                                    BigDecimal discountAmount,
                                    BigDecimal payableAmount,
                                    String voucherCode,
                                    String note,
                                    Instant expiresAt,
                                    Instant confirmedAt,
                                    Instant cancelledAt,
                                    String cancellationReason,
                                    Instant createdAt,
                                    boolean cancellable,
                                    VenueInfo venue,
                                    List<Item> items,
                                    List<StatusChange> statusHistory,
                                    List<Partner> partners,
                                    boolean canReportIssue,
                                    Instant reportDeadline,
                                    boolean canRequestRefund,
                                    Dispute dispute,
                                    Cancellation cancellation,
                                    String viewerRole,
                                    String bookerName) {

    /**
     * S4 - huy duoc khong va duoc hoan bao nhieu neu huy ngay luc nay (chi tra cho nguoi dat).
     *
     * @param refundPercent   100, 50 hoac 0 (chua tra tien)
     * @param fullRefundUntil han cuoi con duoc hoan 100%
     * @param cancelUntil     han cuoi con huy duoc
     */
    public record Cancellation(boolean cancellable, String reason, boolean paid, java.math.BigDecimal paidAmount, int refundPercent,
                               java.math.BigDecimal refundAmount, Instant fullRefundUntil, Instant cancelUntil) {
    }

    /** Bao cao dang xu ly cua don nay (2.3.85); null khi khong co. */
    public record Dispute(UUID id, String status, String category, Instant createdAt, Instant ownerResponseDeadline) {
    }

    /** Nguoi choi cung do nguoi dat chon khi dat san tu ket qua ghep cap (B5). */
    /**
     * Doi tac choi cung (B5) va trang thai tra loi cua B (S5): invited, accepted, declined.
     */
    public record Partner(UUID id, String fullName, String status, Instant respondedAt, String declineReason) {
    }

    public record VenueInfo(UUID id,
                            String slug,
                            String name,
                            String address,
                            String phone,
                            String coverImageUrl,
                            BigDecimal latitude,
                            BigDecimal longitude) {
    }

    public record Item(UUID id,
                       UUID courtId,
                       String courtName,
                       Instant startTime,
                       Instant endTime,
                       BigDecimal price,
                       BookingItemStatus status) {
    }

    /** @param bySystem true khi thay doi do he thong tu thuc hien, vi du het han thanh toan */
    public record StatusChange(BookingStatus oldStatus,
                               BookingStatus newStatus,
                               String reason,
                               boolean bySystem,
                               Instant createdAt) {
    }
}
