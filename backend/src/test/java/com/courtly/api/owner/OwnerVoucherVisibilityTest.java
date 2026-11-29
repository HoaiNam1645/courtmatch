package com.courtly.api.owner;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.payment.PaymentRepository;
import com.courtly.domain.venue.Court;
import com.courtly.domain.voucher.Voucher;
import com.courtly.domain.voucher.VoucherRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** S6 - chu san thay voucher, so nguoi choi tra va khoan Courtly bu o yeu cau, chi tiet booking va chi tiet thanh toan. */
class OwnerVoucherVisibilityTest extends OwnerApiTestBase {

    @Autowired private VoucherRepository voucherRepository;
    @Autowired private PaymentRepository paymentRepository;

    private String ownerToken;
    private String playerToken;
    private Court court;
    private Voucher voucher;

    @BeforeEach
    void setUp() throws Exception {
        ensureRoles();
        User owner = persistOwner("s6-owner");
        ownerToken = loginAs(owner);
        court = persistVenue(owner, "San S6").getCourts().getFirst();
        playerToken = loginAs(persistUser("s6-player", Role.PLAYER));
        voucher = new Voucher();
        voucher.setId(UUID.randomUUID());
        voucher.setCode("S6-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        voucher.setName("Giam 20% thu nghiem");
        voucher.setDiscountPercent(new BigDecimal("20"));
        voucher.setValidFrom(Instant.now().minus(1, ChronoUnit.DAYS));
        voucher.setValidUntil(Instant.now().plus(30, ChronoUnit.DAYS));
        voucher.setCreatedAt(Instant.now());
        voucherRepository.saveAndFlush(voucher);
    }

    private String book(String code, LocalTime time) throws Exception {
        String start = nextMonday().atTime(time).atZone(ZONE).toInstant().toString();
        String body = mockMvc.perform(post("/api/v1/bookings").header("Authorization", bearer(playerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(code == null
                                ? "{\"courtId\":\"%s\",\"startTime\":\"%s\",\"durationMinutes\":60}".formatted(court.getId(), start)
                                : "{\"courtId\":\"%s\",\"startTime\":\"%s\",\"durationMinutes\":60,\"voucherCode\":\"%s\"}".formatted(court.getId(), start, code)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }

    @Test
    @DisplayName("Booking dung voucher: yeu cau, chi tiet booking va chi tiet thanh toan cua chu san deu neu ma, so giam Courtly bu va so nguoi choi tra")
    void ownerSeesVoucherEverywhere() throws Exception {
        String id = book(voucher.getCode(), LocalTime.of(9, 0));
        // Gia 120.000d/gio, giam 20% = 24.000d, nguoi choi tra 96.000d.
        mockMvc.perform(get("/api/v1/owner/booking-requests?page=0&size=20").header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].voucher.code").value(voucher.getCode()))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].voucher.discountAmount").value(24000.0))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].voucher.playerPays").value(96000.0))
                .andExpect(jsonPath("$.content[?(@.bookingId=='" + id + "')].totalAmount").value(120000));
        mockMvc.perform(get("/api/v1/owner/bookings/" + id).header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.voucher.name").value("Giam 20% thu nghiem"))
                .andExpect(jsonPath("$.voucher.discountAmount").value(24000.0));

        mockMvc.perform(post("/api/v1/owner/booking-requests/" + id + "/accept").header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk());
        UUID paymentId = paymentRepository.findFirstByBookingIdOrderByCreatedAtDesc(UUID.fromString(id)).orElseThrow().getId();
        mockMvc.perform(get("/api/v1/owner/payments/" + paymentId).header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.amount").value(96000.0))
                .andExpect(jsonPath("$.booking.totalAmount").value(120000))
                .andExpect(jsonPath("$.booking.voucher.discountAmount").value(24000.0));
    }

    @Test
    @DisplayName("Booking khong dung voucher: khong co thong tin voucher")
    void noVoucherNoInfo() throws Exception {
        String id = book(null, LocalTime.of(11, 0));
        mockMvc.perform(get("/api/v1/owner/bookings/" + id).header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.voucher").doesNotExist());
    }
}
