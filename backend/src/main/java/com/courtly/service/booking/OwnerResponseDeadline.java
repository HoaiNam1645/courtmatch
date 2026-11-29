package com.courtly.service.booking;

import com.courtly.domain.venue.VenueOperatingHours;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * S2 - han chu san duyet yeu cau dat san.
 *
 * <p>30 phut nhung chi dem trong gio mo cua cua san (gio Viet Nam): dat luc san dong cua thi bat dau dem tu gio mo cua
 * ke tiep, nen chu san khong bi mat yeu cau vi dang ngu. Han luon ket thuc cham nhat {@link #BEFORE_START} truoc gio choi;
 * neu moc do da qua thi khong nhan dat (khung gio qua gan, khach goi san truc tiep).
 *
 * <p>Ngay chua cau hinh gio mo cua duoc coi nhu mo ca ngay de khong treo yeu cau vo han.
 */
public final class OwnerResponseDeadline {

    public static final Duration REVIEW_WINDOW = Duration.ofMinutes(30);
    public static final Duration BEFORE_START = Duration.ofMinutes(15);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Tim toi da mot tuan; san dong cua ca tuan thi dung moc truoc gio choi. */
    private static final int MAX_DAYS = 8;

    private OwnerResponseDeadline() {
    }

    /**
     * @return han duyet, hoac rong neu khung gio qua gan (moc 15 phut truoc gio choi da qua)
     */
    public static Optional<Instant> compute(Instant now, Instant playStart, Collection<VenueOperatingHours> hours) {
        Instant latest = playStart.minus(BEFORE_START);
        if (!latest.isAfter(now)) {
            return Optional.empty();
        }
        Map<Integer, VenueOperatingHours> byDay = hours.stream()
                .collect(Collectors.toMap(h -> (int) h.getDayOfWeek(), Function.identity(), (a, b) -> a));
        Instant counted = countOpenTime(now, byDay);
        return Optional.of(counted.isBefore(latest) ? counted : latest);
    }

    /** Cong {@link #REVIEW_WINDOW} chi tinh nhung khoang san dang mo cua, bat dau tu {@code now}. */
    private static Instant countOpenTime(Instant now, Map<Integer, VenueOperatingHours> byDay) {
        Duration remaining = REVIEW_WINDOW;
        ZonedDateTime cursor = now.atZone(ZONE);
        for (int day = 0; day < MAX_DAYS; day++) {
            LocalDate date = cursor.toLocalDate();
            VenueOperatingHours today = byDay.get(date.getDayOfWeek().getValue());
            ZonedDateTime open;
            ZonedDateTime close;
            if (today == null) {
                open = date.atStartOfDay(ZONE);
                close = date.plusDays(1).atStartOfDay(ZONE);
            } else if (today.isClosed()) {
                cursor = date.plusDays(1).atStartOfDay(ZONE);
                continue;
            } else {
                open = date.atTime(today.getOpenTime()).atZone(ZONE);
                close = today.getCloseTime().equals(LocalTime.MIDNIGHT)
                        ? date.plusDays(1).atStartOfDay(ZONE) : date.atTime(today.getCloseTime()).atZone(ZONE);
            }
            if (cursor.isBefore(open)) {
                cursor = open;
            }
            if (cursor.isBefore(close)) {
                Duration available = Duration.between(cursor, close);
                if (available.compareTo(remaining) >= 0) {
                    return cursor.plus(remaining).toInstant();
                }
                remaining = remaining.minus(available);
            }
            cursor = date.plusDays(1).atStartOfDay(ZONE);
        }
        // Khong tim duoc du gio mo cua trong mot tuan: de han chot truoc gio choi quyet dinh.
        return now.plus(Duration.ofDays(MAX_DAYS));
    }
}
