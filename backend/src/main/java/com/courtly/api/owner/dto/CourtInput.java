package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Mot san con khi them san moi (2.3.3) hoac them san con (2.3.4).
 *
 * @param courtType   standard hoac vip (xem VenueCatalog)
 * @param surfaceType vinyl, wood, concrete hoac de trong
 */
public record CourtInput(

        @NotBlank(message = "Vui lòng nhập tên sân con")
        @Size(max = 100, message = "Tên sân con tối đa 100 ký tự")
        String name,

        @NotBlank(message = "Vui lòng nhập mã sân con")
        @Pattern(regexp = "^[A-Za-z0-9_-]{1,20}$",
                message = "Mã sân con gồm 1-20 ký tự chữ, số, gạch ngang hoặc gạch dưới")
        String courtCode,

        @NotBlank(message = "Vui lòng chọn loại sân")
        String courtType,

        String surfaceType,

        boolean indoor) {

    public CourtInput {
        name = name == null ? null : name.trim();
        courtCode = courtCode == null ? null : courtCode.trim().toUpperCase(java.util.Locale.ROOT);
        surfaceType = surfaceType == null || surfaceType.isBlank() ? null : surfaceType.trim();
    }
}
