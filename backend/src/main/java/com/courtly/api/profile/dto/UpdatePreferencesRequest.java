package com.courtly.api.profile.dto;

import com.courtly.common.enums.DominantHand;
import com.courtly.common.enums.PlayType;
import com.courtly.common.enums.PlayingStyle;
import com.courtly.common.enums.SkillLevel;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Thiet lap choi (2.1.8, 2.1.9, 2.1.10, 2.1.11, 2.1.12) - man hinh /profile/preferences.
 *
 * <p>Man hinh nay chi co mot nut "Luu thiet lap" nen API nhan tron mot lan.
 * {@code availability} va {@code preferredLocations} duoc ghi de toan bo danh sach,
 * khong phai cap nhat tung dong.
 */
public record UpdatePreferencesRequest(

        SkillLevel skillLevel,

        DominantHand dominantHand,

        PlayingStyle playingStyle,

        PlayType preferredPlayType,

        @Valid
        @Size(max = 7, message = "Tối đa 7 khung giờ, mỗi thứ một khung")
        List<AvailabilitySlotDto> availability,

        @Valid
        @Size(max = 10, message = "Tối đa 10 địa điểm ưu tiên")
        List<PreferredLocationDto> preferredLocations) {

    public UpdatePreferencesRequest {
        availability = availability == null ? List.of() : List.copyOf(availability);
        preferredLocations = preferredLocations == null ? List.of() : List.copyOf(preferredLocations);
    }

    @JsonIgnore
    @AssertTrue(message = "Mỗi thứ trong tuần chỉ được khai báo một khung giờ")
    public boolean isDayOfWeekUnique() {
        Set<Short> seen = new HashSet<>();
        return availability.stream()
                .map(AvailabilitySlotDto::dayOfWeek)
                .filter(day -> day != null)
                .allMatch(seen::add);
    }

    @JsonIgnore
    @AssertTrue(message = "Chỉ được chọn một địa điểm mặc định")
    public boolean isDefaultLocationUnique() {
        return preferredLocations.stream().filter(PreferredLocationDto::isDefault).count() <= 1;
    }
}
