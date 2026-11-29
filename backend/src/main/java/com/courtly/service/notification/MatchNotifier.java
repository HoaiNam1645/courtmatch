package com.courtly.service.notification;

import com.courtly.common.enums.MatchType;
import com.courtly.domain.account.User;
import com.courtly.domain.match.Match;
import com.courtly.domain.match.MatchPlayer;
import com.courtly.domain.notification.NotificationType;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Thong bao ve tran dau (2.3.58): duoc ghi vao tran, ket qua can xac nhan, tran bi huy.
 * Chi bao cho cac nguoi choi khac, khong bao cho nguoi vua thuc hien. Goi ben trong transaction cua nghiep vu.
 */
@Component
@RequiredArgsConstructor
public class MatchNotifier {

    private final NotificationService notifications;
    private final com.courtly.domain.match.PlayerRatingHistoryRepository ratingHistoryRepository;

    /** Nguoi tao ghi nhan mot tran: bao cho nhung nguoi con lai trong tran. */
    public void created(Match match, User actor) {
        forEachOther(match, actor, player -> notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED,
                "Bạn được ghi vào một trận đấu",
                "%s ghi nhận bạn tham gia trận %s %s. Sau khi có tỉ số, bạn sẽ được nhắc xác nhận kết quả."
                        .formatted(actor.getFullName(), typeLabel(match.getMatchType()), where(match)),
                "/matches/" + match.getId(), data(match)));
    }

    /** Nguoi tao nhap ket qua: cac nguoi choi khac can xac nhan hoac bao sai. */
    public void resultRecorded(Match match, User actor) {
        forEachOther(match, actor, player -> notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED,
                "Kết quả trận đấu cần bạn xác nhận",
                "%s đã nhập kết quả trận %s %s. Hãy xác nhận nếu đúng hoặc báo sai nếu có nhầm lẫn."
                        .formatted(actor.getFullName(), typeLabel(match.getMatchType()), where(match)),
                "/matches/" + match.getId(), data(match)));
    }

    /** Tran bi huy: bao cho nhung nguoi con lai. */
    public void cancelled(Match match, User actor) {
        forEachOther(match, actor, player -> notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED,
                "Trận đấu đã bị hủy",
                "%s đã hủy trận %s %s, trận này không còn được tính vào thành tích."
                        .formatted(actor.getFullName(), typeLabel(match.getMatchType()), where(match)),
                "/matches", data(match)));
    }

    /** S9 - mot nguoi bao khong tham gia tran: tran huy, bao nhung nguoi con lai. */
    public void withdrawn(Match match, User actor) {
        forEachOther(match, actor, player -> notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED,
                "Người chơi không tham gia trận",
                "%s cho biết không tham gia trận %s %s nên trận đã hủy và không tính vào thành tích."
                        .formatted(actor.getFullName(), typeLabel(match.getMatchType()), where(match)),
                "/matches", data(match)));
    }

    /** S7 - mot nguoi bao sai ket qua: bao nguoi tao tran (va nguoi con lai) kem ly do de sua ty so. */
    public void disputed(Match match, User actor, String reason) {
        forEachOther(match, actor, player -> notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED,
                "Kết quả trận bị báo sai",
                "%s báo kết quả trận %s %s chưa đúng. Lý do: %s. Người tạo trận hãy sửa tỷ số; sau 7 ngày chưa giải quyết thì trận tự hủy."
                        .formatted(actor.getFullName(), typeLabel(match.getMatchType()), where(match), reason),
                "/matches/" + match.getId(), data(match)));
    }

    /** S7 - ket qua duoc chot (moi doi xac nhan hoac tu xac nhan): bao moi nguoi trong tran kem thay doi Elo cua chinh ho. */
    public void confirmed(Match match, boolean auto) {
        java.util.Map<java.util.UUID, java.math.BigDecimal> changes = new java.util.HashMap<>();
        ratingHistoryRepository.findByMatchId(match.getId())
                .forEach(history -> changes.put(history.getUser().getId(), history.getChangeAmount()));
        for (MatchPlayer player : match.getPlayers()) {
            java.math.BigDecimal change = changes.get(player.getUser().getId());
            String elo = change == null ? " Trận này không tính Elo."
                    : " Elo của bạn " + (change.signum() >= 0 ? "+" : "") + change.stripTrailingZeros().toPlainString() + ".";
            notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED, "Kết quả trận đã được chốt",
                    "%s trận %s %s.%s".formatted(auto ? "Hệ thống tự xác nhận sau 72 giờ kết quả" : "Đã chốt kết quả",
                            typeLabel(match.getMatchType()), where(match), elo),
                    "/matches/" + match.getId(), data(match));
        }
    }

    /** S7 - tran bi bao sai qua 7 ngay khong giai quyet nen tu huy: bao moi nguoi trong tran. */
    public void expiredDispute(Match match) {
        for (MatchPlayer player : match.getPlayers()) {
            notifications.send(player.getUser().getId(), NotificationType.MATCH_SCHEDULED, "Trận đấu đã tự hủy",
                    "Trận %s %s bị báo sai và không được giải quyết trong 7 ngày nên đã tự hủy, không tính vào thành tích."
                            .formatted(typeLabel(match.getMatchType()), where(match)),
                    "/matches/" + match.getId(), data(match));
        }
    }

    private void forEachOther(Match match, User actor, java.util.function.Consumer<MatchPlayer> action) {
        for (MatchPlayer player : match.getPlayers()) {
            if (!player.getUser().getId().equals(actor.getId())) {
                action.accept(player);
            }
        }
    }

    private static Map<String, Object> data(Match match) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("matchId", match.getId().toString());
        return data;
    }

    private static String typeLabel(MatchType type) {
        return switch (type) {
            case SINGLE -> "đơn";
            case DOUBLE -> "đôi";
            case MIXED_DOUBLE -> "đôi nam nữ";
        };
    }

    private static String where(Match match) {
        String place = match.getVenue() == null ? "" : "tại " + match.getVenue().getName() + " ";
        String when = match.getScheduledAt() == null ? "" : "lúc " + BookingNotifier.NotificationText.vietnamTime(match.getScheduledAt());
        String text = (place + when).trim();
        return text.isEmpty() ? "" : "(" + text + ")";
    }
}
