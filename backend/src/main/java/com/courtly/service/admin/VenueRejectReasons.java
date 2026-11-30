package com.courtly.service.admin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Danh muc ly do quan tri vien tu choi san (2.3.35).
 *
 * <p>Frontend lay danh sach nay qua API, khong khai bao cung. Ly do "other" bat buoc kem ghi chu.
 */
public final class VenueRejectReasons {

    public static final String OTHER = "other";

    /** ma -> nhan hien thi cho chu san. */
    public static final Map<String, String> LABELS = labels();

    private VenueRejectReasons() {
    }

    private static Map<String, String> labels() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("incomplete_info", "Thông tin sân chưa đầy đủ");
        map.put("invalid_location", "Địa chỉ hoặc toạ độ không chính xác");
        map.put("duplicate_venue", "Sân bị trùng với sân đã có trên hệ thống");
        map.put("inappropriate_content", "Nội dung hoặc hình ảnh không phù hợp");
        map.put("invalid_pricing", "Bảng giá hoặc giờ hoạt động không hợp lệ");
        map.put(OTHER, "Lý do khác");
        return Collections.unmodifiableMap(map);
    }
}
