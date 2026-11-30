package com.courtly.api.admin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 2.3.52 - ghi nhan chu san da hoan tien truc tiep cho nguoi choi: so tien hoan va ly do bat buoc. */
public record RecordRefundRequest(
        @NotNull(message = "Số tiền hoàn là bắt buộc")
        @DecimalMin(value = "1", message = "Số tiền hoàn tối thiểu 1 đồng")
        @Digits(integer = 10, fraction = 0, message = "Số tiền phải là số nguyên đồng") BigDecimal amount,
        @NotBlank(message = "Lý do hoàn tiền là bắt buộc")
        @Size(min = 5, max = 500, message = "Lý do từ 5 đến 500 ký tự") String reason) {
}
