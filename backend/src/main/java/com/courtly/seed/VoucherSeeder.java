package com.courtly.seed;

import com.courtly.domain.voucher.Voucher;
import com.courtly.domain.voucher.VoucherRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * S10 - voucher mau de man uu dai va checkout co du lieu that: mot voucher ai cung dung duoc, mot voucher can choi deu
 * (so tran co booking) va mot voucher cho nguoi choi gioi (Elo va so tuan hoat dong). So lieu la hang so viet san.
 */
@Slf4j
@Component
@Order(12)
@RequiredArgsConstructor
public class VoucherSeeder implements Seeder {

    private final VoucherRepository voucherRepository;

    private record VoucherSeed(String code, String name, String description, int percent, Integer cap, Integer limit,
                               BigDecimal minElo, Integer minBookingMatches, Integer minActiveWeeks) {
    }

    private static final List<VoucherSeed> VOUCHERS = List.of(
            new VoucherSeed("CHAOBAN10", "Chào bạn mới", "Giảm 10% cho lần đặt sân bất kỳ.", 10, 20_000, 500, null, null, null),
            new VoucherSeed("CHAMCHI15", "Chơi đều tay", "Giảm 15% khi bạn đã chơi ít nhất 3 trận có đặt sân.", 15, 30_000, 300, null, 3, null),
            new VoucherSeed("CAOTHU20", "Cao thủ Courtly", "Giảm 20% cho người chơi Elo từ 1.300 và hoạt động 4 tuần.", 20, 50_000, 100,
                    new BigDecimal("1300"), null, 4));

    @Override
    public String name() {
        return "vouchers";
    }

    @Override
    @Transactional
    public void seed() {
        if (voucherRepository.count() > 0) {
            log.info("Bo qua seed voucher: da co du lieu");
            return;
        }
        Instant now = Instant.now();
        for (VoucherSeed seed : VOUCHERS) {
            Voucher voucher = new Voucher();
            voucher.setId(SeedIds.of("voucher-" + seed.code()));
            voucher.setCode(seed.code());
            voucher.setName(seed.name());
            voucher.setDescription(seed.description());
            voucher.setDiscountPercent(BigDecimal.valueOf(seed.percent()));
            voucher.setMaxDiscountAmount(seed.cap() == null ? null : BigDecimal.valueOf(seed.cap()));
            voucher.setTotalLimit(seed.limit());
            voucher.setMinElo(seed.minElo());
            voucher.setMinBookingMatches(seed.minBookingMatches());
            voucher.setMinActiveWeeks(seed.minActiveWeeks());
            voucher.setValidFrom(now.minus(1, ChronoUnit.DAYS));
            voucher.setValidUntil(now.plus(180, ChronoUnit.DAYS));
            voucher.setCreatedAt(now);
            voucherRepository.save(voucher);
        }
        log.info("Da seed {} voucher", VOUCHERS.size());
    }
}
