package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.BookingPartnerStatus;
import com.courtly.common.enums.BookingStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.service.booking.BookingService;
import com.courtly.service.notification.ReminderService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** S5 - A dat san va gan B: B duoc bao, xem duoc, tra loi; A va chu san thay tra loi; B nhan cac moc cua booking. */
class BookingPartnerInviteTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private ReminderService reminderService;
    @Autowired private EntityManager entityManager;

    private User partner;
    private String partnerToken;

    @BeforeEach
    void setUpPartner() throws Exception {
        partner = persistUser("flow-b", Role.PLAYER);
        partnerToken = loginAs(partner);
    }

    private Booking booking(String id) {
        entityManager.flush();
        entityManager.clear();
        return bookingRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    private String bookWithPartner() throws Exception {
        Instant start = nextMonday().atTime(LocalTime.of(6, 0).plusMinutes(100L * slot++)).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        String body = mockMvc.perform(post("/api/v1/bookings").header("Authorization", bearer(playerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courtId":"%s","startTime":"%s","durationMinutes":60,"partnerUserId":"%s"}
                                """.formatted(court.getId(), start, partner.getId())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.id");
    }

    private void respond(String id, String token, boolean join, String reason, int expected) throws Exception {
        mockMvcPost("/api/v1/bookings/" + id + "/partner-response", token,
                "{\"join\":%s,\"reason\":%s}".formatted(join, reason == null ? "null" : "\"" + reason + "\""), expected);
    }

    @Test
    @DisplayName("Tao booking co doi tac: B duoc bao (mo chi tiet booking), thay trong Lich dat voi vai tro doi tac, xem chi tiet chi xem")
    void partnerInvitedAndCanView() throws Exception {
        String id = bookWithPartner();
        assertThat(booking(id).getPartners().getFirst().getStatus()).isEqualTo(BookingPartnerStatus.INVITED);
        assertThat(notificationsOf(partner, "booking_partner")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Bạn được mời chơi cùng");
            assertThat(n.getContent()).contains(player.getFullName()).contains("San Thong Bao");
            assertThat(n.getDataJson()).containsEntry("route", "/bookings/" + id);
            // Gop y #1: B biet gia san va phan cua minh khi chia deu.
            java.math.BigDecimal payable = booking(id).getPayableAmount();
            java.math.BigDecimal half = payable.divide(java.math.BigDecimal.valueOf(2), 0, java.math.RoundingMode.CEILING);
            assertThat(n.getContent()).contains("Tiền sân " + money(payable)).contains("chia đều 2 người mỗi người " + money(half));
        });
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(partnerToken)))
                .andExpect(jsonPath("$.payableAmount").isNumber());

        mockMvc.perform(get("/api/v1/bookings?tab=all&page=0&size=20").header("Authorization", bearer(partnerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].viewerRole").value("partner"))
                .andExpect(jsonPath("$.content[0].bookerName").value(player.getFullName()))
                .andExpect(jsonPath("$.content[0].canReview").value(false));
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(partnerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerRole").value("partner"))
                .andExpect(jsonPath("$.cancellable").value(false))
                .andExpect(jsonPath("$.cancellation").doesNotExist())
                .andExpect(jsonPath("$.partners[0].status").value("invited"));
        // B khong huy, khong thanh toan thay nguoi dat.
        mockMvcPost("/api/v1/bookings/" + id + "/cancel", partnerToken, "{\"reason\":\"Khong di\"}", 404);
    }

    @Test
    @DisplayName("B tham gia: A duoc bao; tra loi lai lan nua khong gui them; chu san thay doi tac va trang thai tham gia")
    void partnerJoins() throws Exception {
        String id = bookWithPartner();
        respond(id, partnerToken, true, null, 200);
        respond(id, partnerToken, true, null, 200);

        assertThat(booking(id).getPartners().getFirst().getStatus()).isEqualTo(BookingPartnerStatus.ACCEPTED);
        assertThat(notificationsOf(player, "booking_partner")).singleElement().satisfies(n ->
                assertThat(n.getTitle()).isEqualTo("Đối tác sẽ chơi cùng bạn"));
        mockMvc.perform(get("/api/v1/owner/booking-requests?page=0&size=20").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].partners[0].fullName").value(partner.getFullName()))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].partners[0].status").value("accepted"));
    }

    @Test
    @DisplayName("B khong tham gia kem ly do: A duoc bao kem ly do, booking giu nguyen, B het thay booking va khong nhan thong bao sau do")
    void partnerDeclines() throws Exception {
        String id = bookWithPartner();
        respond(id, partnerToken, false, "Ban viec nha", 200);

        Booking declined = booking(id);
        assertThat(declined.getPartners().getFirst().getStatus()).isEqualTo(BookingPartnerStatus.DECLINED);
        assertThat(declined.getStatus()).isEqualTo(BookingStatus.PENDING_OWNER_CONFIRMATION);
        assertThat(notificationsOf(player, "booking_partner")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Đối tác không tham gia");
            assertThat(n.getContent()).contains("Lý do: Ban viec nha").contains("vẫn giữ nguyên");
        });
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(partnerToken))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bookings?tab=all&page=0&size=20").header("Authorization", bearer(partnerToken)))
                .andExpect(jsonPath("$.totalElements").value(0));

        int before = notificationsOf(partner).size();
        accept(id);
        assertThat(notificationsOf(partner)).hasSize(before);
    }

    @Test
    @DisplayName("B (chua tu choi) nhan cac moc: chu san nhan booking, xac nhan thu tien, nhac gio choi; A huy thi B duoc bao")
    void partnerFollowsLifecycle() throws Exception {
        String id = bookWithPartner();
        accept(id);
        assertThat(notificationsOf(partner, "booking_confirmed")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Chủ sân đã nhận booking bạn được mời"));
        reportPaid(id);
        mockMvcPost("/api/v1/owner/payments/" + paymentOf(id).getId() + "/confirm", ownerToken, null, 200);
        assertThat(notificationsOf(partner, "booking_confirmed")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Lịch chơi đã được chốt"));

        Booking booking = booking(id);
        Instant start = Instant.now().plus(5, ChronoUnit.HOURS);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(start);
            item.setEndTime(start.plus(60, ChronoUnit.MINUTES));
        }
        bookingRepository.saveAndFlush(booking);
        reminderService.remindBookings(Instant.now());
        assertThat(notificationsOf(partner, "booking_reminder")).singleElement().satisfies(n ->
                assertThat(n.getContent()).contains("Bạn chơi cùng " + player.getFullName()));

        mockMvcPost("/api/v1/bookings/" + id + "/cancel", playerToken, "{\"reason\":\"Doi lich\"}", 200);
        assertThat(notificationsOf(partner, "booking_cancelled")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Booking bạn được mời đã bị hủy"));
    }

    @Test
    @DisplayName("Chu san tu choi hoac yeu cau het han: B duoc bao")
    void partnerToldOnRejectAndExpiry() throws Exception {
        String rejected = bookWithPartner();
        mockMvcPost("/api/v1/owner/booking-requests/" + rejected + "/reject", ownerToken, "{\"reasonCode\":\"maintenance\"}", 200);
        assertThat(notificationsOf(partner, "booking_cancelled")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Booking bạn được mời đã bị từ chối"));

        String expiring = bookWithPartner();
        Booking booking = booking(expiring);
        booking.setOwnerResponseExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        bookingRepository.saveAndFlush(booking);
        bookingService.expireOverdueBookings();
        assertThat(notificationsOf(partner, "booking_cancelled")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Booking bạn được mời đã hết hạn"));
    }

    @Test
    @DisplayName("Nguoi la khong xem, khong tra loi duoc (404); nguoi dat khong tra loi thay B (404); qua gio choi thi khong tra loi duoc (409)")
    void guards() throws Exception {
        String id = bookWithPartner();
        String strangerToken = loginAs(persistUser("flow-stranger", Role.PLAYER));
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(strangerToken))).andExpect(status().isNotFound());
        respond(id, strangerToken, true, null, 404);
        respond(id, playerToken, true, null, 404);

        Booking booking = booking(id);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(Instant.now().minus(1, ChronoUnit.HOURS));
            item.setEndTime(Instant.now().plus(1, ChronoUnit.HOURS));
        }
        bookingRepository.saveAndFlush(booking);
        respond(id, partnerToken, true, null, 409);
    }

    @Test
    @DisplayName("Sau khi choi: B da tham gia co goi y ghi tran voi nguoi choi cung la A va ghi tran tu booking duoc")
    void acceptedPartnerGetsMatchSuggestion() throws Exception {
        String id = bookWithPartner();
        respond(id, partnerToken, true, null, 200);
        Booking booking = booking(id);
        Instant played = Instant.now().minus(3, ChronoUnit.HOURS);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(played);
            item.setEndTime(played.plus(60, ChronoUnit.MINUTES));
        }
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedAt(Instant.now());
        bookingRepository.saveAndFlush(booking);

        mockMvc.perform(get("/api/v1/matches/suggestions?page=0&size=10").header("Authorization", bearer(partnerToken)))
                .andExpect(jsonPath("$.content[0].bookingId").value(id))
                .andExpect(jsonPath("$.content[0].partnerUserId").value(player.getId().toString()));
        mockMvc.perform(post("/api/v1/matches").header("Authorization", bearer(partnerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bookingId":"%s","venueId":"%s","matchType":"single","scheduledAt":"%s","team1UserIds":["%s"],"team2UserIds":["%s"]}
                                """.formatted(id, venue.getId(), played, partner.getId(), player.getId())))
                .andExpect(status().isCreated());
    }

    private static String money(java.math.BigDecimal amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount.longValue()).replace(',', '.') + "đ";
    }
}
