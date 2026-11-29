package com.courtly.service.review;

import java.util.LinkedHashMap;
import java.util.Map;

/** S8 - danh muc ly do nguoi choi bao cao nguoi choi khac va bao cao danh gia doi tac (dung chung cho man admin). */
public final class PlayerReportReasons {

    public static final String OTHER = "other";

    public static final Map<String, String> USER = ordered(
            "abuse", "Xúc phạm, lăng mạ",
            "cheating", "Gian lận kết quả trận",
            "no_show", "Hẹn chơi nhưng không đến",
            "harassment", "Quấy rối",
            OTHER, "Lý do khác");

    public static final Map<String, String> PARTNER_REVIEW = ordered(
            "false_information", "Sai sự thật",
            "abuse", "Xúc phạm, lăng mạ",
            "spam", "Spam, quảng cáo",
            OTHER, "Lý do khác");

    private PlayerReportReasons() {
    }

    public static String label(String targetType, String code) {
        Map<String, String> catalog = "partner_review".equals(targetType) ? PARTNER_REVIEW : USER;
        return catalog.getOrDefault(code, code);
    }

    private static Map<String, String> ordered(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return java.util.Collections.unmodifiableMap(map);
    }
}
