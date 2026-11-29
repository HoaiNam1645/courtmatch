package com.courtly.service.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.courtly.domain.venue.VenueOperatingHours;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** S2 - han chu san duyet: 30 phut tinh trong gio mo cua, ket thuc cham nhat 15 phut truoc gio choi. */
class OwnerResponseDeadlineTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    /** 2026-11-30 la thu Hai. */
    private static Instant vn(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute).atZone(VN).toInstant();
    }

    private static VenueOperatingHours hours(int dayOfWeek, String open, String close, boolean closed) {
        VenueOperatingHours item = new VenueOperatingHours();
        item.setDayOfWeek((short) dayOfWeek);
        item.setOpenTime(LocalTime.parse(open));
        item.setCloseTime(LocalTime.parse(close));
        item.setClosed(closed);
        return item;
    }

    /** Mo 05:00-23:00 moi ngay; ngay trong {@code closedDays} nghi. */
    private static List<VenueOperatingHours> everyDay(String open, String close, int... closedDays) {
        List<VenueOperatingHours> result = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            int current = day;
            boolean closed = java.util.Arrays.stream(closedDays).anyMatch(d -> d == current);
            result.add(hours(day, open, close, closed));
        }
        return result;
    }

    @Test
    @DisplayName("Dang mo cua va gio choi con xa: han = 30 phut sau")
    void openNow() {
        assertThat(OwnerResponseDeadline.compute(vn(30, 10, 0), vn(30, 18, 0), everyDay("05:00", "23:00")))
                .contains(vn(30, 10, 30));
    }

    @Test
    @DisplayName("Con 10 phut nua dong cua: dem 10 phut hom nay, 20 phut tu gio mo cua sang hom sau")
    void spansClosing() {
        assertThat(OwnerResponseDeadline.compute(vn(30, 22, 50), vn(1, 9, 0).plusSeconds(86400L * 30), everyDay("05:00", "23:00")))
                .contains(vn(30, 22, 50).plusSeconds(10 * 60 + (6 * 60 + 20) * 60));
    }

    @Test
    @DisplayName("Dat luc san dong cua (23:30): han = 05:30 sang hom sau")
    void placedWhileClosed() {
        assertThat(OwnerResponseDeadline.compute(vn(30, 23, 30), vn(30, 23, 30).plusSeconds(86400 * 2), everyDay("05:00", "23:00")))
                .contains(vn(30, 23, 30).plusSeconds(6 * 3600));
    }

    @Test
    @DisplayName("Dat som truoc gio mo cua (03:00): han = 05:30 cung ngay")
    void placedBeforeOpening() {
        assertThat(OwnerResponseDeadline.compute(vn(30, 3, 0), vn(30, 18, 0), everyDay("05:00", "23:00")))
                .contains(vn(30, 5, 30));
    }

    @Test
    @DisplayName("Ngay mai san nghi: bo qua ngay nghi, dem tiep sang ngay mo cua ke tiep")
    void skipsClosedDay() {
        // Thu Hai 30/11 luc 22:45: con 15 phut; thu Ba nghi; thu Tu 02/12 mo 05:00 -> 05:15.
        Instant now = vn(30, 22, 45);
        Instant expected = now.plusSeconds(15 * 60 + (24 + 6) * 3600 + 15 * 60);
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(86400 * 4), everyDay("05:00", "23:00", 2)))
                .contains(expected);
    }

    @Test
    @DisplayName("Gio choi con 20 phut: han bi cat ve 15 phut truoc gio choi (con 5 phut)")
    void cappedBeforeStart() {
        Instant now = vn(30, 10, 0);
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(20 * 60), everyDay("05:00", "23:00")))
                .contains(now.plusSeconds(5 * 60));
    }

    @Test
    @DisplayName("Dat luc dem cho san sang som: han bi cat ve 15 phut truoc gio choi du gio mo cua chua du 30 phut")
    void nightBookingForEarlyMorning() {
        // 23:30 dat san luc 05:30 sang mai: moc 05:15 truoc moc dem gio mo cua (05:30).
        Instant now = vn(30, 23, 30);
        Instant start = now.plusSeconds(6 * 3600);
        assertThat(OwnerResponseDeadline.compute(now, start, everyDay("05:00", "23:00"))).contains(start.minusSeconds(15 * 60));
    }

    @Test
    @DisplayName("Gio choi con 15 phut hoac it hon: khong nhan dat")
    void tooSoon() {
        Instant now = vn(30, 10, 0);
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(15 * 60), everyDay("05:00", "23:00"))).isEmpty();
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(5 * 60), everyDay("05:00", "23:00"))).isEqualTo(Optional.empty());
    }

    @Test
    @DisplayName("San chua cau hinh gio mo cua: dem nhu mo ca ngay")
    void noHoursConfigured() {
        Instant now = vn(30, 23, 50);
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(86400), List.of())).contains(now.plusSeconds(30 * 60));
    }

    @Test
    @DisplayName("San dong cua luc 00:00 (het ngay): 23:50 con 10 phut hom nay roi sang gio mo cua hom sau")
    void closesAtMidnight() {
        Instant now = vn(30, 23, 50);
        assertThat(OwnerResponseDeadline.compute(now, now.plusSeconds(86400 * 2), everyDay("06:00", "00:00")))
                .contains(now.plusSeconds(10 * 60 + 6 * 3600 + 20 * 60));
    }

    @Test
    @DisplayName("San nghi ca tuan: han chi con la moc 15 phut truoc gio choi")
    void closedAllWeek() {
        Instant now = vn(30, 10, 0);
        Instant start = now.plusSeconds(86400 * 3);
        assertThat(OwnerResponseDeadline.compute(now, start, everyDay("05:00", "23:00", 1, 2, 3, 4, 5, 6, 7)))
                .contains(start.minusSeconds(15 * 60));
    }
}
