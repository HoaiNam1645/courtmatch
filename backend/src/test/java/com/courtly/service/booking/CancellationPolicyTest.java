package com.courtly.service.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.payment.Payment;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** S4 - moc huy va muc hoan: >=24 gio hoan 100%, 2-24 gio hoan 50% (lam tron xuong 1.000d), duoi 2 gio khong huy duoc. */
class CancellationPolicyTest {

    private final CancellationPolicy policy = new CancellationPolicy(24, 2);
    private final Instant now = Instant.parse("2026-12-01T03:00:00Z");

    private Booking booking(BookingStatus status, Duration untilStart) {
        Booking booking = new Booking();
        booking.setStatus(status);
        BookingItem item = new BookingItem();
        item.setStartTime(now.plus(untilStart));
        item.setEndTime(now.plus(untilStart).plus(Duration.ofHours(1)));
        booking.getItems().add(item);
        return booking;
    }

    private Payment payment(PaymentStatus status, long amount) {
        Payment payment = new Payment();
        payment.setStatus(status);
        payment.setAmount(BigDecimal.valueOf(amount));
        return payment;
    }

    @Test
    @DisplayName("Da tra, con 3 ngay: hoan 100% so da tra")
    void paidEarlyFullRefund() {
        var quote = policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofDays(3)), payment(PaymentStatus.CONFIRMED, 180_000), now);
        assertThat(quote.cancellable()).isTrue();
        assertThat(quote.refundPercent()).isEqualTo(100);
        assertThat(quote.refundAmount()).isEqualByComparingTo("180000");
        assertThat(quote.fullRefundUntil()).isEqualTo(now.plus(Duration.ofDays(3)).minus(Duration.ofHours(24)));
    }

    @Test
    @DisplayName("Da tra, con dung 24 gio: van hoan 100%; con 23 gio 59 phut: hoan 50%")
    void boundaryAt24Hours() {
        assertThat(policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofHours(24)), payment(PaymentStatus.CONFIRMED, 120_000), now)
                .refundPercent()).isEqualTo(100);
        assertThat(policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofMinutes(24 * 60 - 1)), payment(PaymentStatus.CONFIRMED, 120_000), now)
                .refundPercent()).isEqualTo(50);
    }

    @Test
    @DisplayName("Da tra, con 5 gio: hoan 50% lam tron xuong boi so 1.000d (125.500d -> 62.000d)")
    void paidLateHalfRefundRounded() {
        var quote = policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofHours(5)), payment(PaymentStatus.CONFIRMED, 125_500), now);
        assertThat(quote.cancellable()).isTrue();
        assertThat(quote.refundPercent()).isEqualTo(50);
        assertThat(quote.refundAmount()).isEqualByComparingTo("62000");
    }

    @Test
    @DisplayName("Con dung 2 gio: van huy duoc; con 1 gio 59 phut: khong huy duoc, ly do neu ro moc 2 gio")
    void boundaryAt2Hours() {
        assertThat(policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofHours(2)), payment(PaymentStatus.CONFIRMED, 120_000), now)
                .cancellable()).isTrue();
        var late = policy.quote(booking(BookingStatus.CONFIRMED, Duration.ofMinutes(119)), payment(PaymentStatus.CONFIRMED, 120_000), now);
        assertThat(late.cancellable()).isFalse();
        assertThat(late.reason()).contains("ít nhất 2 giờ");
        assertThat(late.refundAmount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Chua tra (cho duyet, cho thanh toan, giu cho tien mat): huy duoc, khong co khoan hoan")
    void unpaidCancelsWithoutRefund() {
        var pending = policy.quote(booking(BookingStatus.PENDING_OWNER_CONFIRMATION, Duration.ofHours(5)), null, now);
        assertThat(pending.cancellable()).isTrue();
        assertThat(pending.paid()).isFalse();
        assertThat(pending.refundAmount()).isEqualByComparingTo("0");
        var awaiting = policy.quote(booking(BookingStatus.AWAITING_PAYMENT, Duration.ofHours(5)), payment(PaymentStatus.AWAITING_PAYMENT, 120_000), now);
        assertThat(awaiting.cancellable()).isTrue();
        assertThat(awaiting.refundPercent()).isZero();
    }

    @Test
    @DisplayName("Da bao chuyen khoan nhung chu san chua xac nhan: chua huy duoc, ly do huong dan cho xac nhan")
    void payerReportedBlocksCancel() {
        var quote = policy.quote(booking(BookingStatus.AWAITING_PAYMENT, Duration.ofDays(2)), payment(PaymentStatus.PAYER_REPORTED, 120_000), now);
        assertThat(quote.cancellable()).isFalse();
        assertThat(quote.reason()).contains("Chủ sân đang kiểm tra");
    }

    @Test
    @DisplayName("Da huy, da hoan thanh hoac het han: khong huy duoc")
    void finishedStatuses() {
        assertThat(policy.quote(booking(BookingStatus.CANCELLED, Duration.ofDays(2)), null, now).reason()).contains("đã được hủy");
        assertThat(policy.quote(booking(BookingStatus.COMPLETED, Duration.ofDays(2)), null, now).cancellable()).isFalse();
        assertThat(policy.quote(booking(BookingStatus.EXPIRED, Duration.ofDays(2)), null, now).cancellable()).isFalse();
    }
}
