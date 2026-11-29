package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.BookingStatus;
import com.courtly.common.enums.PaymentStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.finance.BookingCommissionRepository;
import com.courtly.domain.payment.Payment;
import com.courtly.service.booking.BookingService;
import com.courtly.service.notification.ReminderService;
import com.courtly.service.payment.PaymentService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** S3 - tra tien mat tai san: giu cho toi gio choi, chu san thu khi khach toi, het gio chua thu thi tu hoan thanh. */
class PayAtVenueTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private ReminderService reminderService;
    @Autowired private BookingCommissionRepository commissionRepository;
    @Autowired private EntityManager entityManager;

    private Booking booking(String id) {
        entityManager.flush();
        entityManager.clear();
        return bookingRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    private void payAtVenue(String bookingId, String token, int expected) throws Exception {
        mockMvcPost("/api/v1/payments/" + paymentOf(bookingId).getId() + "/pay-at-venue", token, null, expected);
    }

    private String heldForCash() throws Exception {
        String bookingId = newBooking();
        accept(bookingId);
        payAtVenue(bookingId, playerToken, 200);
        return bookingId;
    }

    @Test
    @DisplayName("Chon tra tien mat: bo han 30 phut, booking giu cho, chu san duoc bao; chon lai lan hai khong gui them thong bao")
    void choosingCashHoldsTheSlot() throws Exception {
        String bookingId = heldForCash();
        Payment payment = paymentOf(bookingId);
        assertThat(payment.getMethod()).isEqualTo("cash");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AWAITING_PAYMENT);
        assertThat(payment.getExpiredAt()).isNull();
        assertThat(booking(bookingId).getPaymentExpiresAt()).isNull();

        assertThat(notificationsOf(owner, "payment_status")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Khách sẽ trả tiền mặt tại sân");
            assertThat(n.getContent()).contains(player.getFullName()).contains(booking(bookingId).getBookingCode()).contains("Đã thu tiền");
            assertThat(n.getDataJson()).containsEntry("route", "/owner/payments?status=awaiting_payment");
        });
        payAtVenue(bookingId, playerToken, 200);
        assertThat(notificationsOf(owner, "payment_status")).hasSize(1);
    }

    @Test
    @DisplayName("Booking giu cho tien mat khong bi job het han thanh toan huy, ke ca rat lau sau khi duoc duyet")
    void heldBookingNeverExpires() throws Exception {
        String bookingId = heldForCash();
        bookingService.expireOverdueBookings();
        paymentService.expireOverduePayments();

        assertThat(booking(bookingId).getStatus()).isEqualTo(BookingStatus.AWAITING_PAYMENT);
        assertThat(paymentOf(bookingId).getStatus()).isEqualTo(PaymentStatus.AWAITING_PAYMENT);
        assertThat(notificationsOf(player, "booking_cancelled")).isEmpty();
    }

    @Test
    @DisplayName("Chu san bam Da thu tien khi khach toi (khach khong can bao da tra): booking xac nhan, nguoi choi duoc bao")
    void ownerConfirmsCashAtVenue() throws Exception {
        String bookingId = heldForCash();
        String paymentId = paymentOf(bookingId).getId().toString();
        mockMvc.perform(get("/api/v1/owner/payments/" + paymentId).header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canConfirm").value(true)).andExpect(jsonPath("$.method").value("cash"));

        mockMvcPost("/api/v1/owner/payments/" + paymentId + "/confirm", ownerToken, null, 200);

        assertThat(paymentOf(bookingId).getStatus()).isEqualTo(PaymentStatus.CONFIRMED);
        assertThat(booking(bookingId).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(notificationsOf(player, "booking_confirmed")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Chủ sân đã xác nhận thu tiền"));
    }

    @Test
    @DisplayName("Het gio choi ma chu san chua bam Da thu tien: booking tu hoan thanh va van ghi nhan hoa hong (B1)")
    void finishedWithoutConfirmationCompletesWithCommission() throws Exception {
        String bookingId = heldForCash();
        Booking booking = booking(bookingId);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(Instant.now().minus(3, ChronoUnit.HOURS));
            item.setEndTime(Instant.now().minus(2, ChronoUnit.HOURS));
        }
        bookingRepository.saveAndFlush(booking);

        bookingService.completeFinishedBookings();

        assertThat(booking(bookingId).getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(commissionRepository.findByBookingId(UUID.fromString(bookingId))).isPresent();
        assertThat(paymentOf(bookingId).getStatus()).isEqualTo(PaymentStatus.AWAITING_PAYMENT);
    }

    @Test
    @DisplayName("Booking giu cho tien mat van duoc nhac gio choi cho ca nguoi choi va chu san")
    void heldBookingGetsReminders() throws Exception {
        String bookingId = heldForCash();
        Booking booking = booking(bookingId);
        Instant start = Instant.now().plus(5, ChronoUnit.HOURS);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(start);
            item.setEndTime(start.plus(90, ChronoUnit.MINUTES));
        }
        bookingRepository.saveAndFlush(booking);

        assertThat(reminderService.remindBookings(Instant.now())).isEqualTo(2);
        assertThat(notificationsOf(player, "booking_reminder")).hasSize(1);
        assertThat(notificationsOf(owner, "booking_reminder")).hasSize(1);
    }

    @Test
    @DisplayName("Doi y chuyen khoan sau khi da chon tien mat: van bao da thanh toan duoc")
    void canStillReportTransferAfterChoosingCash() throws Exception {
        String bookingId = heldForCash();
        mockMvcPost("/api/v1/payments/" + paymentOf(bookingId).getId() + "/report-paid", playerToken,
                "{\"method\":\"owner_bank_transfer\"}", 200);
        Payment payment = paymentOf(bookingId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAYER_REPORTED);
        assertThat(payment.getMethod()).isEqualTo("owner_bank_transfer");
    }

    @Test
    @DisplayName("Khong hop le: nguoi khac (404), booking chua duoc duyet (khong co thanh toan), da qua han (409), da xac nhan (409)")
    void invalidCases() throws Exception {
        User stranger = persistUser("flow-stranger", Role.PLAYER);
        String bookingId = newBooking();
        accept(bookingId);
        payAtVenue(bookingId, loginAs(stranger), 404);
        payAtVenue(bookingId, ownerToken, 404);

        Payment payment = paymentOf(bookingId);
        payment.setExpiredAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        paymentRepository.saveAndFlush(payment);
        payAtVenue(bookingId, playerToken, 409);

        String confirmed = newBooking();
        accept(confirmed);
        reportPaid(confirmed);
        mockMvcPost("/api/v1/owner/payments/" + paymentOf(confirmed).getId() + "/confirm", ownerToken, null, 200);
        payAtVenue(confirmed, playerToken, 409);
        assertThat(notificationsOf(owner, "payment_status")).noneSatisfy(n -> assertThat(n.getTitle()).isEqualTo("Khách sẽ trả tiền mặt tại sân"));
    }
}
