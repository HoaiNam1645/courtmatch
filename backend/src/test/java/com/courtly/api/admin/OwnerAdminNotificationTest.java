package com.courtly.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.common.enums.ApprovalStatus;
import com.courtly.common.enums.VenueStatus;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.notification.Notification;
import com.courtly.domain.notification.NotificationRepository;
import com.courtly.domain.venue.Venue;
import com.courtly.service.notification.ReminderService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;

/** S7 - thong bao con thieu giua chu san va quan tri vien: duyet san, cong no hoa hong, khoa nguoi choi. */
class OwnerAdminNotificationTest extends AdminFinanceTestBase {

    @Autowired private NotificationRepository notificationRepository;
    @Autowired private ReminderService reminderService;

    private List<Notification> notices(User user, String type) {
        entityManager.flush();
        return notificationRepository.findForUser(user.getId(), type, false, PageRequest.of(0, 50)).getContent();
    }

    private void postJson(String path, String token, String body, int expected) throws Exception {
        var request = post(path).header("Authorization", bearer(token));
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        mockMvc.perform(request).andExpect(status().is(expected));
    }

    @Test
    @DisplayName("San gui duyet lai: admin co quyen duyet duoc bao; admin duyet: chu san duoc bao va mo dung san")
    void venueResubmitAndApprove() throws Exception {
        venue.setApprovalStatus(ApprovalStatus.REJECTED);
        venue.setStatus(VenueStatus.REJECTED);
        venueRepository.saveAndFlush(venue);
        postJson("/api/v1/owner/venues/" + venue.getId() + "/resubmit", loginAs(owner), null, 200);
        assertThat(notices(admin, "venue_approval")).anySatisfy(n -> {
            assertThat(n.getTitle()).isEqualTo("Sân gửi duyệt lại");
            assertThat(n.getContent()).contains(venue.getName());
            assertThat(n.getDataJson()).containsEntry("route", "/admin/venues");
        });

        postJson("/api/v1/admin/venues/" + venue.getId() + "/approve", adminToken, null, 200);
        assertThat(notices(owner, "venue_approval")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Sân đã được duyệt");
            assertThat(n.getDataJson()).containsEntry("route", "/owner/venues/" + venue.getId());
        });
    }

    @Test
    @DisplayName("Admin tu choi san dang cho duyet: chu san duoc bao kem ly do")
    void venueRejectedTellsOwner() throws Exception {
        Venue pending = persistVenue(owner, "San Cho Duyet S7");
        pending.setApprovalStatus(ApprovalStatus.PENDING);
        pending.setStatus(VenueStatus.PENDING);
        venueRepository.saveAndFlush(pending);
        postJson("/api/v1/admin/venues/" + pending.getId() + "/reject", adminToken,
                "{\"reasonCode\":\"other\",\"note\":\"Anh san bi mo\"}", 200);
        assertThat(notices(owner, "venue_approval")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Sân bị từ chối");
            assertThat(n.getContent()).contains("Anh san bi mo").contains("gửi duyệt lại");
        });
    }

    @Test
    @DisplayName("Chu san bao da tra cong no: admin co quyen quan ly hoa hong duoc bao; admin chot ky: chu san duoc bao so phai tra")
    void commissionReportAndSettlement() throws Exception {
        commission(owner, venue, "due", "18000", -1, null);
        postJson("/api/v1/owner/commission-payments", loginAs(owner),
                "{\"amount\":18000,\"paidOn\":\"%s\",\"referenceCode\":\"S7-REF-1\"}".formatted(LocalDate.now(VN)), 201);
        assertThat(notices(admin, "commission_update")).anySatisfy(n -> {
            assertThat(n.getTitle()).isEqualTo("Chủ sân báo đã thanh toán công nợ");
            assertThat(n.getContent()).contains("18.000đ").contains("S7-REF-1");
        });

        commission(otherOwner, otherVenue, "due", "25000", 5, null);
        LocalDate today = LocalDate.now(VN);
        postJson("/api/v1/admin/finance/settlements", adminToken,
                "{\"ownerId\":\"%s\",\"periodFrom\":\"%s\",\"periodTo\":\"%s\"}".formatted(otherOwner.getId(), today.minusDays(30), today), 201);
        assertThat(notices(otherOwner, "commission_update")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Đã chốt kỳ công nợ hoa hồng");
            assertThat(n.getContent()).contains("25.000đ").contains("1 booking");
        });
    }

    @Test
    @DisplayName("Nhac hoa hong: con 2 ngay toi han va vua qua han, moi moc nhac mot lan, gop theo chu san")
    void commissionReminders() throws Exception {
        commission(owner, venue, "due", "18000", 2, null);
        commission(owner, venue, "pending", "12000", 2, null);
        commission(owner, venue, "due", "9000", -1, null);
        reminderService.remindCommissions(Instant.now());
        reminderService.remindCommissions(Instant.now().plus(1, ChronoUnit.HOURS));

        List<Notification> sent = notices(owner, "commission_update");
        assertThat(sent).filteredOn(n -> n.getTitle().equals("Hoa hồng sắp tới hạn")).singleElement()
                .satisfies(n -> assertThat(n.getContent()).startsWith("Bạn có 2 khoản hoa hồng sẽ tới hạn trong 3 ngày"));
        assertThat(sent).filteredOn(n -> n.getTitle().equals("Hoa hồng đã quá hạn")).singleElement()
                .satisfies(n -> assertThat(n.getContent()).startsWith("Bạn có 1 khoản hoa hồng vừa quá hạn"));
    }

    @Test
    @DisplayName("Khoa nguoi choi dang co booking sap toi: chu san duoc bao kem ma booking; nguoi bi khoa dang nhap thay ly do")
    void bannedPlayerWithBookings() throws Exception {
        User booker = persistUser("s7-booker", Role.PLAYER);
        String bookingId = createBooking(loginAs(booker), venue.getCourts().getFirst(), nextMonday(), LocalTime.of(7, 0));
        String code = bookingRepository.findById(java.util.UUID.fromString(bookingId)).orElseThrow().getBookingCode();

        postJson("/api/v1/admin/users/" + booker.getId() + "/status", adminToken,
                "{\"status\":\"banned\",\"reason\":\"Gian lan ket qua tran\"}", 200);
        assertThat(notices(owner, "player_restricted")).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).isEqualTo("Người chơi có booking tại sân bị khóa");
            assertThat(n.getContent()).contains(booker.getFullName()).contains(code).contains("không tự hủy");
        });

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emailOrPhone\":\"%s\",\"password\":\"%s\"}".formatted(booker.getEmail(), PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Lý do: Gian lan ket qua tran")));
    }
}
