package com.courtly.service.owner;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Danh muc ly do chu san tu choi yeu cau dat san (2.3.14).
 *
 * <p>Frontend lay danh sach nay qua API, khong khai bao cung. Ly do "other" bat buoc kem ghi chu.
 */
public final class RejectReasons {

    public static final String OTHER = "other";

    /** ma -> nhan hien thi cho nguoi choi va chu san. */
    public static final Map<String, String> LABELS = labels();

    private RejectReasons() {
    }

    private static Map<String, String> labels() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("slot_unavailable", "Khung giờ này sân không thể phục vụ");
        map.put("maintenance", "Sân đang bảo trì hoặc sửa chữa");
        map.put("private_event", "Sân đang phục vụ sự kiện hoặc giải đấu");
        map.put("schedule_conflict", "Đã có lịch khác đã thoả thuận trước");
        map.put(OTHER, "Lý do khác");
        return java.util.Collections.unmodifiableMap(map);
    }
}
