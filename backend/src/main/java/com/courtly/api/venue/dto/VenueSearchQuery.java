package com.courtly.api.venue.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Tham so tim kiem san.
 *
 * @param q          tu khoa tim theo ten, quan hoac dia chi (2.1.13)
 * @param district   loc theo khu vuc (2.1.19)
 * @param lat        vi do cua nguoi dung; co toa do thi ket qua sap theo khoang cach (2.1.14)
 * @param radiusKm   ban kinh tim kiem, chi co tac dung khi co lat/lng (2.1.20)
 * @param maxPricePerHour gia moi gio toi da (2.1.21)
 * @param availableOnly   chi hien san hom nay con khung gio trong (2.1.22)
 * @param size       gioi han 100 theo quy tac chung cua API
 */
public record VenueSearchQuery(

        @Size(max = 150, message = "Từ khóa tối đa 150 ký tự")
        String q,

        @Size(max = 100, message = "Tên khu vực tối đa 100 ký tự")
        String district,

        @DecimalMin(value = "-90.0", message = "Vĩ độ không hợp lệ")
        @DecimalMax(value = "90.0", message = "Vĩ độ không hợp lệ")
        Double lat,

        @DecimalMin(value = "-180.0", message = "Kinh độ không hợp lệ")
        @DecimalMax(value = "180.0", message = "Kinh độ không hợp lệ")
        Double lng,

        @DecimalMin(value = "0.1", message = "Bán kính từ 0.1 đến 50 km")
        @DecimalMax(value = "50", message = "Bán kính từ 0.1 đến 50 km")
        Double radiusKm,

        @DecimalMin(value = "0", message = "Giá không được âm")
        BigDecimal maxPricePerHour,

        @DecimalMin(value = "0", message = "Điểm đánh giá từ 0 đến 5")
        @DecimalMax(value = "5", message = "Điểm đánh giá từ 0 đến 5")
        BigDecimal minRating,

        /** 2.1.22 - chi hien san hom nay con khung gio trong. */
        Boolean availableOnly,

        @Min(value = 0, message = "Số trang bắt đầu từ 0")
        Integer page,

        @Min(value = 1, message = "Kích thước trang từ 1 đến 100")
        @Max(value = 100, message = "Kích thước trang từ 1 đến 100")
        Integer size) {

    private static final int DEFAULT_SIZE = 20;
    private static final double DEFAULT_RADIUS_KM = 5;

    public VenueSearchQuery {
        q = trimToNull(q);
        district = trimToNull(district);
    }

    @JsonIgnore
    @AssertTrue(message = "Phải gửi cả lat và lng, hoặc không gửi trường nào")
    public boolean isCoordinatePairComplete() {
        return (lat == null) == (lng == null);
    }

    public int pageNumber() {
        return page == null ? 0 : page;
    }

    public int pageSize() {
        return size == null ? DEFAULT_SIZE : size;
    }

    /** Chi co y nghia khi da co toa do; mac dinh 5 km giong chip "Gan toi" o giao dien. */
    public double radiusMetres() {
        return (radiusKm == null ? DEFAULT_RADIUS_KM : radiusKm) * 1000;
    }

    /** Boc tu khoa thanh dang ILIKE. Tra null khi khong tim theo tu khoa. */
    public String keywordPattern() {
        return q == null ? null : "%" + q + "%";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
