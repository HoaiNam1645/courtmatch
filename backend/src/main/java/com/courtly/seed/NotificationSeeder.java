package com.courtly.seed;

import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.notification.Notification;
import com.courtly.domain.notification.NotificationRepository;
import com.courtly.domain.notification.NotificationType;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Buoc 9: notifications.
 *
 * <p>notification_preferences da duoc tao cho tung tai khoan trong {@link UserSeeder}.
 */
@Slf4j
@Component
@Order(9)
@RequiredArgsConstructor
public class NotificationSeeder implements Seeder {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    /**
     * @param hoursAgo     thoi diem tao, tinh nguoc tu bay gio
     * @param readHoursAgo null nghia la chua doc
     */
    private record NotificationSeed(String key, String userKey, String type, String title,
                                    String content, int hoursAgo, Integer readHoursAgo,
                                    Map<String, Object> data) {
    }

    private static final List<NotificationSeed> NOTIFICATIONS = List.of(
            new NotificationSeed("notif-01", "player-01", NotificationType.BOOKING_CONFIRMED,
                    "Chủ sân đã chấp nhận đặt sân",
                    "Đơn CT-20260924-0001 tại Sân Cầu Lông Hải Châu đã được chủ sân chấp nhận. Hãy thanh toán trực tiếp cho chủ sân theo hướng dẫn.",
                    47, 46, Map.of("bookingCode", "CT-20260924-0001", "route", "/bookings")),
            new NotificationSeed("notif-02", "player-01", NotificationType.BOOKING_REMINDER,
                    "Nhắc lịch chơi sắp tới",
                    "18:00 ngày mai bạn có lịch tại Sân Cầu Lông Hải Châu, sân A.",
                    3, null, Map.of("bookingCode", "CT-20260924-0001", "route", "/bookings")),
            new NotificationSeed("notif-03", "player-02", NotificationType.PAYMENT_STATUS,
                    "Chờ thanh toán",
                    "Đơn CT-20260924-0002 sẽ hết hạn sau 10 phút nếu bạn chưa báo đã chuyển khoản hoặc chọn trả tiền mặt tại sân.",
                    1, null, Map.of("bookingCode", "CT-20260924-0002", "status", "pending")),
            new NotificationSeed("notif-04", "player-04", NotificationType.BOOKING_CANCELLED,
                    "Bạn đã hủy đặt sân",
                    "Đơn CT-20260918-0004 đã được hủy. Chủ sân hoàn tiền theo chính sách hủy và sẽ báo cho bạn khi đã chuyển.",
                    120, 118, Map.of("bookingCode", "CT-20260918-0004", "refund", true)),
            new NotificationSeed("notif-05", "player-05", NotificationType.PAYMENT_STATUS,
                    "Booking đã hết hạn thanh toán",
                    "Đơn CT-20260921-0005 đã hết hạn thanh toán. Bạn có thể chọn lịch khác.",
                    48, 40, Map.of("bookingCode", "CT-20260921-0005", "status", "expired")),
            new NotificationSeed("notif-06", "player-06", NotificationType.PARTNER_REQUEST,
                    "Lời mời ghép cặp mới",
                    "Nguyen Van An muốn ghép cặp đánh đôi với bạn.",
                    216, 214, Map.of("requesterKey", "player-01", "route", "/partners/requests")),
            new NotificationSeed("notif-07", "player-01", NotificationType.PARTNER_REQUEST_RESPONSE,
                    "Lời mời ghép cặp được chấp nhận",
                    "Vu Ngoc Ha đã chấp nhận lời mời ghép cặp của bạn.",
                    213, null, Map.of("partnerKey", "player-06", "route", "/partners")),
            new NotificationSeed("notif-08", "player-05", NotificationType.PARTNER_REQUEST,
                    "Lời mời ghép cặp mới",
                    "Tran Thi Binh muốn ghép cặp đánh đôi nam nữ với bạn.",
                    48, null, Map.of("requesterKey", "player-02", "route", "/partners/requests")),
            new NotificationSeed("notif-09", "player-03", NotificationType.MATCH_SCHEDULED,
                    "Bạn được ghi vào một trận đấu",
                    "Trận đôi tại Sân Cầu Lông Cẩm Lệ đã được ghi kết quả. Hãy xác nhận hoặc báo sai trong 72 giờ.",
                    120, 119, Map.of("matchKey", "match-06")),
            new NotificationSeed("notif-10", "player-06", NotificationType.MATCH_REMINDER,
                    "Nhắc xác nhận kết quả trận đấu",
                    "Kết quả trận đấu của bạn sẽ tự xác nhận sau 2 giờ nữa nếu không ai báo sai.",
                    74, null, Map.of("matchKey", "match-06")),
            new NotificationSeed("notif-11", "owner-01", NotificationType.BOOKING_REQUEST,
                    "Yêu cầu đặt sân mới",
                    "Có yêu cầu đặt sân CT-20260925-0006 tại Sân Cầu Lông Hải Châu đang chờ bạn duyệt.",
                    40, null, Map.of("bookingCode", "CT-20260925-0006", "route", "/owner/booking-requests")),
            new NotificationSeed("notif-12", "owner-01", NotificationType.PAYMENT_STATUS,
                    "Người chơi báo đã thanh toán",
                    "Người chơi báo đã chuyển khoản 126.000đ cho đơn CT-20260925-0006. Hãy kiểm tra tài khoản và xác nhận.",
                    24, null, Map.of("bookingCode", "CT-20260925-0006", "route", "/owner/payments")));

    @Override
    public String name() {
        return "notifications";
    }

    @Override
    @Transactional
    public void seed() {
        if (notificationRepository.count() > 0) {
            log.info("  [notifications] da co du lieu, bo qua");
            return;
        }

        for (NotificationSeed seed : NOTIFICATIONS) {
            Notification notification = new Notification();
            notification.setId(SeedIds.of("notification:" + seed.key()));
            notification.setUser(user(seed.userKey()));
            notification.setType(seed.type());
            notification.setTitle(seed.title());
            notification.setContent(seed.content());
            notification.setDataJson(seed.data());
            notification.setCreatedAt(Instant.now().minus(seed.hoursAgo(), ChronoUnit.HOURS));
            notification.setReadAt(seed.readHoursAgo() == null ? null
                    : Instant.now().minus(seed.readHoursAgo(), ChronoUnit.HOURS));
            notificationRepository.save(notification);
        }

        long unread = NOTIFICATIONS.stream().filter(n -> n.readHoursAgo() == null).count();
        log.info("  [notifications] {} thong bao, {} chua doc", NOTIFICATIONS.size(), unread);
    }

    private User user(String key) {
        return userRepository.findById(SeedIds.of("user:" + key))
                .orElseThrow(() -> new IllegalStateException("Thieu tai khoan '" + key + "'"));
    }
}
