package com.courtly.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.match.Match;
import com.courtly.domain.match.MatchRepository;
import com.courtly.service.booking.BookingService;
import com.courtly.service.match.MatchService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** S7 - thong bao sau buoi choi: goi y ghi tran/danh gia san, tran bi bao sai/chot/tu huy, nhan danh gia. */
class PlayerFollowUpNotificationTest extends NotificationFlowTestBase {

    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingService bookingService;
    @Autowired private MatchService matchService;
    @Autowired private MatchRepository matchRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private com.courtly.domain.matching.PlayerConnectionRepository connectionRepository;

    private User opponent;
    private String opponentToken;

    @BeforeEach
    void setUpOpponent() throws Exception {
        opponent = persistUser("flow-opp", Role.PLAYER);
        opponentToken = loginAs(opponent);
        // S9: tran ghi tu booking chi gom doi tac da ket noi.
        for (User[] pair : new User[][] {{player, opponent}, {opponent, player}}) {
            com.courtly.domain.matching.PlayerConnection connection = new com.courtly.domain.matching.PlayerConnection();
            connection.setId(UUID.randomUUID());
            connection.setUser(pair[0]);
            connection.setPartner(pair[1]);
            connection.setStatus(com.courtly.common.enums.ConnectionStatus.ACTIVE);
            connectionRepository.saveAndFlush(connection);
        }
    }

    /** Booking da tra tien, gio choi da qua, job hoan thanh chay xong. */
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
        entityManager.flush();
        return id;
    }

    private String matchWithResult(String bookingId) throws Exception {
        Booking booking = bookingRepository.findById(UUID.fromString(bookingId)).orElseThrow();
        Instant played = booking.getItems().getFirst().getStartTime();
        String body = mockMvc.perform(post("/api/v1/matches").header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bookingId":"%s","venueId":"%s","matchType":"single","scheduledAt":"%s","team1UserIds":["%s"],"team2UserIds":["%s"]}
                                """.formatted(bookingId, venue.getId(), played, player.getId(), opponent.getId())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String matchId = com.jayway.jsonpath.JsonPath.read(body, "$.id");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/matches/" + matchId + "/result")
                        .header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"games\":[{\"gameNo\":1,\"team1Score\":21,\"team2Score\":15},{\"gameNo\":2,\"team1Score\":21,\"team2Score\":18}]}"))
                .andExpect(status().isOk());
        return matchId;
    }

    @Test
    @DisplayName("Booking hoan thanh: nguoi dat duoc goi y ghi ket qua va danh gia san kem han, mo chi tiet booking")
    void completedBookingNudgesBooker() throws Exception {
        String id = finishedBooking();
        assertThat(notificationsOf(player, "booking_completed")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Buổi chơi đã xong");
            assertThat(n.getContent()).contains("Ghi kết quả trận").contains("đánh giá sân trước");
            assertThat(n.getDataJson()).containsEntry("route", "/bookings/" + id);
        });
    }

    @Test
    @DisplayName("Doi thu bao sai: nguoi tao tran duoc bao kem ly do; doi thu xac nhan: ca hai duoc bao ket qua chot va Elo")
    void disputeThenConfirm() throws Exception {
        String matchId = matchWithResult(finishedBooking());
        mockMvcPost("/api/v1/matches/" + matchId + "/dispute", opponentToken, "{\"reason\":\"Set 2 la 18-21\"}", 200);
        assertThat(notificationsOf(player, "match_scheduled")).anySatisfy(n -> {
            assertThat(n.getTitle()).isEqualTo("Kết quả trận bị báo sai");
            assertThat(n.getContent()).contains("Set 2 la 18-21").contains("sửa tỷ số");
        });

        // Nguoi tao sua ty so, doi thu xac nhan.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/matches/" + matchId + "/result")
                        .header("Authorization", bearer(playerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"games\":[{\"gameNo\":1,\"team1Score\":21,\"team2Score\":15},{\"gameNo\":2,\"team1Score\":18,\"team2Score\":21},{\"gameNo\":3,\"team1Score\":21,\"team2Score\":19}]}"))
                .andExpect(status().isOk());
        mockMvcPost("/api/v1/matches/" + matchId + "/confirm", opponentToken, null, 200);
        for (User user : new User[] {player, opponent}) {
            assertThat(notificationsOf(user, "match_scheduled")).anySatisfy(n -> {
                assertThat(n.getTitle()).isEqualTo("Kết quả trận đã được chốt");
                assertThat(n.getContent()).containsPattern("Elo của bạn [+-]");
            });
        }
    }

    @Test
    @DisplayName("Tran bi bao sai qua 7 ngay: tu huy va bao moi nguoi trong tran")
    void expiredDisputeCancelsAndNotifies() throws Exception {
        String matchId = matchWithResult(finishedBooking());
        mockMvcPost("/api/v1/matches/" + matchId + "/dispute", opponentToken, "{\"reason\":\"Sai ty so\"}", 200);
        Match match = matchRepository.findById(UUID.fromString(matchId)).orElseThrow();
        matchRepository.saveAndFlush(match);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE match_players SET result_disputed_at = now() - interval '8 days' WHERE match_id = :id AND result_disputed_at IS NOT NULL")
                .setParameter("id", UUID.fromString(matchId)).executeUpdate();
        entityManager.clear();

        matchService.cancelExpiredDisputes();

        for (User user : new User[] {player, opponent}) {
            assertThat(notificationsOf(user, "match_scheduled")).anySatisfy(n -> assertThat(n.getTitle()).isEqualTo("Trận đấu đã tự hủy"));
        }
    }

    @Test
    @DisplayName("Nhan danh gia doi tac: nguoi duoc danh gia duoc bao so sao; danh gia san moi: chu san duoc bao")
    void reviewsNotifyTheReviewed() throws Exception {
        String bookingId = finishedBooking();
        String matchId = matchWithResult(bookingId);
        mockMvcPost("/api/v1/matches/" + matchId + "/confirm", opponentToken, null, 200);
        mockMvcPost("/api/v1/partner-reviews", opponentToken,
                "{\"matchId\":\"%s\",\"reviewedUserId\":\"%s\",\"rating\":2,\"comment\":\"Den tre\"}".formatted(matchId, player.getId()), 201);
        assertThat(notificationsOf(player, "review_received")).singleElement().satisfies(n -> {
            assertThat(n.getContent()).contains("2 sao").contains("báo cáo");
            assertThat(n.getDataJson()).containsEntry("route", "/partners/" + player.getId() + "/reviews");
        });

        mockMvcPost("/api/v1/bookings/" + bookingId + "/venue-review", playerToken, "{\"rating\":1,\"comment\":\"Den hong\"}", 201);
        assertThat(notificationsOf(owner, "review_received")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Sân của bạn có đánh giá mới");
            assertThat(n.getContent()).contains("1 sao").contains("Den hong");
        });
    }
}
