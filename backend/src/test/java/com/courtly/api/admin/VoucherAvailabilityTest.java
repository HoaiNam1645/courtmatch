package com.courtly.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.notification.Notification;
import com.courtly.domain.notification.NotificationRepository;
import com.courtly.domain.voucher.Voucher;
import com.courtly.domain.voucher.VoucherRepository;
import com.courtly.service.notification.VoucherNotifier;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;

/** S10 - voucher de kham pha: danh sach cong khai, bao nguoi du dieu kien khi phat hanh va khi vua du dieu kien. */
class VoucherAvailabilityTest extends AdminApiTestBase {

    @Autowired private NotificationRepository notificationRepository;
    @Autowired private VoucherRepository voucherRepository;
    @Autowired private VoucherNotifier voucherNotifier;

    private String adminToken;
    private User player;

    @BeforeEach
    void setUp() throws Exception {
        ensureAdminSetup();
        adminToken = loginAs(persistAdmin("s10-admin"));
        player = persistUser("s10-player", Role.PLAYER);
    }

    /** Thong bao voucher cua nguoi choi ve mot ma cu the (DB co the co san voucher mau tu seeder). */
    private List<Notification> notices(User user, String code) {
        return notificationRepository.findForUser(user.getId(), "voucher_available", false, PageRequest.of(0, 50)).getContent()
                .stream().filter(n -> n.getContent().contains(code)).toList();
    }

    private String create(String code, String extra) throws Exception {
        String body = """
                {"code":"%s","name":"Uu dai %s","discountPercent":15,"maxDiscountAmount":30000,
                 "validFrom":"%s","validUntil":"%s"%s}
                """.formatted(code, code, Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(10, ChronoUnit.DAYS), extra);
        return mockMvc.perform(post("/api/v1/admin/vouchers").header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("Danh sach voucher cong khai xem duoc khi chua dang nhap, kem dieu kien; voucher het han khong hien")
    void publicList() throws Exception {
        String code = "S10PUB" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        create(code, ",\"minBookingMatches\":3");
        Voucher expired = new Voucher();
        expired.setId(UUID.randomUUID());
        expired.setCode("S10OLD" + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        expired.setName("Het han");
        expired.setDiscountPercent(BigDecimal.TEN);
        expired.setValidFrom(Instant.now().minus(10, ChronoUnit.DAYS));
        expired.setValidUntil(Instant.now().minus(1, ChronoUnit.DAYS));
        expired.setCreatedAt(Instant.now());
        voucherRepository.saveAndFlush(expired);

        mockMvc.perform(get("/api/v1/vouchers/public"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='" + code + "')].minBookingMatches").value(3))
                .andExpect(jsonPath("$[?(@.code=='" + expired.getCode() + "')]").isEmpty());
    }

    @Test
    @DisplayName("Admin phat hanh voucher khong dieu kien: nguoi choi du dieu kien duoc bao mot lan, mo trang uu dai")
    void issuedNotifiesEligible() throws Exception {
        String code = "S10ALL" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        create(code, "");
        assertThat(notices(player, code)).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Bạn có voucher dùng được");
            assertThat(n.getContent()).contains(code).contains("giảm 15%").contains("tối đa 30.000đ");
            assertThat(n.getDataJson()).containsEntry("route", "/uu-dai");
        });
        // Kiem tra lai (vd sau mot tran) khong bao trung voucher da bao.
        voucherNotifier.checkPlayer(player.getId());
        assertThat(notices(player, code)).hasSize(1);
    }

    @Test
    @DisplayName("Voucher co dieu kien chua dat: khong bao; khi nguoi choi dat dieu kien thi kiem tra lai se bao")
    void notifiedWhenBecomingEligible() throws Exception {
        String code = "S10ELO" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        create(code, ",\"minElo\":1500");
        assertThat(notices(player, code)).isEmpty();

        jdbc().update("INSERT INTO player_statistics (user_id, rating_score) VALUES (?, 1600) ON CONFLICT (user_id) DO UPDATE SET rating_score = 1600",
                player.getId());
        voucherNotifier.checkPlayer(player.getId());
        assertThat(notices(player, code)).hasSize(1);
    }

    private org.springframework.jdbc.core.JdbcTemplate jdbc() {
        return applicationContext.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
    }

    @Autowired private org.springframework.context.ApplicationContext applicationContext;
}
