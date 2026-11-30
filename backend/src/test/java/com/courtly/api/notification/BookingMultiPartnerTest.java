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
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Danh doi tu booking: moi toi da 3 nguoi choi cung, moi nguoi tra loi rieng; ghi tran doi du 4 nguoi. */
class BookingMultiPartnerTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private EntityManager entityManager;

    private User b;
    private User c;
    private User d;
    private String bToken;
    private String cToken;
    private String dToken;

    @BeforeEach
    void setUpPartners() throws Exception {
        b = persistUser("multi-b", Role.PLAYER);
        c = persistUser("multi-c", Role.PLAYER);
        d = persistUser("multi-d", Role.PLAYER);
        bToken = loginAs(b);
        cToken = loginAs(c);
        dToken = loginAs(d);
    }

    private Booking booking(String id) {
        entityManager.flush();
        entityManager.clear();
        return bookingRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    private ResultActions book(List<User> partners) throws Exception {
        Instant start = nextMonday().atTime(LocalTime.of(6, 0).plusMinutes(100L * slot++)).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        String ids = partners.stream().map(user -> "\"" + user.getId() + "\"").collect(Collectors.joining(","));
        return mockMvc.perform(post("/api/v1/bookings").header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"courtId\":\"%s\",\"startTime\":\"%s\",\"durationMinutes\":60,\"partnerUserIds\":[%s]}".formatted(court.getId(), start, ids)));
    }

    private String bookWith(List<User> partners) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(book(partners).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void respond(String id, String token, boolean join) throws Exception {
        mockMvcPost("/api/v1/bookings/" + id + "/partner-response", token, "{\"join\":%s,\"reason\":%s}".formatted(join, join ? "null" : "\"Ban\""), 200);
    }

    private static String money(BigDecimal amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount.longValue()).replace(',', '.') + "đ";
    }

    @Test
    @DisplayName("Moi 3 nguoi: ca ba duoc bao (biet ai choi cung, chia deu 4 nguoi); chi tiet co 3 nguoi theo thu tu moi; chu san thay ca ba")
    void invitesThree() throws Exception {
        String id = bookWith(List.of(b, c, d));
        BigDecimal payable = booking(id).getPayableAmount();
        String quarter = money(payable.divide(BigDecimal.valueOf(4), 0, RoundingMode.CEILING));
        for (User user : List.of(b, c, d)) {
            assertThat(notificationsOf(user, "booking_partner")).singleElement().satisfies(n -> {
                assertThat(n.getContent()).contains("chia đều 4 người mỗi người " + quarter);
                assertThat(n.getContent()).contains("(cùng ");
            });
        }
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.partners.length()").value(3))
                .andExpect(jsonPath("$.partners[0].fullName").value(b.getFullName()))
                .andExpect(jsonPath("$.partners[2].fullName").value(d.getFullName()));
        mockMvc.perform(get("/api/v1/owner/booking-requests?page=0&size=20").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].partners.length()").value(3));
        assertThat(notificationsOf(owner, "booking_request")).anySatisfy(n ->
                assertThat(n.getContent()).contains("Chơi cùng " + b.getFullName() + ", " + c.getFullName() + ", " + d.getFullName()));
    }

    @Test
    @DisplayName("Moi qua 3 nguoi 400; moi chinh minh 400; trung nguoi thi gop lai; partnerUserId cu van dung duoc")
    void validation() throws Exception {
        User e = persistUser("multi-e", Role.PLAYER);
        book(List.of(b, c, d, e)).andExpect(status().isBadRequest());
        book(List.of(b, player)).andExpect(status().isBadRequest());
        String id = bookWith(List.of(b, b, c));
        assertThat(booking(id).getPartners()).hasSize(2);
    }

    @Test
    @DisplayName("Moi nguoi tra loi rieng: C tu choi thi chi C ra khoi booking, A duoc bao ten C; B, D van thay va nhan moc booking")
    void respondsIndividually() throws Exception {
        String id = bookWith(List.of(b, c, d));
        respond(id, bToken, true);
        respond(id, cToken, false);
        Booking saved = booking(id);
        assertThat(saved.getPartners().stream().map(p -> p.getStatus()).toList())
                .containsExactly(BookingPartnerStatus.ACCEPTED, BookingPartnerStatus.DECLINED, BookingPartnerStatus.INVITED);
        assertThat(saved.sharingPlayers()).isEqualTo(3);
        assertThat(notificationsOf(player, "booking_partner")).anySatisfy(n -> assertThat(n.getContent()).contains(c.getFullName() + " không tham gia"));
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(cToken))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(dToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.viewerRole").value("partner"));

        accept(id);
        assertThat(notificationsOf(b, "booking_confirmed")).hasSize(1);
        assertThat(notificationsOf(d, "booking_confirmed")).hasSize(1);
        assertThat(notificationsOf(c, "booking_confirmed")).isEmpty();
    }

    @Test
    @DisplayName("Booking da choi xong voi 3 nguoi da tham gia: goi y ghi tran co du 3 nguoi con lai; ghi tran doi 4 nguoi khong can ket noi")
    void doubleMatchFromBooking() throws Exception {
        String id = bookWith(List.of(b, c, d));
        for (String token : List.of(bToken, cToken, dToken)) {
            respond(id, token, true);
        }
        accept(id);
        reportPaid(id);
        mockMvcPost("/api/v1/owner/payments/" + paymentOf(id).getId() + "/confirm", ownerToken, null, 200);
        Booking booking = bookingRepository.findById(UUID.fromString(id)).orElseThrow();
        Instant played = Instant.now().minus(3, ChronoUnit.HOURS);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(played);
            item.setEndTime(played.plus(60, ChronoUnit.MINUTES));
        }
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedAt(Instant.now());
        bookingRepository.saveAndFlush(booking);

        mockMvc.perform(get("/api/v1/matches/suggestions").header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].mates.length()").value(3));
        mockMvc.perform(get("/api/v1/matches/suggestions").header("Authorization", bearer(cToken)))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].mates[0].fullName").value(player.getFullName()));
        mockMvc.perform(post("/api/v1/matches").header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bookingId":"%s","matchType":"double","scheduledAt":"%s","team1UserIds":["%s","%s"],"team2UserIds":["%s","%s"]}
                                """.formatted(id, played, player.getId(), c.getId(), b.getId(), d.getId())))
                .andExpect(status().isCreated());
    }
}
