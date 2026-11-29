package com.courtly.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.ReviewStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.notification.Notification;
import com.courtly.domain.notification.NotificationRepository;
import com.courtly.domain.review.PartnerReview;
import com.courtly.domain.review.PartnerReviewRepository;
import com.courtly.domain.review.ReportRepository;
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
import org.springframework.test.web.servlet.ResultActions;

/** S8 - nguoi choi bao cao nguoi choi khac va danh gia doi tac minh nhan duoc; admin duoc bao va xu ly, nguoi bao cao nhan ket luan. */
class PlayerReportTest extends AdminApiTestBase {

    @Autowired private PartnerReviewRepository reviewRepository;
    @Autowired private ReportRepository reportRepository;
    @Autowired private NotificationRepository notificationRepository;

    private User admin;
    private String adminToken;
    private User me;
    private String myToken;
    private User other;

    @BeforeEach
    void setUp() throws Exception {
        ensureAdminSetup();
        admin = persistAdmin("s8-admin");
        adminToken = loginAs(admin);
        me = persistUser("s8-me", Role.PLAYER);
        myToken = loginAs(me);
        other = persistUser("s8-other", Role.PLAYER);
    }

    private ResultActions report(String token, String type, UUID target, String reason, String description) throws Exception {
        return mockMvc.perform(post("/api/v1/reports").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"%s\",\"targetId\":\"%s\",\"reason\":\"%s\",\"description\":%s}".formatted(type, target, reason,
                        description == null ? "null" : "\"" + description + "\"")));
    }

    private List<Notification> notices(User user) {
        return notificationRepository.findForUser(user.getId(), "report_update", false, PageRequest.of(0, 20)).getContent();
    }

    private PartnerReview reviewAboutMe() {
        PartnerReview review = new PartnerReview();
        review.setId(UUID.randomUUID());
        review.setReviewer(other);
        review.setReviewedUser(me);
        review.setRating((short) 1);
        review.setComment("Choi an gian, bo tran giua chung");
        review.setStatus(ReviewStatus.VISIBLE);
        review.setCreatedAt(Instant.now().minus(1, ChronoUnit.HOURS));
        return reviewRepository.saveAndFlush(review);
    }

    @Test
    @DisplayName("Danh muc ly do co nhan tieng Viet, ly do khac bat buoc mo ta")
    void reasonsCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/reports/reasons").header("Authorization", bearer(myToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user[?(@.code=='no_show')].label").value("Hẹn chơi nhưng không đến"))
                .andExpect(jsonPath("$.partnerReview[?(@.code=='false_information')].label").value("Sai sự thật"))
                .andExpect(jsonPath("$.user[?(@.code=='other')].descriptionRequired").value(true));
    }

    @Test
    @DisplayName("Bao cao nguoi choi: tao bao cao cho xu ly, admin co quyen xu ly duoc bao; bao cao lai khi con cho thi 409")
    void reportPlayer() throws Exception {
        report(myToken, "user", other.getId(), "cheating", "Tu nhap ty so sai").andExpect(status().isCreated())
                .andExpect(jsonPath("$.reasonLabel").value("Gian lận kết quả trận"))
                .andExpect(jsonPath("$.status").value("pending"));
        assertThat(notices(admin)).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Báo cáo người chơi mới");
            assertThat(n.getContent()).contains(me.getFullName()).contains(other.getFullName()).contains("Gian lận kết quả trận");
            assertThat(n.getDataJson()).containsEntry("route", "/admin/user-reports");
        });
        report(myToken, "user", other.getId(), "abuse", null).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Khong hop le: tu bao cao chinh minh, ly do ngoai danh muc, ly do khac thieu mo ta, doi tuong khong ton tai")
    void invalidReports() throws Exception {
        report(myToken, "user", me.getId(), "abuse", null).andExpect(status().isBadRequest());
        report(myToken, "user", other.getId(), "not_a_reason", null).andExpect(status().isBadRequest());
        report(myToken, "user", other.getId(), "other", "ngan").andExpect(status().isBadRequest());
        report(myToken, "user", UUID.randomUUID(), "abuse", null).andExpect(status().isNotFound());
        report(myToken, "venue", other.getId(), "abuse", null).andExpect(status().isBadRequest());
        assertThat(reportRepository.findAll()).noneMatch(r -> r.getReporter().getId().equals(me.getId()));
    }

    @Test
    @DisplayName("Bao cao danh gia doi tac: chi nguoi duoc danh gia bao cao duoc; nguoi khac 404")
    void reportReviewAboutMe() throws Exception {
        PartnerReview review = reviewAboutMe();
        report(loginAs(other), "partner_review", review.getId(), "false_information", null).andExpect(status().isNotFound());
        report(myToken, "partner_review", review.getId(), "false_information", "Toi khong bo tran").andExpect(status().isCreated());
        assertThat(notices(admin)).anySatisfy(n -> {
            assertThat(n.getTitle()).isEqualTo("Báo cáo đánh giá đối tác mới");
            assertThat(n.getDataJson()).containsEntry("route", "/admin/review-reports");
        });
    }

    @Test
    @DisplayName("Admin ket luan: nguoi bao cao duoc bao ket qua (chap nhan hoac khong thay vi pham)")
    void reporterToldConclusion() throws Exception {
        report(myToken, "user", other.getId(), "harassment", null).andExpect(status().isCreated());
        UUID reportId = reportRepository.findAll().stream().filter(r -> r.getReporter().getId().equals(me.getId())).findFirst().orElseThrow().getId();
        mockMvc.perform(post("/api/v1/admin/user-reports/" + reportId + "/start").header("Authorization", bearer(adminToken))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/user-reports/" + reportId + "/reject").header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Khong du bang chung\"}")).andExpect(status().isOk());
        assertThat(notices(me)).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Báo cáo của bạn đã có kết luận");
            assertThat(n.getContent()).contains("không thấy vi phạm");
        });

        PartnerReview review = reviewAboutMe();
        report(myToken, "partner_review", review.getId(), "abuse", null).andExpect(status().isCreated());
        UUID reviewReport = reportRepository.findAll().stream()
                .filter(r -> r.getTargetId().equals(review.getId())).findFirst().orElseThrow().getId();
        mockMvc.perform(post("/api/v1/admin/review-reports/" + reviewReport + "/start").header("Authorization", bearer(adminToken))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/review-reports/" + reviewReport + "/hide").header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Loi le xuc pham\"}")).andExpect(status().isOk());
        assertThat(notices(me)).anySatisfy(n -> assertThat(n.getContent()).contains("đã xử lý báo cáo đánh giá đối tác"));
    }
}
