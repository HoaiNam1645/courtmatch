package com.courtly.api.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * S5 - doi tac B tra loi loi moi choi cung.
 *
 * @param join   true: tham gia, false: khong tham gia
 * @param reason ly do khong tham gia (tuy chon)
 */
public record PartnerResponseRequest(
        @NotNull(message = "Hay chon tham gia hoac khong tham gia") Boolean join,
        @Size(max = 300, message = "Ly do toi da 300 ky tu") String reason) {
}
