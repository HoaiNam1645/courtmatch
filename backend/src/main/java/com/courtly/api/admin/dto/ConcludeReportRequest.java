package com.courtly.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Ket luan bao cao. {@code action} chi can khi chap nhan bao cao (warning, account_banned,
 * account_inactive, other); tu choi bao cao thi bo qua.
 */
public record ConcludeReportRequest(
        @Size(max = 30, message = "Hướng xử lý tối đa 30 ký tự") String action,
        @NotBlank(message = "Vui lòng nhập ghi chú") @Size(min = 3, max = 1000, message = "Ghi chú từ 3 đến 1000 ký tự") String note) {
}
