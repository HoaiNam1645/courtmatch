package com.courtly.api.owner.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 2.3.4 - sua mot san con: doi ten, ma, loai, mat san va trang thai.
 *
 * @param status active, maintenance hoac inactive
 */
public record UpdateCourtRequest(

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

        boolean indoor,

        @NotBlank(message = "Vui lòng chọn trạng thái sân con")
        @Pattern(regexp = "^(active|maintenance|inactive)$",
                message = "Trạng thái chỉ nhận active, maintenance hoặc inactive")
        String status) {

    /** Phan thong tin chung, dung lai quy tac kiem tra cua CourtInput. */
    public CourtInput toCourtInput() {
        return new CourtInput(name, courtCode, courtType, surfaceType, indoor);
    }
}
