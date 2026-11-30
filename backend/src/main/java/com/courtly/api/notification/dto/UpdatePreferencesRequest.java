package com.courtly.api.notification.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 2.3.62 - cap nhat tuy chon nhan thong bao theo tung loai. */
public record UpdatePreferencesRequest(
        @NotEmpty(message = "Cần ít nhất một tuỳ chọn") @Size(max = 40, message = "Tối đa 40 tuỳ chọn") List<@Valid Item> preferences) {

    public record Item(
            @NotBlank(message = "Loại thông báo là bắt buộc") String type,
            @NotNull(message = "Kênh trong ứng dụng là bắt buộc") Boolean inAppEnabled,
            @NotNull(message = "Kênh email là bắt buộc") Boolean emailEnabled) {
    }
}
