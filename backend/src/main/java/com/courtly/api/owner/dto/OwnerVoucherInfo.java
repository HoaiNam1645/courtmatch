package com.courtly.api.owner.dto;

import java.math.BigDecimal;

/**
 * S6 - booking dung voucher: chu san can biet nguoi choi tra it hon gia san va Courtly bu phan giam.
 *
 * @param code               ma voucher
 * @param name               ten voucher
 * @param discountAmount     so tien giam, Courtly bu cho chu san (tru vao cong no hoa hong)
 * @param playerPays         so nguoi choi tra truc tiep cho chu san
 */
public record OwnerVoucherInfo(String code, String name, BigDecimal discountAmount, BigDecimal playerPays) {

    public static OwnerVoucherInfo of(com.courtly.domain.booking.Booking booking) {
        if (booking.getVoucher() == null || booking.getDiscountAmount() == null || booking.getDiscountAmount().signum() <= 0) {
            return null;
        }
        return new OwnerVoucherInfo(booking.getVoucher().getCode(), booking.getVoucher().getName(),
                booking.getDiscountAmount(), booking.getPayableAmount());
    }
}
