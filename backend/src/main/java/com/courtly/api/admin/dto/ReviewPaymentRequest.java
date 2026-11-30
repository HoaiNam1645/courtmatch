package com.courtly.api.admin.dto;

import jakarta.validation.constraints.Size;

/** 2.3.47 - ghi chu khi xac nhan (khong bat buoc). */
public record ReviewPaymentRequest(@Size(max = 500, message = "Ghi chú tối đa 500 ký tự") String note) {
}
