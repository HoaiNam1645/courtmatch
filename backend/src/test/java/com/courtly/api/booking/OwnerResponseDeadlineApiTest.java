package com.courtly.api.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.api.owner.OwnerApiTestBase;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingRepository;
import com.courtly.domain.venue.Court;
import com.courtly.domain.venue.Venue;
import com.courtly.domain.venue.VenueOperatingHoursRepository;
import com.courtly.service.booking.OwnerResponseDeadline;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** S2 - han chu san duyet duoc tinh theo gio mo cua khi tao booking; khung gio qua gan bi tu choi ro rang. */
class OwnerResponseDeadlineApiTest extends OwnerApiTestBase {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired private BookingRepository bookingRepository;
    @Autowired private VenueOperatingHoursRepository hoursRepository;

    private Venue venue;
    private Court court;
    private String playerToken;

    @BeforeEach
    void setUp() throws Exception {
        ensureRoles();
        User owner = persistOwner("dl-owner");
        User player = persistUser("dl-player", Role.PLAYER);
        venue = persistVenue(owner, "San Han Duyet");
        court = venue.getCourts().getFirst();
        playerToken = loginAs(player);
    }

    @Test
    @DisplayName("Han duyet luu vao booking dung bang phep tinh theo gio mo cua cua san (06:00-22:00), khong phai 30 phut dong ho")
    void deadlineFollowsOpeningHours() throws Exception {
        Instant before = Instant.now();
        String id = createBooking(playerToken, court, nextMonday(), LocalTime.of(18, 0));
        Booking booking = bookingRepository.findById(UUID.fromString(id)).orElseThrow();
        Instant start = nextMonday().atTime(18, 0).atZone(VN).toInstant();

        Instant expected = OwnerResponseDeadline.compute(before, start, hoursRepository.findAllByVenueIdOrderByDayOfWeekAsc(venue.getId()))
                .orElseThrow();
        assertThat(booking.getOwnerResponseExpiresAt()).isCloseTo(expected, within(5, ChronoUnit.SECONDS));
        // Luon nam trong gio mo cua cua ngay do.
        LocalTime clock = booking.getOwnerResponseExpiresAt().atZone(VN).toLocalTime();
        assertThat(clock).isBetween(LocalTime.of(6, 0), LocalTime.of(22, 0));

        mockMvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(playerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }

    @Test
    @DisplayName("Khung gio o tuong lai nhung con duoi 15 phut: 409 BOOKING_TOO_SOON co loi tieng Viet, khong tao booking")
    void tooSoonIsRejected() throws Exception {
        Instant start = Instant.now().plus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MINUTES);
        java.time.LocalDateTime local = start.atZone(VN).toLocalDateTime();
        org.junit.jupiter.api.Assumptions.assumeTrue(local.toLocalTime().isBefore(LocalTime.of(22, 50)),
                "Bo qua khi chay sat nua dem: khung 60 phut se vat qua ngay hom sau");
        // Mo cua ca ngay de khung gio sat hien tai hop le ve gio mo cua va bang gia, chi con vuong han duyet.
        hoursRepository.findAllByVenueIdOrderByDayOfWeekAsc(venue.getId()).forEach(h -> {
            h.setOpenTime(LocalTime.MIDNIGHT);
            h.setCloseTime(LocalTime.of(23, 59));
            hoursRepository.saveAndFlush(h);
        });
        court.getPriceRules().forEach(rule -> {
            rule.setStartTime(LocalTime.MIDNIGHT);
            rule.setEndTime(LocalTime.of(23, 59));
        });
        venueRepository.saveAndFlush(venue);

        long before = bookingRepository.count();
        mockMvc.perform(post("/api/v1/bookings").header("Authorization", bearer(playerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courtId":"%s","startTime":"%s","durationMinutes":60}
                                """.formatted(court.getId(), start)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_TOO_SOON"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("quá gần")));
        assertThat(bookingRepository.count()).isEqualTo(before);

        // Lich trong: moi khung bat dau trong 15 phut toi deu khong dat duoc; khung sau 15 phut van dat duoc neu con trong.
        String body = mockMvc.perform(get("/api/v1/venues/" + venue.getId() + "/availability")
                        .param("date", local.toLocalDate().toString()).param("durationMinutes", "60"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Instant cutoff = Instant.now().plus(OwnerResponseDeadline.BEFORE_START);
        var slots = objectMapper.readTree(body).get("courts").get(0).get("slots");
        assertThat(slots).isNotEmpty();
        for (var slot : slots) {
            Instant slotStart = Instant.parse(slot.get("startAt").asText());
            if (!slotStart.isAfter(cutoff.minusSeconds(5))) {
                assertThat(slot.get("status").asText()).as("khung %s", slot.get("startTime").asText()).isNotEqualTo("available");
            }
        }
    }
}
