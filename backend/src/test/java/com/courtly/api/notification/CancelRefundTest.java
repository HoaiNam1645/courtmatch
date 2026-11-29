package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.common.enums.RefundStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.payment.Payment;
import com.courtly.domain.payment.Refund;
import com.courtly.domain.payment.RefundRepository;
import com.courtly.service.dispute.DisputeRefundService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

/** S4 - nguoi choi huy booking: moc 2 gio, hoan 100%/50% qua luong chu san hoan truc tiep (2.3.108), thong bao dung nguoi. */
class CancelRefundTest extends NotificationFlowTestBase {

    private static final byte[] PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    @Autowired private BookingRepository bookingRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private DisputeRefundService refundService;
    @Autowired private EntityManager entityManager;

    private Booking booking(String id) {
        entityManager.flush();
        entityManager.clear();
        return bookingRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    /** Booking da tra tien (chu san xac nhan thu), roi doi gio choi ve sau {@code minutes} phut nua. */
    private String paidStartingIn(long minutes) throws Exception {
        String id = newBooking();
        accept(id);
        reportPaid(id);
        mockMvcPost("/api/v1/owner/payments/" + paymentOf(id).getId() + "/confirm", ownerToken, null, 200);
        moveTo(id, minutes);
        return id;
    }

    private void moveTo(String id, long minutes) {
        Booking booking = booking(id);
        Instant start = Instant.now().plus(minutes, ChronoUnit.MINUTES);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(start);
            item.setEndTime(start.plus(90, ChronoUnit.MINUTES));
        }
        bookingRepository.saveAndFlush(booking);
    }

    private void cancel(String id, int expected) throws Exception {
        mockMvcPost("/api/v1/bookings/" + id + "/cancel", playerToken, "{\"reason\":\"Ban viec dot xuat\"}", expected);
    }

    private List<Refund> refundsOf(String bookingId) {
        // Luong hoan tien cap nhat bang JDBC: bo bo dem JPA de doc dung trang thai trong DB.
        entityManager.flush();
        entityManager.clear();
        return refundRepository.findAll().stream().filter(r -> r.getBooking().getId().toString().equals(bookingId)).toList();
    }

    @Test
    @DisplayName("Da tra, con 3 ngay: chi tiet bao hoan 100%; huy tao khoan hoan cho chu san bang so da tra va bao chu san so tien phai hoan")
    void earlyPaidCancelFullRefund() throws Exception {
        String id = paidStartingIn(3 * 24 * 60);
        BigDecimal paid = paymentOf(id).getAmount();
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellable").value(true))
                .andExpect(jsonPath("$.cancellation.refundPercent").value(100))
                .andExpect(jsonPath("$.cancellation.refundAmount").value(paid.doubleValue()));

        cancel(id, 200);

        assertThat(booking(id).getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(refundsOf(id)).singleElement().satisfies(r -> {
            assertThat(r.getStatus()).isEqualTo(RefundStatus.AWAITING_OWNER_REFUND);
            assertThat(r.getAmount()).isEqualByComparingTo(paid);
            assertThat(r.getDispute()).isNull();
        });
        assertThat(paymentOf(id).getStatus()).isEqualTo(PaymentStatus.CONFIRMED);
        assertThat(actionNotices(owner)).filteredOn(n -> n.getType().equals("booking_cancelled")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Người chơi hủy đặt sân, cần hoàn tiền");
            assertThat(n.getContent()).contains("Bạn cần hoàn").contains("100%");
            assertThat(n.getDataJson()).containsEntry("route", "/owner/bookings?booking=" + id);
        });
    }

    @Test
    @DisplayName("Da tra, con 5 gio: hoan 50% lam tron xuong 1.000d")
    void latePaidCancelHalfRefund() throws Exception {
        String id = paidStartingIn(5 * 60);
        Payment payment = paymentOf(id);
        payment.setAmount(BigDecimal.valueOf(125_500));
        paymentRepository.saveAndFlush(payment);

        cancel(id, 200);

        assertThat(refundsOf(id)).singleElement().satisfies(r -> assertThat(r.getAmount()).isEqualByComparingTo("62000"));
    }

