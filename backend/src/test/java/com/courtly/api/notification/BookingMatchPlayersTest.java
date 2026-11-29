package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.ConnectionStatus;
import com.courtly.common.enums.MatchStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.match.MatchRepository;
import com.courtly.domain.matching.PlayerConnection;
import com.courtly.domain.matching.PlayerConnectionRepository;
import com.courtly.service.booking.BookingService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** S9 - tran ghi tu booking (tinh Elo) chi gom nguoi lien quan; nguoi bi ghi vao tran rut ra duoc. */
class BookingMatchPlayersTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private MatchRepository matchRepository;
    @Autowired private PlayerConnectionRepository connectionRepository;

    private User stranger;
    private User friend;
    private String friendToken;

    @BeforeEach
    void setUpPlayers() throws Exception {
        stranger = persistUser("flow-stranger", Role.PLAYER);
        friend = persistUser("flow-friend", Role.PLAYER);
        friendToken = loginAs(friend);
        for (User[] pair : new User[][] {{player, friend}, {friend, player}}) {
            PlayerConnection connection = new PlayerConnection();
            connection.setId(UUID.randomUUID());
            connection.setUser(pair[0]);
            connection.setPartner(pair[1]);
            connection.setStatus(ConnectionStatus.ACTIVE);
            connectionRepository.saveAndFlush(connection);
        }
    }

    private String finishedBooking() throws Exception {
        String id = newBooking();
        accept(id);
        reportPaid(id);
        mockMvcPost("/api/v1/owner/payments/" + paymentOf(id).getId() + "/confirm", ownerToken, null, 200);
        Booking booking = bookingRepository.findById(UUID.fromString(id)).orElseThrow();
        Instant played = Instant.now().minus(3, ChronoUnit.HOURS);
        for (BookingItem item : booking.getItems()) {
            item.setStartTime(played);
            item.setEndTime(played.plus(60, ChronoUnit.MINUTES));
        }
        bookingRepository.saveAndFlush(booking);
        bookingService.completeFinishedBookings();
        return id;
    }

    private ResultActions createMatch(String bookingId, User opponent) throws Exception {
        Instant played = bookingRepository.findById(UUID.fromString(bookingId)).orElseThrow().getItems().getFirst().getStartTime();
        return mockMvc.perform(post("/api/v1/matches").header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"bookingId":"%s","venueId":"%s","matchType":"single","scheduledAt":"%s","team1UserIds":["%s"],"team2UserIds":["%s"]}
                        """.formatted(bookingId, venue.getId(), played, player.getId(), opponent.getId())));
    }

    @Test
    @DisplayName("Gan nguoi la (chua ket noi, khong phai doi tac booking) vao tran co booking: 400, khong tao tran, nguoi la khong bi bao")
    void strangerRejected() throws Exception {
        String bookingId = finishedBooking();
        createMatch(bookingId, stranger).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("đối tác đã kết nối")));
        assertThat(matchRepository.existsByBookingIdAndStatusNot(UUID.fromString(bookingId), MatchStatus.CANCELLED)).isFalse();
        assertThat(notificationsOf(stranger)).isEmpty();
    }

    @Test
    @DisplayName("Doi tac da ket noi: tao duoc tran tu booking")
    void connectedFriendAllowed() throws Exception {
        createMatch(finishedBooking(), friend).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Tran nhap thu cong (khong co booking, khong tinh Elo) van ghi duoc voi bat ky nguoi choi nao")
    void manualMatchStillOpen() throws Exception {
        mockMvc.perform(post("/api/v1/matches").header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bookingId":null,"venueId":null,"matchType":"single","scheduledAt":"%s","team1UserIds":["%s"],"team2UserIds":["%s"]}
                                """.formatted(Instant.now().minus(2, ChronoUnit.HOURS), player.getId(), stranger.getId())))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Nguoi bi ghi vao tran bao khong tham gia: tran huy, nguoi tao duoc bao; nguoi tao khong dung rut; tran da huy khong rut lai")
    void withdrawFromMatch() throws Exception {
        String body = createMatch(finishedBooking(), friend).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String matchId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mockMvcPost("/api/v1/matches/" + matchId + "/withdraw", playerToken, null, 409);
        mockMvcPost("/api/v1/matches/" + matchId + "/withdraw", friendToken, null, 204);
        assertThat(matchRepository.findById(UUID.fromString(matchId)).orElseThrow().getStatus()).isEqualTo(MatchStatus.CANCELLED);
        assertThat(notificationsOf(player, "match_scheduled")).anySatisfy(n -> {
            assertThat(n.getTitle()).isEqualTo("Người chơi không tham gia trận");
            assertThat(n.getContent()).contains(friend.getFullName());
        });
        mockMvcPost("/api/v1/matches/" + matchId + "/withdraw", friendToken, null, 409);
    }

    @Test
    @DisplayName("Goi y nguoi choi khi ghi tran tu booking: chi doi tac da ket noi (va nguoi trong booking), khong co nguoi la; tim theo ten khong dau")
    void participantsLimitedByBooking() throws Exception {
        String bookingId = finishedBooking();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/matches/participants")
                        .param("bookingId", bookingId).header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(friend.getId().toString()));
        String name = friend.getFullName().substring(0, 4).toLowerCase();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/matches/participants")
                        .param("bookingId", bookingId).param("q", name).header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/matches/participants")
                        .param("bookingId", bookingId).param("q", "khongcoai").header("Authorization", bearer(playerToken)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
