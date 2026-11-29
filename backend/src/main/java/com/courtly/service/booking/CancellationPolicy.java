package com.courtly.service.booking;

import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.payment.Payment;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * S4 - chinh sach nguoi choi huy booking.
 *
 * <ul>
 *   <li>Con it hon {@code minHoursBeforeStart} gio truoc gio choi: khong huy duoc.</li>
 *   <li>Chu san da xac nhan thu tien: huy truoc tu {@code fullRefundHours} gio hoan 100%, con lai hoan 50% (lam tron xuong 1.000d).
 *       Courtly khong giu tien nen tao khoan hoan cho chu san hoan truc tiep.</li>
 *   <li>Nguoi choi da bao chuyen khoan nhung chu san chua xac nhan: chua huy duoc, tranh tien da chuyen ma khong ai hoan.</li>
 *   <li>Chua tra (cho duyet, cho thanh toan, giu cho tien mat): huy duoc, khong co khoan hoan.</li>
 * </ul>
 */
@Component
public class CancellationPolicy {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1_000);

    private final Duration fullRefundBefore;
    private final Duration minBeforeStart;

    public CancellationPolicy(@Value("${courtly.cancellation.full-refund-hours:24}") long fullRefundHours,
                              @Value("${courtly.cancellation.min-hours-before-start:2}") long minHoursBeforeStart) {
        this.fullRefundBefore = Duration.ofHours(fullRefundHours);
        this.minBeforeStart = Duration.ofHours(minHoursBeforeStart);
    }

    /**
     * @param cancellable    nguoi choi huy duoc ngay luc nay
     * @param reason         ly do khong huy duoc (tieng Viet co dau), null neu huy duoc
     * @param paid           chu san da xac nhan thu tien
     * @param paidAmount     so nguoi choi da tra (0 neu chua tra)
     * @param refundPercent  100, 50 hoac 0
     * @param refundAmount   so se duoc hoan neu huy luc nay
     * @param fullRefundUntil han cuoi con duoc hoan 100%
     * @param cancelUntil    han cuoi con huy duoc
     */
    public record Quote(boolean cancellable, String reason, boolean paid, BigDecimal paidAmount, int refundPercent,
                        BigDecimal refundAmount, Instant fullRefundUntil, Instant cancelUntil) {
    }

    public Quote quote(Booking booking, Payment payment, Instant now) {
        Instant start = booking.getItems().stream().map(BookingItem::getStartTime).min(Comparator.naturalOrder()).orElse(null);
        BookingStatus status = booking.getStatus();
        boolean statusAllows = status == BookingStatus.PENDING_OWNER_CONFIRMATION || status == BookingStatus.AWAITING_PAYMENT
                || status == BookingStatus.CONFIRMED;
        boolean paid = payment != null && payment.getStatus() == PaymentStatus.CONFIRMED;
        BigDecimal paidAmount = paid ? payment.getAmount() : BigDecimal.ZERO;
        if (start == null || !statusAllows) {
            return new Quote(false, status == BookingStatus.CANCELLED ? "Đơn này đã được hủy trước đó." : "Đơn này không còn hủy được.",
                    paid, paidAmount, 0, BigDecimal.ZERO, null, null);
        }
        Instant cancelUntil = start.minus(minBeforeStart);
        Instant fullUntil = start.minus(fullRefundBefore);
        if (now.isAfter(cancelUntil)) {
            return new Quote(false, "Chỉ hủy được trước giờ chơi ít nhất %d giờ. Vui lòng liên hệ chủ sân.".formatted(minBeforeStart.toHours()),
                    paid, paidAmount, 0, BigDecimal.ZERO, fullUntil, cancelUntil);
        }
        if (payment != null && payment.getStatus() == PaymentStatus.PAYER_REPORTED) {
            return new Quote(false, "Chủ sân đang kiểm tra khoản bạn đã chuyển. Hãy chờ chủ sân xác nhận rồi hủy để được hoàn tiền đúng.",
                    false, BigDecimal.ZERO, 0, BigDecimal.ZERO, fullUntil, cancelUntil);
        }
        if (!paid) {
            return new Quote(true, null, false, BigDecimal.ZERO, 0, BigDecimal.ZERO, fullUntil, cancelUntil);
        }
        boolean full = !now.isAfter(fullUntil);
        BigDecimal refund = full ? paidAmount
                : paidAmount.divide(BigDecimal.valueOf(2), 0, RoundingMode.DOWN)
                        .divide(THOUSAND, 0, RoundingMode.DOWN).multiply(THOUSAND);
        return new Quote(true, null, true, paidAmount, full ? 100 : 50, refund, fullUntil, cancelUntil);
    }
}
