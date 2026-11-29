package com.courtly.service.notification;

import com.courtly.domain.notification.NotificationType;
import com.courtly.domain.voucher.Voucher;
import com.courtly.domain.voucher.VoucherRepository;
import com.courtly.service.voucher.VoucherEligibilityService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * S10 - bao nguoi choi khi co voucher ho dung duoc: luc admin phat hanh (nguoi dang du dieu kien) va luc nguoi choi vua du
 * dieu kien sau mot booking hoan thanh hoac tran duoc chot. Moi voucher chi bao mot lan cho moi nguoi.
 */
@Component
@RequiredArgsConstructor
public class VoucherNotifier {

    private static final String SLOT = "eligible";

    private final NotificationService notifications;
    private final VoucherEligibilityService eligibilityService;
    private final VoucherRepository voucherRepository;
    private final JdbcTemplate jdbc;

    /** Admin vua phat hanh voucher: bao nhung nguoi choi that (khong tinh tai khoan seed) dang du dieu kien. */
    public void issued(Voucher voucher) {
        if (!isLive(voucher, Instant.now())) {
            return;
        }
        List<UUID> players = jdbc.queryForList("""
                SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id
                WHERE r.code = 'player' AND u.status = 'active' AND u.email NOT LIKE '%@bwf.example'
                """, UUID.class);
        for (UUID player : players) {
            notifyIfEligible(voucher, player);
        }
    }

    /** Dieu kien cua nguoi choi vua thay doi: bao cac voucher dang phat hanh ma ho moi du dieu kien. */
    public void checkPlayer(UUID playerId) {
        Instant now = Instant.now();
        for (Voucher voucher : voucherRepository.findAllNewestFirst()) {
            if (isLive(voucher, now)) {
                notifyIfEligible(voucher, playerId);
            }
        }
    }

    private void notifyIfEligible(Voucher voucher, UUID playerId) {
        if (!eligibilityService.unmet(voucher, eligibilityService.statsOf(playerId)).isEmpty()) {
            return;
        }
        if (!notifications.claimReminder(playerId, NotificationType.VOUCHER_AVAILABLE, voucher.getId(), SLOT)) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("voucherId", voucher.getId().toString());
        data.put("code", voucher.getCode());
        notifications.send(playerId, NotificationType.VOUCHER_AVAILABLE, "Bạn có voucher dùng được",
                "%s: giảm %s%%%s. Nhập mã %s khi đặt sân, hạn đến %s."
                        .formatted(voucher.getName(), voucher.getDiscountPercent().stripTrailingZeros().toPlainString(), cap(voucher),
                                voucher.getCode(), BookingNotifier.NotificationText.vietnamTime(voucher.getValidUntil())),
                "/uu-dai", data);
    }

    private static String cap(Voucher voucher) {
        BigDecimal max = voucher.getMaxDiscountAmount();
        return max == null ? "" : ", tối đa " + String.format(java.util.Locale.ROOT, "%,d", max.longValue()).replace(',', '.') + "đ";
    }

    private static boolean isLive(Voucher voucher, Instant now) {
        return Voucher.ACTIVE.equals(voucher.getStatus()) && !voucher.getValidFrom().isAfter(now) && voucher.getValidUntil().isAfter(now);
    }
}
