package com.courtly.service.matching;

import com.courtly.api.partner.dto.PartnerConnectionResponse;
import com.courtly.common.PageResponse;
import com.courtly.common.enums.ConnectionStatus;
import com.courtly.common.enums.UserStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.PlayerProfile;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.matching.PlayerConnection;
import com.courtly.domain.matching.PlayerConnectionRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Truy van danh sach doi tac da ket noi (2.2.36). */
@Service
@RequiredArgsConstructor
public class PartnerConnectionService {

    private final UserRepository userRepository;
    private final PlayerConnectionRepository connectionRepository;
    private final com.courtly.service.notification.PartnerNotifier partnerNotifier;

    @Transactional(readOnly = true)
    public PageResponse<PartnerConnectionResponse> listActive(UUID userId, int page, int size) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        if (user.getStatus() != UserStatus.ACTIVE || !userRepository.hasPlayerRole(userId)) {
            throw ApiException.forbidden(ErrorCode.FORBIDDEN,
                    "Tài khoản của bạn không thể xem danh sách đối tác.");
        }
        Page<PlayerConnection> connections = connectionRepository.findByUserAndStatus(
                userId, ConnectionStatus.ACTIVE, PageRequest.of(page, size));
        return PageResponse.from(connections, connections.getContent().stream()
                .map(PartnerConnectionService::toResponse)
                .toList());
    }

    /**
     * Gop y #2/#3 - huy ket noi doi tac ca hai chieu, bat buoc ly do; nguoi con lai duoc bao kem ly do.
     * Hai nguoi lai thay nhau trong tim doi tac va co the ghep cap lai (ket noi cu duoc bat lai khi chap nhan).
     */
    @Transactional
    public void remove(UUID userId, UUID partnerId, String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.length() < 5 || trimmed.length() > 300) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Vui lòng nhập lý do hủy kết nối (5 đến 300 ký tự).",
                    java.util.Map.of("reason", "Lý do từ 5 đến 300 ký tự"));
        }
        PlayerConnection forward = connectionRepository.findByUserIdAndPartnerId(userId, partnerId)
                .filter(connection -> connection.getStatus() == ConnectionStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy kết nối đối tác này."));
        java.time.Instant now = java.time.Instant.now();
        User remover = forward.getUser();
        User other = forward.getPartner();
        java.util.List<PlayerConnection> both = new java.util.ArrayList<>(java.util.List.of(forward));
        connectionRepository.findByUserIdAndPartnerId(partnerId, userId).ifPresent(both::add);
        for (PlayerConnection connection : both) {
            connection.setStatus(ConnectionStatus.REMOVED);
            connection.setRemovedAt(now);
            connection.setRemovedBy(remover);
            connection.setRemovalReason(trimmed);
        }
        connectionRepository.saveAllAndFlush(both);
        partnerNotifier.connectionRemoved(remover, other, trimmed);
    }

    private static PartnerConnectionResponse toResponse(PlayerConnection connection) {
        User partner = connection.getPartner();
        PlayerProfile profile = partner.getPlayerProfile();
        return new PartnerConnectionResponse(
                connection.getId(),
                partner.getId(),
                partner.getFullName(),
                partner.getAvatarUrl(),
                profile == null || profile.getPlayingStyle() == null
                        ? null : profile.getPlayingStyle().getValue(),
                profile == null || profile.getPreferredPlayType() == null
                        ? null : profile.getPreferredPlayType().getValue(),
                connection.getCreatedAt(),
                profile == null || profile.getGender() == null
                        ? null : profile.getGender().getValue());
    }
}
