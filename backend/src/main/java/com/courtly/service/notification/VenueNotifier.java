package com.courtly.service.notification;

import com.courtly.domain.notification.NotificationType;
import com.courtly.domain.venue.Venue;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** S7 - vong duyet san: chu san gui duyet thi bao admin co quyen duyet; admin duyet/tu choi thi bao chu san. */
@Component
@RequiredArgsConstructor
public class VenueNotifier {

    private final NotificationService notifications;
    private final PermissionRecipients recipients;

    public void submitted(Venue venue, boolean resubmitted) {
        for (UUID admin : recipients.withPermission("venue.approve")) {
            notifications.send(admin, NotificationType.VENUE_APPROVAL, resubmitted ? "Sân gửi duyệt lại" : "Sân mới chờ duyệt",
                    "%s %s %s (%s). Hãy kiểm tra thông tin, giờ mở cửa và bảng giá rồi duyệt."
                            .formatted(venue.getOwner().getFullName(), resubmitted ? "gửi duyệt lại sân" : "thêm sân",
                                    venue.getName(), venue.getDistrict()),
                    "/admin/venues", data(venue));
        }
    }

    public void approved(Venue venue) {
        notifications.send(venue.getOwner().getId(), NotificationType.VENUE_APPROVAL, "Sân đã được duyệt",
                "%s đã được duyệt và hiển thị cho người chơi đặt sân.".formatted(venue.getName()),
                "/owner/venues/" + venue.getId(), data(venue));
    }

    public void rejected(Venue venue, String reason) {
        notifications.send(venue.getOwner().getId(), NotificationType.VENUE_APPROVAL, "Sân bị từ chối",
                "%s chưa được duyệt. Lý do: %s. Hãy chỉnh sửa theo yêu cầu rồi gửi duyệt lại.".formatted(venue.getName(), reason),
                "/owner/venues/" + venue.getId(), data(venue));
    }

    private static Map<String, Object> data(Venue venue) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("venueId", venue.getId().toString());
        return data;
    }
}
