package com.courtly.service.notification;

import com.courtly.common.enums.ReportStatus;
import com.courtly.common.enums.ReportTargetType;
import com.courtly.domain.notification.NotificationType;
import com.courtly.domain.review.Report;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** S8 - bao cao cua nguoi choi: bao quan tri vien co quyen xu ly khi co bao cao moi, bao nguoi bao cao khi co ket luan. */
@Component
@RequiredArgsConstructor
public class ReportNotifier {

    private final NotificationService notifications;
    private final PermissionRecipients recipients;

    public void created(Report report, String reporterName, String targetName, String reasonLabel) {
        boolean review = report.getTargetType() == ReportTargetType.PARTNER_REVIEW;
        for (UUID admin : recipients.withPermission("report.handle")) {
            notifications.send(admin, NotificationType.REPORT_UPDATE, review ? "Báo cáo đánh giá đối tác mới" : "Báo cáo người chơi mới",
                    "%s báo cáo %s. Lý do: %s.".formatted(reporterName, targetName, reasonLabel),
                    review ? "/admin/review-reports" : "/admin/user-reports", data(report));
        }
    }

    /** Ket luan cua quan tri vien, gui cho nguoi bao cao (khong lo thong tin xu ly noi bo ngoai ket qua). */
    public void concluded(Report report) {
        if (report.getTargetType() != ReportTargetType.USER && report.getTargetType() != ReportTargetType.PARTNER_REVIEW) {
            return;
        }
        boolean accepted = report.getStatus() == ReportStatus.RESOLVED;
        String what = report.getTargetType() == ReportTargetType.PARTNER_REVIEW ? "đánh giá đối tác" : "người chơi";
        notifications.send(report.getReporter().getId(), NotificationType.REPORT_UPDATE, "Báo cáo của bạn đã có kết luận",
                accepted
                        ? "Quản trị viên đã xử lý báo cáo %s của bạn. Cảm ơn bạn đã giúp cộng đồng tốt hơn.".formatted(what)
                        : "Quản trị viên đã xem xét báo cáo %s của bạn và không thấy vi phạm.".formatted(what),
                "/notifications", data(report));
    }

    private static Map<String, Object> data(Report report) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reportId", report.getId().toString());
        return data;
    }
}
