package com.courtly.api.doubleteam.dto;

import com.courtly.common.enums.DoubleTeamType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Chon ba nguoi choi con lai de lap doi doi cung nguoi dang nhap (2.3.63). */
public record DoubleTeamRequest(
        @NotNull(message = "Hãy chọn loại đội") DoubleTeamType matchType,
        @NotNull(message = "Hãy chọn đủ ba người chơi")
        @Size(min = 3, max = 3, message = "Hãy chọn đúng ba người chơi") List<@NotNull UUID> playerIds) {
}
