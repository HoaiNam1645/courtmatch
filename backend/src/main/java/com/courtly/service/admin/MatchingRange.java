package com.courtly.service.admin;

import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/** Khoang ngay (gio Viet Nam, tinh ca ngay cuoi) dung cho cac bao cao ghep cap quan tri. */
record MatchingRange(LocalDate from, LocalDate to) {

    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int DEFAULT_DAYS = 30;
    static final int MAX_DAYS = 366;

    static MatchingRange of(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(ZONE) : to;
        LocalDate start = from == null ? end.minusDays(DEFAULT_DAYS - 1L) : from;
        if (end.isBefore(start)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.",
                    Map.of("to", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu"));
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Chỉ xem tối đa " + MAX_DAYS + " ngày mỗi lần.",
                    Map.of("to", "Khoảng thời gian tối đa " + MAX_DAYS + " ngay"));
        }
        return new MatchingRange(start, end);
    }

    Instant fromInstant() {
        return from.atStartOfDay(ZONE).toInstant();
    }

    /** Dau khoang mo: ngay sau ngay cuoi. */
    Instant toInstant() {
        return to.plusDays(1).atStartOfDay(ZONE).toInstant();
    }

    /** Nguon cham diem hop le: null (tat ca), ai hoac baseline. */
    static String source(String source) {
        if (source == null || source.isBlank()) return null;
        if (source.equals("ai") || source.equals("baseline")) return source;
        throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Nguồn chấm điểm không hợp lệ.",
                Map.of("source", "Chỉ nhận ai hoặc baseline"));
    }
}
