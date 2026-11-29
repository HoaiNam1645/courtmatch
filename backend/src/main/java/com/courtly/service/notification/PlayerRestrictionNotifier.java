package com.courtly.service.notification;

import com.courtly.domain.account.User;
import com.courtly.domain.notification.NotificationType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * S7 - nguoi choi bi khoa/ngung khi con booking dang xu ly: bao chu san tung san lien quan, liet ke ma booking.
 * Booking khong tu huy (2.3.31); chu san can biet vi nguoi choi khong dang nhap de thanh toan hay trao doi duoc nua.
 */
@Component
@RequiredArgsConstructor
public class PlayerRestrictionNotifier {

    private final JdbcTemplate jdbc;
    private final NotificationService notifications;

    public void playerRestricted(User player, boolean banned) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT v.owner_id, string_agg(b.booking_code, ', ' ORDER BY b.booking_code) AS codes, count(*) AS total
                FROM bookings b JOIN venues v ON v.id = b.venue_id
                WHERE b.user_id = ? AND b.status IN ('pending_owner_confirmation', 'awaiting_payment', 'confirmed')
                  AND EXISTS (SELECT 1 FROM booking_items i WHERE i.booking_id = b.id AND i.start_time > now())
                GROUP BY v.owner_id
                """, player.getId());
        for (Map<String, Object> row : rows) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("playerId", player.getId().toString());
            notifications.send((UUID) row.get("owner_id"), NotificationType.PLAYER_RESTRICTED,
                    banned ? "Người chơi có booking tại sân bị khóa" : "Người chơi có booking tại sân tạm ngừng tài khoản",
                    "%s vừa bị %s tài khoản và không đăng nhập được. Booking đang xử lý: %s. Booking không tự hủy; hãy liên hệ người chơi hoặc từ chối yêu cầu chưa duyệt."
                            .formatted(player.getFullName(), banned ? "khóa" : "tạm ngừng", row.get("codes")),
                    "/owner/bookings", data);
        }
    }
}
