package com.courtly.service.review;

import com.courtly.api.report.dto.CreatePlayerReportRequest;
import com.courtly.api.report.dto.PlayerReportResponse;
import com.courtly.common.enums.ReportStatus;
import com.courtly.common.enums.ReportTargetType;
import com.courtly.common.enums.UserStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.review.PartnerReview;
import com.courtly.domain.review.PartnerReviewRepository;
import com.courtly.domain.review.Report;
import com.courtly.domain.review.ReportRepository;
import com.courtly.service.notification.ReportNotifier;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * S8 - nguoi choi bao cao nguoi choi khac (xuc pham, gian lan, khong den choi...) hoac danh gia doi tac minh nhan duoc
 * (sai su that, xuc pham...). Bao cao vao bang reports va do quan tri vien xu ly o cac man 2.3.36, 2.3.37 da co.
 */
@Service
@RequiredArgsConstructor
public class PlayerReportService {

    private static final List<ReportStatus> OPEN = List.of(ReportStatus.PENDING, ReportStatus.REVIEWING);
    private static final int MIN_OTHER_DESCRIPTION = 10;

    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final PartnerReviewRepository partnerReviewRepository;
    private final ReportNotifier reportNotifier;

    public PlayerReportResponse.Reasons reasons() {
        return new PlayerReportResponse.Reasons(toList(PlayerReportReasons.USER), toList(PlayerReportReasons.PARTNER_REVIEW));
    }

    @Transactional
    public PlayerReportResponse create(UUID reporterId, CreatePlayerReportRequest request) {
        User reporter = userRepository.findById(reporterId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        boolean review = "partner_review".equals(request.targetType());
        ReportTargetType type = review ? ReportTargetType.PARTNER_REVIEW : ReportTargetType.USER;
        Map<String, String> catalog = review ? PlayerReportReasons.PARTNER_REVIEW : PlayerReportReasons.USER;
        if (!catalog.containsKey(request.reason())) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Lý do không hợp lệ.", Map.of("reason", "Chọn lý do trong danh mục"));
        }
        String description = request.description() == null || request.description().isBlank() ? null : request.description().trim();
        if (PlayerReportReasons.OTHER.equals(request.reason()) && (description == null || description.length() < MIN_OTHER_DESCRIPTION)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Hãy mô tả rõ lý do (ít nhất 10 ký tự).",
                    Map.of("description", "Mô tả ít nhất 10 ký tự khi chọn lý do khác"));
        }

        String targetName;
        if (review) {
            // Chi nguoi duoc danh gia moi bao cao danh gia ve minh; nguoi khac khong thay ten (404).
            PartnerReview target = partnerReviewRepository.findById(request.targetId())
                    .filter(item -> item.getReviewedUser().getId().equals(reporterId))
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy đánh giá."));
            targetName = "đánh giá của " + target.getReviewer().getFullName();
        } else {
            if (request.targetId().equals(reporterId)) {
                throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Bạn không thể báo cáo chính mình.",
                        Map.of("targetId", "Không báo cáo chính mình"));
            }
            User target = userRepository.findById(request.targetId())
                    .filter(user -> userRepository.hasPlayerRole(user.getId()))
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy người chơi."));
            targetName = target.getFullName();
        }
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatusIn(reporterId, type, request.targetId(), OPEN)) {
            throw ApiException.conflict(ErrorCode.REPORT_STATE_INVALID, "Bạn đã báo cáo và đang chờ quản trị viên xử lý.", Map.of());
        }

        Report report = new Report();
        report.setId(UUID.randomUUID());
        report.setReporter(reporter);
        report.setTargetType(type);
        report.setTargetId(request.targetId());
        report.setReason(request.reason());
        report.setDescription(description);
        report.setStatus(ReportStatus.PENDING);
        reportRepository.saveAndFlush(report);
        reportNotifier.created(report, reporter.getFullName(), targetName,
                PlayerReportReasons.label(type.getValue(), request.reason()));
        return new PlayerReportResponse(report.getId(), type.getValue(), report.getTargetId(), report.getReason(),
                PlayerReportReasons.label(type.getValue(), report.getReason()), report.getStatus().getValue(), report.getCreatedAt());
    }

    private static List<PlayerReportResponse.Reason> toList(Map<String, String> catalog) {
        return catalog.entrySet().stream()
                .map(entry -> new PlayerReportResponse.Reason(entry.getKey(), entry.getValue(), PlayerReportReasons.OTHER.equals(entry.getKey())))
                .toList();
    }
}
