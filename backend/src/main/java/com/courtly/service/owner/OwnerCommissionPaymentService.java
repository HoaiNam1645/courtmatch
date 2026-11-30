package com.courtly.service.owner;

import com.courtly.api.owner.dto.CommissionPaymentResponse;
import com.courtly.api.owner.dto.CreateCommissionPaymentRequest;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.finance.BookingCommissionRepository;
import com.courtly.domain.finance.CommissionPaymentReport;
import com.courtly.domain.finance.CommissionPaymentReportRepository;
import com.courtly.domain.finance.CommissionSettlement;
import com.courtly.domain.finance.CommissionSettlementRepository;
import com.courtly.service.audit.AuditService;
import com.courtly.service.booking.AvailabilityService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 2.3.24 - chu san gui thong tin thanh toan cong no hoa hong cho Courtly. */
@Service
@RequiredArgsConstructor
public class OwnerCommissionPaymentService {

    private final com.courtly.service.notification.CommissionNotifier commissionNotifier;

    private static final int MAX_DAYS_BACK = 365;

    private final UserRepository userRepository;
    private final com.courtly.domain.account.CourtOwnerProfileRepository profileRepository;
    private final CommissionSettlementRepository settlementRepository;
    private final CommissionPaymentReportRepository reportRepository;
    private final BookingCommissionRepository commissionRepository;
    private final AuditService auditService;

    /**
     * Ghi nhan bao cao thanh toan o trang thai cho Courtly xac nhan. Cong no chi giam khi Courtly
     * xac nhan, nen gui bao cao khong tu y xoa no.
     */
    @Transactional
    public CommissionPaymentResponse submit(UUID ownerId, CreateCommissionPaymentRequest request) {
        validatePaidOn(request.paidOn());

        CommissionSettlement settlement = null;
        BigDecimal payable;
        if (request.settlementId() != null) {
            settlement = settlementRepository.findByIdAndOwnerId(request.settlementId(), ownerId)
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy kỳ đối soát."));
            if ("paid".equals(settlement.getStatus()) || "disputed".equals(settlement.getStatus())) {
                throw ApiException.conflict(ErrorCode.COMMISSION_PAYMENT_INVALID,
                        "paid".equals(settlement.getStatus())
                                ? "Kỳ đối soát này đã thanh toán xong." : "Kỳ đối soát đang tranh chấp, chưa thể thanh toán.",
                        Map.of("settlementId", "Kỳ đối soát không ở trạng thái có thể thanh toán"));
            }
            payable = settlement.getAmountDue().subtract(settlement.getAmountPaid())
                    .subtract(reportRepository.sumPendingForSettlement(settlement.getId()));
        } else {
            // Tra chung chi dong duoc hoa hong chua thuoc ky nao (hoa hong trong ky phai tra theo ky), da tru so du tra truoc.
            payable = commissionRepository.sumOutstandingWithoutSettlement(ownerId)
                    .subtract(profileRepository.commissionCreditOf(ownerId))
                    .subtract(reportRepository.sumPendingWithoutSettlement(ownerId));
        }
        if (payable.signum() <= 0) {
            throw ApiException.conflict(ErrorCode.COMMISSION_PAYMENT_INVALID,
                    "Không còn khoản nào cần thanh toán hoặc các khoản còn lại đã được gửi và đang chờ xác nhận.",
                    Map.of("amount", "Không còn số tiền cần thanh toán"));
        }
        if (request.amount().compareTo(payable) > 0) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Số tiền vượt quá số còn phải thanh toán.",
                    Map.of("amount", "Tối đa " + payable.stripTrailingZeros().toPlainString() + " dong"));
        }
        if (reportRepository.referenceInUse(ownerId, request.referenceCode())) {
            throw ApiException.conflict(ErrorCode.COMMISSION_PAYMENT_INVALID,
                    "Mã tham chiếu này đã được dùng cho một lần thanh toán khác.",
                    Map.of("referenceCode", "Mã tham chiếu đã được sử dụng"));
        }

        User owner = userRepository.findById(ownerId).orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        Instant now = Instant.now();
        CommissionPaymentReport report = new CommissionPaymentReport();
        report.setId(UUID.randomUUID());
        report.setCreatedAt(now);
        report.setOwner(owner);
        report.setSettlement(settlement);
        report.setAmount(request.amount());
        report.setPaidOn(request.paidOn());
        report.setReferenceCode(request.referenceCode());
        report.setProofUrl(request.proofUrl());
        report.setNote(request.note());
        try {
            reportRepository.saveAndFlush(report);
            commissionNotifier.ownerReported(report.getId(), owner.getFullName(), request.amount(), request.referenceCode());
        } catch (DataIntegrityViolationException exception) {
            // Hai yeu cau cung ma tham chieu den dong thoi: rang buoc duy nhat o DB chan lai.
            throw ApiException.conflict(ErrorCode.COMMISSION_PAYMENT_INVALID,
                    "Mã tham chiếu này đã được dùng cho một lần thanh toán khác.",
                    Map.of("referenceCode", "Mã tham chiếu đã được sử dụng"));
        }

        if (settlement != null && ("open".equals(settlement.getStatus()) || "overdue".equals(settlement.getStatus())
                || "partial".equals(settlement.getStatus()))) {
            settlement.setStatus("pending_review");
            settlement.setOwnerSubmittedAt(now);
            settlement.setPaymentReference(request.referenceCode());
            settlement.setProofUrl(request.proofUrl());
            settlementRepository.save(settlement);
        }

        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("amount", request.amount().toPlainString());
        audit.put("referenceCode", request.referenceCode());
        audit.put("paidOn", request.paidOn().toString());
        if (settlement != null) {
            audit.put("settlementId", settlement.getId().toString());
        }
        auditService.record(owner, "commission_payment.submit", "commission_payment_reports", report.getId(), null, audit);
        return toResponse(report);
    }

    private static void validatePaidOn(LocalDate paidOn) {
        LocalDate today = LocalDate.now(AvailabilityService.ZONE);
        if (paidOn.isAfter(today)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Ngày thanh toán không được ở tương lai.",
                    Map.of("paidOn", "Ngày thanh toán không được sau hôm nay"));
        }
        if (paidOn.isBefore(today.minusDays(MAX_DAYS_BACK))) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Ngày thanh toán quá xa.",
                    Map.of("paidOn", "Chỉ nhận thanh toán trong " + MAX_DAYS_BACK + " ngày gần đây"));
        }
    }

    static CommissionPaymentResponse toResponse(CommissionPaymentReport report) {
        CommissionSettlement settlement = report.getSettlement();
        return new CommissionPaymentResponse(
                report.getId(), settlement == null ? null : settlement.getId(),
                settlement == null ? null : settlement.getPeriodFrom(), settlement == null ? null : settlement.getPeriodTo(),
                report.getAmount(), report.getPaidOn(), report.getReferenceCode(), report.getProofUrl(), report.getNote(),
                report.getStatus(), report.getReviewNote(), report.getReviewedAt(), report.getCreatedAt());
    }
}
