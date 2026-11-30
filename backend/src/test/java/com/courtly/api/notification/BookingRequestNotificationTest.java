package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.notification.Notification;
import com.courtly.domain.notification.NotificationPreference;
import com.courtly.domain.notification.NotificationPreferenceRepository;
import com.courtly.service.booking.BookingService;
import com.courtly.service.notification.ReminderService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** S1 - chu san biet ngay khi co yeu cau dat san moi, khi sap het han duyet va khi yeu cau/booking tu het han. */
class BookingRequestNotificationTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private ReminderService reminderService;
    @Autowired private NotificationPreferenceRepository preferenceRepository;

    private Booking booking(String id) {
        return bookingRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    private List<Notification> requestNotices(User user) {
        return notificationsOf(user, "booking_request");
    }

    @Test
    @DisplayName("Tao booking: chu san nhan booking_request co nguoi dat, san con, gio, ma, han duyet va mo trang yeu cau; nguoi choi khong nhan")
    void ownerNotifiedOnNewRequest() throws Exception {
        String bookingId = newBooking();
        Booking booking = booking(bookingId);

        List<Notification> sent = requestNotices(owner);
        assertThat(sent).hasSize(1);
        Notification notice = sent.getFirst();
        assertThat(notice.getTitle()).isEqualTo("Yêu cầu đặt sân mới");
        assertThat(notice.getContent()).contains(player.getFullName()).contains("San Thong Bao").contains(court.getName())
                .contains(booking.getBookingCode()).contains("Hạn duyệt:").doesNotContain("Chơi cùng").doesNotContain("voucher");
        assertThat(notice.getDataJson()).containsEntry("route", "/owner/booking-requests").containsEntry("bookingId", bookingId);
        assertThat(notificationsOf(player)).isEmpty();
    }

    @Test
    @DisplayName("Booking co doi tac: thong bao cho chu san neu ten doi tac")
    void requestWithPartnerNamesPartner() throws Exception {
        User partner = persistUser("flow-partner", Role.PLAYER);
        String bookingId = createBookingWithPartner(partner);

        assertThat(requestNotices(owner)).singleElement().satisfies(notice ->
                assertThat(notice.getContent()).contains("Chơi cùng " + partner.getFullName()));
        assertThat(booking(bookingId).getPartners().getFirst().getUser().getId()).isEqualTo(partner.getId());
    }

    @Test
    @DisplayName("Chu san tat kenh trong ung dung cho booking_request: van nhan vi day la loai bat buoc")
    void requestNoticeIsMandatory() throws Exception {
        NotificationPreference preference = new NotificationPreference(owner, "booking_request");
        preference.setInAppEnabled(false);
        preferenceRepository.saveAndFlush(preference);

        newBooking();
        assertThat(requestNotices(owner)).hasSize(1);
    }

    @Test
    @DisplayName("Yeu cau con duoi 10 phut nua het han duyet: nhac chu san dung mot lan du job chay nhieu lan; con xa hon 10 phut thi chua nhac")
    void ownerRemindedOnceBeforeExpiry() throws Exception {
        String soon = newBooking();
        String later = newBooking();
        Instant now = Instant.now();
        setOwnerDeadline(soon, now.plus(8, ChronoUnit.MINUTES));
        setOwnerDeadline(later, now.plus(25, ChronoUnit.MINUTES));

        assertThat(reminderService.remindPendingRequests(now)).isEqualTo(1);
        assertThat(reminderService.remindPendingRequests(now.plus(4, ChronoUnit.MINUTES))).isZero();

        List<Notification> reminders = requestNotices(owner).stream()
                .filter(n -> n.getTitle().equals("Yêu cầu đặt sân sắp hết hạn duyệt")).toList();
        assertThat(reminders).singleElement().satisfies(n -> {
            assertThat(n.getContent()).contains(booking(soon).getBookingCode()).contains("sẽ tự hết hạn sau");
            assertThat(n.getDataJson()).containsEntry("bookingId", soon);
        });
    }

    @Test
    @DisplayName("Yeu cau da duoc duyet thi khong con bi nhac sap het han")
    void acceptedRequestIsNotReminded() throws Exception {
        String bookingId = newBooking();
        accept(bookingId);
        setOwnerDeadline(bookingId, Instant.now().plus(5, ChronoUnit.MINUTES));

        assertThat(reminderService.remindPendingRequests(Instant.now())).isZero();
    }

    @Test
    @DisplayName("Chu san khong duyet kip: yeu cau het han, chu san nhan thong bao kem ten khach va mo dung booking; nguoi choi van nhan nhu cu")
    void ownerNotifiedWhenRequestExpires() throws Exception {
        String bookingId = newBooking();
        setOwnerDeadline(bookingId, Instant.now().minus(1, ChronoUnit.MINUTES));

        bookingService.expireOverdueBookings();

        assertThat(booking(bookingId).getStatus().getValue()).isEqualTo("expired");
        assertThat(requestNotices(owner)).filteredOn(n -> n.getTitle().equals("Yêu cầu đặt sân đã tự hết hạn")).singleElement()
                .satisfies(n -> {
                    assertThat(n.getContent()).contains(player.getFullName()).contains("bạn chưa duyệt trong thời hạn");
                    assertThat(n.getDataJson()).containsEntry("route", "/owner/bookings?booking=" + bookingId);
                });
        assertThat(notificationsOf(player, "booking_cancelled")).singleElement()
                .satisfies(n -> assertThat(n.getTitle()).isEqualTo("Yêu cầu đặt sân đã hết hạn"));
    }

    @Test
    @DisplayName("Nguoi choi khong bao da tra kip sau khi duoc duyet: chu san nhan thong bao khung gio da mo lai")
    void ownerNotifiedWhenPaymentWindowExpires() throws Exception {
        String bookingId = newBooking();
        accept(bookingId);
        Booking booking = booking(bookingId);
        booking.setPaymentExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        bookingRepository.saveAndFlush(booking);

        bookingService.expireOverdueBookings();

        assertThat(requestNotices(owner)).filteredOn(n -> n.getTitle().equals("Booking đã hết hạn thanh toán")).singleElement()
                .satisfies(n -> assertThat(n.getContent()).contains("người chơi chưa báo đã thanh toán trong thời hạn")
                        .contains("Khung giờ đã mở lại"));
    }

    @Test
    @DisplayName("Tong quan chu san: dem dung yeu cau cho duyet, sap het han, thanh toan cho xac nhan; chi tinh san cua minh")
    void overviewCountsOwnWork() throws Exception {
        String pending = newBooking();
        String expiring = newBooking();
        setOwnerDeadline(expiring, Instant.now().plus(5, ChronoUnit.MINUTES));
        String reported = newBooking();
        accept(reported);
        reportPaid(reported);

        // Chu san khac co yeu cau rieng: khong duoc tinh vao tong quan cua chu san nay.
        User otherOwner = persistOwner("flow-other-owner");
        createBooking(playerToken, persistVenue(otherOwner, "San Khac").getCourts().getFirst(), nextMonday(), java.time.LocalTime.of(7, 0));

        mockMvc.perform(get("/api/v1/owner/overview").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRequests").value(2))
                .andExpect(jsonPath("$.expiringRequests").value(1))
                .andExpect(jsonPath("$.paymentsToConfirm").value(1))
                .andExpect(jsonPath("$.disputesAwaiting").value(0))
                .andExpect(jsonPath("$.refundsToPay").value(0));
        assertThat(pending).isNotBlank();
    }

    @Test
    @DisplayName("Tong quan chu san: nguoi choi khong goi duoc (403)")
    void overviewIsOwnerOnly() throws Exception {
        mockMvc.perform(get("/api/v1/owner/overview").header("Authorization", bearer(playerToken)))
                .andExpect(status().isForbidden());
    }

    private void setOwnerDeadline(String bookingId, Instant deadline) {
        Booking booking = booking(bookingId);
        booking.setOwnerResponseExpiresAt(deadline);
        bookingRepository.saveAndFlush(booking);
    }

    private String createBookingWithPartner(User partner) throws Exception {
        var date = nextMonday();
        Instant start = date.atTime(java.time.LocalTime.of(6, 0).plusMinutes(100L * slot++)).atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        String body = """
                {"courtId":"%s","startTime":"%s","durationMinutes":60,"partnerUserId":"%s"}
                """.formatted(court.getId(), start, partner.getId());
        String response = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/bookings")
                        .header("Authorization", bearer(playerToken)).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(response, "$.id");
    }
}