    @Test
    @DisplayName("Con duoi 2 gio: 409 co ly do, booking va thanh toan giu nguyen, khong co khoan hoan va khong co thong bao")
    void tooLateToCancel() throws Exception {
        String id = paidStartingIn(90);
        cancel(id, 409);
        assertThat(booking(id).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(refundsOf(id)).isEmpty();
        assertThat(notificationsOf(owner, "booking_cancelled")).isEmpty();
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.cancellable").value(false))
                .andExpect(jsonPath("$.cancellation.reason").value(org.hamcrest.Matchers.containsString("2 giờ")));
    }

    @Test
    @DisplayName("Chua tra: huy cho thanh toan va giu cho tien mat thi khoan thanh toan thanh cancelled, khong co khoan hoan")
    void unpaidPaymentClosed() throws Exception {
        String awaiting = newBooking();
        accept(awaiting);
        cancel(awaiting, 200);
        assertThat(paymentOf(awaiting).getStatus()).isEqualTo(PaymentStatus.CANCELLED);

        String cash = newBooking();
        accept(cash);
        mockMvcPost("/api/v1/payments/" + paymentOf(cash).getId() + "/pay-at-venue", playerToken, null, 200);
        cancel(cash, 200);
        assertThat(paymentOf(cash).getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(refundsOf(awaiting)).isEmpty();
        assertThat(refundsOf(cash)).isEmpty();
    }

    @Test
    @DisplayName("Da bao chuyen khoan, chu san chua xac nhan: 409, cho chu san xac nhan truoc")
    void reportedButUnconfirmedBlocked() throws Exception {
        String id = newBooking();
        accept(id);
        reportPaid(id);
        cancel(id, 409);
        assertThat(booking(id).getStatus()).isEqualTo(BookingStatus.AWAITING_PAYMENT);
    }

    @Test
    @DisplayName("Vong hoan tien: chu san bao da hoan kem anh -> nguoi choi duoc bao, mo chi tiet booking -> xac nhan -> thanh toan refunded")
    void refundLoopWithoutDispute() throws Exception {
        String id = paidStartingIn(3 * 24 * 60);
        cancel(id, 200);
        UUID refundId = refundsOf(id).getFirst().getId();

        mockMvc.perform(get("/api/v1/bookings/" + id + "/refund").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canReport").value(true));
        mockMvc.perform(get("/api/v1/bookings/" + id + "/refund").header("Authorization", bearer(loginAs(persistUser("flow-stranger", Role.PLAYER)))))
                .andExpect(status().isNotFound());

        mockMvc.perform(multipart("/api/v1/owner/refunds/" + refundId + "/report-paid")
                        .file(new MockMultipartFile("file", "ck.png", "image/png", PNG)).param("note", "Da chuyen lai")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk());
        assertThat(notificationsOf(player, "booking_refund_updated")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Chủ sân báo đã hoàn tiền cho bạn");
            assertThat(n.getDataJson()).containsEntry("route", "/bookings/" + id);
        });
        mockMvc.perform(get("/api/v1/bookings/" + id + "/refund").header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canConfirm").value(true));

        mockMvcPost("/api/v1/refunds/" + refundId + "/confirm", playerToken, null, 200);
        entityManager.flush();
        entityManager.clear();
        assertThat(paymentOf(id).getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(notificationsOf(owner, "booking_refund_updated")).anySatisfy(n ->
                assertThat(n.getDataJson()).containsEntry("route", "/owner/bookings?booking=" + id));
    }

    @Test
    @DisplayName("Nguoi choi khieu nai chua nhan: khoan hoan quay ve cho chu san, chu san duoc bao; khong quay quan tri vien vao")
    void complaintGoesBackToOwner() throws Exception {
        String id = paidStartingIn(3 * 24 * 60);
        cancel(id, 200);
        UUID refundId = refundsOf(id).getFirst().getId();
        mockMvc.perform(multipart("/api/v1/owner/refunds/" + refundId + "/report-paid")
                .file(new MockMultipartFile("file", "ck.png", "image/png", PNG)).header("Authorization", bearer(ownerToken))).andExpect(status().isOk());

        mockMvcPost("/api/v1/refunds/" + refundId + "/dispute", playerToken, "{\"reason\":\"Chua thay tien ve tai khoan\"}", 200);

        assertThat(refundsOf(id).getFirst().getStatus()).isEqualTo(RefundStatus.AWAITING_OWNER_REFUND);
        assertThat(notificationsOf(owner, "booking_refund_updated")).anySatisfy(n ->
                assertThat(n.getTitle()).isEqualTo("Người chơi chưa nhận được tiền hoàn"));
    }

    @Test
    @DisplayName("Chu san bao da hoan ma nguoi choi khong phan hoi 7 ngay: he thong tu xac nhan khoan hoan do huy")
    void autoConfirmCancellationRefund() throws Exception {
        String id = paidStartingIn(3 * 24 * 60);
        cancel(id, 200);
        UUID refundId = refundsOf(id).getFirst().getId();
        mockMvc.perform(multipart("/api/v1/owner/refunds/" + refundId + "/report-paid")
                .file(new MockMultipartFile("file", "ck.png", "image/png", PNG)).header("Authorization", bearer(ownerToken))).andExpect(status().isOk());

        assertThat(refundService.autoConfirmDue(Instant.now().plus(8, ChronoUnit.DAYS))).isEqualTo(1);
        assertThat(refundsOf(id).getFirst().getStatus()).isEqualTo(RefundStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Tong quan chu san: khoan hoan do huy dem vao va dan toi dung booking")
    void overviewPointsToCancellationRefund() throws Exception {
        String id = paidStartingIn(3 * 24 * 60);
        cancel(id, 200);
        mockMvc.perform(get("/api/v1/owner/overview").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.refundsToPay").value(1))
                .andExpect(jsonPath("$.nextRefundRoute").value("/owner/bookings?booking=" + id));
    }
}
