package com.courtly.api.owner.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 2.3.5 - mot quy tac gia cua san con.
 *
 * @param dayOfWeek     1 = Thu hai ... 7 = Chu nhat; null = ap dung moi ngay
 * @param effectiveFrom ngay bat dau ap dung; bo trong = hom nay
 * @param effectiveTo   ngay het ap dung (tinh ca ngay do); bo trong = khong thoi han
 */
public record PriceRuleInput(

        @Min(value = 1, message = "Thứ trong tuần từ 1 (Thứ hai) đến 7 (Chủ nhật)")
        @Max(value = 7, message = "Thứ trong tuần từ 1 (Thứ hai) đến 7 (Chủ nhật)")
        Integer dayOfWeek,

        @NotNull(message = "Vui lòng nhập giờ bắt đầu")
        @JsonFormat(pattern = "HH:mm")
        LocalTime startTime,

        @NotNull(message = "Vui lòng nhập giờ kết thúc")
        @JsonFormat(pattern = "HH:mm")
        LocalTime endTime,

        @NotNull(message = "Vui lòng nhập giá mỗi giờ")
        @DecimalMin(value = "0", message = "Giá không được âm")
        @DecimalMax(value = "10000000", message = "Giá tối đa 10.000.000đ/giờ")
        @Digits(integer = 8, fraction = 0, message = "Giá là số nguyên đồng")
        BigDecimal pricePerHour,

        LocalDate effectiveFrom,

        LocalDate effectiveTo) {
}
