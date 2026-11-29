package com.courtly.service.notification;

import com.courtly.domain.notification.NotificationType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** S7 - cong no hoa hong: chu san bao da tra thi bao admin co quyen xu ly; admin chot ky thi bao chu san. */
@Component
@RequiredArgsConstructor
public class CommissionNotifier {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NotificationService notifications;
    private final PermissionRecipients recipients;

    public void ownerReported(UUID reportId, String ownerName, BigDecimal amount, String reference) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reportId", reportId.toString());
        for (UUID admin : recipients.withPermission("finance.commission.manage")) {
            notifications.send(admin, NotificationType.COMMISSION_UPDATE, "Chủ sân báo đã thanh toán công nợ",
                    "%s báo đã chuyển %s (mã tham chiếu %s). Hãy đối chiếu và xác nhận.".formatted(ownerName, money(amount), reference),
                    "/admin/commission-payments", data);
        }
    }

    public void settlementCreated(UUID ownerId, UUID settlementId, LocalDate from, LocalDate to, BigDecimal amountDue, int bookings) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("settlementId", settlementId.toString());
        notifications.send(ownerId, NotificationType.COMMISSION_UPDATE, "Đã chốt kỳ công nợ hoa hồng",
                "Kỳ %s - %s gồm %d booking, số phải trả %s. Xem chi tiết và thanh toán ở mục Tài chính."
                        .formatted(DAY.format(from), DAY.format(to), bookings, money(amountDue)),
                "/owner/finance", data);
    }

    private static String money(BigDecimal amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount.longValue()).replace(',', '.') + "đ";
    }
}
