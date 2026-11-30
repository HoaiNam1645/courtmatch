package com.courtly.service.dispute;

import com.courtly.api.dispute.dto.DisputeRefundResponse;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.service.admin.AdminAccessService;
import com.courtly.service.admin.AdminRefundService;
import com.courtly.service.audit.AuditService;
import com.courtly.service.notification.DisputeNotifier;
import com.courtly.service.storage.DisputeEvidenceStorage;
import com.courtly.service.storage.VenueImageStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 2.3.108 - theo doi va xac nhan chu san da hoan tien truc tiep cho nguoi choi; 2.3.109 - dieu chinh hoa hong khi khoan hoan duoc xac nhan.
 *
 * <p>Courtly khong giu tien nen khong chuyen tien. Vong doi khoan hoan tao o 2.3.100/101/107:
 * {@code awaiting_owner_refund} -> (chu san bao da hoan kem chung tu) {@code owner_reported_refunded} -> (nguoi choi xac nhan,
 * quan tri vien xac nhan thay, hoac tu xac nhan sau {@code autoConfirmDays} ngay) {@code confirmed}. Nguoi choi khieu nai thi quay lai
 * {@code awaiting_owner_refund}. Chi khi {@code confirmed} moi cap nhat trang thai thanh toan va dieu chinh hoa hong, dung mot lan nho
 * khoa dong khoan hoan.
 */
@Service
public class DisputeRefundService {

    static final int MIN_TEXT = 5;
    static final int MAX_TEXT = 1000;
    static final long MAX_BYTES = 5L * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final DisputeEvidenceStorage storage;
    private final AdminAccessService accessService;
    private final AdminRefundService adminRefundService;
    private final AuditService auditService;
    private final DisputeNotifier notifier;
    private final UserRepository userRepository;
    private final int autoConfirmDays;

    public DisputeRefundService(JdbcTemplate jdbc, DisputeEvidenceStorage storage, AdminAccessService accessService,
                                AdminRefundService adminRefundService, AuditService auditService, DisputeNotifier notifier,
                                UserRepository userRepository,
                                @Value("${courtly.disputes.refund-auto-confirm-days:7}") int autoConfirmDays) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.accessService = accessService;
        this.adminRefundService = adminRefundService;
        this.auditService = auditService;
        this.notifier = notifier;
        this.userRepository = userRepository;
        this.autoConfirmDays = autoConfirmDays;
    }

    private record Row(UUID id, UUID disputeId, UUID bookingId, UUID paymentId, BigDecimal amount, String status, UUID reporterId,
                       UUID ownerId, String bookingCode, Instant createdAt, Instant ownerReportedAt, String ownerNote, String proof,
                       String complaint, Instant complainedAt, Instant confirmedAt, boolean auto) {
    }

    private static final String SELECT = """
            SELECT r.id, r.dispute_id, r.booking_id, r.payment_id, r.amount, r.status, coalesce(d.reporter_id, b.user_id) AS reporter_id,
                   v.owner_id, b.booking_code,
                   r.created_at, r.owner_reported_at, r.owner_note, r.proof_url, r.player_complaint, r.complained_at, r.confirmed_at,
                   r.auto_confirmed
            FROM refunds r LEFT JOIN booking_disputes d ON d.id = r.dispute_id JOIN bookings b ON b.id = r.booking_id
            JOIN venues v ON v.id = b.venue_id
            """;

    private Row load(String where, boolean lock, Object... args) {
        List<Row> rows = jdbc.query(SELECT + " WHERE " + where + (lock ? " FOR UPDATE OF r" : ""), (rs, n) -> new Row(
                rs.getObject("id", UUID.class), rs.getObject("dispute_id", UUID.class), rs.getObject("booking_id", UUID.class),
                rs.getObject("payment_id", UUID.class), rs.getBigDecimal("amount"), rs.getString("status"),
                rs.getObject("reporter_id", UUID.class), rs.getObject("owner_id", UUID.class), rs.getString("booking_code"),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("owner_reported_at")), rs.getString("owner_note"),
                rs.getString("proof_url"), rs.getString("player_complaint"), instant(rs.getTimestamp("complained_at")),
                instant(rs.getTimestamp("confirmed_at")), rs.getBoolean("auto_confirmed")), args);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    /** Khoan hoan cua bao cao, nhin tu nguoi bao cao, chu san hoac quan tri vien; nguoi khac 404. Chua co khoan hoan thi tra null. */
    @Transactional(readOnly = true)
    public DisputeRefundResponse view(UUID userId, UUID disputeId) {
        Row row = load("r.dispute_id = ? ORDER BY r.created_at DESC LIMIT 1", false, disputeId);
        if (row == null) {
            Integer exists = jdbc.queryForObject("SELECT count(*) FROM booking_disputes d JOIN bookings b ON b.id = d.booking_id JOIN venues v ON v.id = b.venue_id WHERE d.id = ? AND (d.reporter_id = ? OR v.owner_id = ?)",
                    Integer.class, disputeId, userId, userId);
            if (exists == 0 && !isAdmin(userId)) {
                throw ApiException.notFound("Không tìm thấy báo cáo.");
            }
            return null;
        }
        boolean admin = isAdmin(userId);
        if (!admin && !userId.equals(row.reporterId()) && !userId.equals(row.ownerId())) {
            throw ApiException.notFound("Không tìm thấy báo cáo.");
        }
        return toResponse(row, userId, admin);
    }

    /**
     * S4 - khoan hoan do nguoi choi huy booking da tra tien (khong gan bao cao): nguoi dat, chu san hoac quan tri vien xem;
     * nguoi khac 404. Chua co khoan hoan thi tra null.
     */
    @Transactional(readOnly = true)
    public DisputeRefundResponse viewForBooking(UUID userId, UUID bookingId) {
        Integer participant = jdbc.queryForObject("SELECT count(*) FROM bookings b JOIN venues v ON v.id = b.venue_id WHERE b.id = ? AND (b.user_id = ? OR v.owner_id = ?)",
                Integer.class, bookingId, userId, userId);
        boolean admin = isAdmin(userId);
        if (participant == 0 && !admin) {
            throw ApiException.notFound("Không tìm thấy đơn đặt sân.");
        }
        Row row = load("r.booking_id = ? AND r.dispute_id IS NULL ORDER BY r.created_at DESC LIMIT 1", false, bookingId);
        return row == null ? null : toResponse(row, userId, admin);
    }

    /** Sau thao tac, tra lai khoan hoan theo noi no thuoc ve: bao cao hoac booking da huy. */
    private DisputeRefundResponse viewAfter(UUID userId, Row row) {
        return row.disputeId() != null ? view(userId, row.disputeId()) : viewForBooking(userId, row.bookingId());
    }

    /** Thu muc luu chung tu: theo bao cao, hoac theo booking voi khoan hoan do huy. */
    private static UUID folder(Row row) {
        return row.disputeId() != null ? row.disputeId() : row.bookingId();
    }

    private DisputeRefundResponse toResponse(Row row, UUID userId, boolean admin) {
        boolean open = !"confirmed".equals(row.status());
        return new DisputeRefundResponse(row.id(), row.amount(), row.status(), row.createdAt(), row.ownerReportedAt(), row.ownerNote(),
                row.proof() == null ? null : "/api/v1/refunds/" + row.id() + "/proof", row.complaint(), row.complainedAt(),
                row.confirmedAt(), row.auto(),
                "owner_reported_refunded".equals(row.status()) && row.ownerReportedAt() != null
                        ? row.ownerReportedAt().plus(Duration.ofDays(autoConfirmDays)) : null,
                "awaiting_owner_refund".equals(row.status()) && userId.equals(row.ownerId()),
                "owner_reported_refunded".equals(row.status()) && userId.equals(row.reporterId()),
                open && admin);
    }

    private boolean isAdmin(UUID userId) {
        return accessService.isActiveAdmin(userId);
    }

    /** Chu san bao da hoan: bat buoc 1 anh chung tu, ghi chu tuy chon. Khoan hoan sau khieu nai co the bao lai. */
    @Transactional
    public DisputeRefundResponse ownerReport(UUID ownerId, UUID refundId, String note, MultipartFile file) {
        Row row = load("r.id = ?", true, refundId);
        if (row == null || !row.ownerId().equals(ownerId)) {
            throw ApiException.notFound("Không tìm thấy khoản hoàn tiền.");
        }
        if (!"awaiting_owner_refund".equals(row.status())) {
            throw invalid("Khoản hoàn tiền này không còn chờ bạn báo đã hoàn.");
        }
        String cleanNote = note == null || note.isBlank() ? null : note.trim();
        if (cleanNote != null && cleanNote.length() > MAX_TEXT) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Ghi chu qua dai.", Map.of("note", "Ghi chú tối đa " + MAX_TEXT + " ký tự"));
        }
        if (file == null || file.isEmpty()) {
            throw badImage("Hãy đính kèm ảnh chứng từ đã hoàn tiền.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw badImage("Ảnh vượt quá dung lượng tối đa 5MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        String extension = VenueImageStorage.detectExtension(bytes).orElseThrow(() -> badImage("Chỉ nhận ảnh JPEG, PNG hoặc WebP."));
        String fileName = storage.store(folder(row), bytes, extension);
        if (row.proof() != null) {
            storage.delete(folder(row), row.proof());
        }
        jdbc.update("UPDATE refunds SET status = 'owner_reported_refunded', owner_reported_at = now(), owner_note = ?, proof_url = ?, player_complaint = NULL WHERE id = ?",
                cleanNote, fileName, refundId);
        User owner = userRepository.findById(ownerId).orElse(null);
        auditService.record(owner, "refund.owner_report", "refunds", refundId, Map.of("status", row.status()),
                Map.of("status", "owner_reported_refunded", "bookingId", row.bookingId().toString(), "amount", row.amount()));
        notifier.refundReported(row.disputeId(), row.bookingId(), row.bookingCode(), row.reporterId(), row.amount(), autoConfirmDays);
        return viewAfter(ownerId, row);
    }

    @Transactional
    public DisputeRefundResponse playerConfirm(UUID userId, UUID refundId) {
        Row row = load("r.id = ?", true, refundId);
        if (row == null || !row.reporterId().equals(userId)) {
            throw ApiException.notFound("Không tìm thấy khoản hoàn tiền.");
        }
        if (!"owner_reported_refunded".equals(row.status())) {
            throw invalid("Chỉ xác nhận được khi chủ sân đã báo hoàn tiền.");
        }
        confirmCore(row, userRepository.findById(userId).orElse(null), false, null);
        return viewAfter(userId, row);
    }

    @Transactional
    public DisputeRefundResponse playerComplain(UUID userId, UUID refundId, String reason) {
        Row row = load("r.id = ?", true, refundId);
        if (row == null || !row.reporterId().equals(userId)) {
            throw ApiException.notFound("Không tìm thấy khoản hoàn tiền.");
        }
        if (!"owner_reported_refunded".equals(row.status())) {
            throw invalid("Chỉ khiếu nại được khi chủ sân đã báo hoàn tiền.");
        }
        String clean = requireText(reason, "reason", "Lý do");
        jdbc.update("UPDATE refunds SET status = 'awaiting_owner_refund', player_complaint = ?, complained_at = now(), owner_reported_at = NULL WHERE id = ?",
                clean, refundId);
        auditService.record(userRepository.findById(userId).orElse(null), "refund.player_complaint", "refunds", refundId,
                Map.of("status", "owner_reported_refunded"), Map.of("status", "awaiting_owner_refund", "reason", clean));
        notifier.refundComplained(row.disputeId(), row.bookingId(), row.bookingCode(), row.ownerId(), row.amount(), clean);
        return viewAfter(userId, row);
    }

    @Transactional
    public DisputeRefundResponse adminConfirm(UUID adminId, UUID refundId, String note) {
        User admin = accessService.requirePermission(adminId, "refund.process");
        Row row = load("r.id = ?", true, refundId);
        if (row == null) {
            throw ApiException.notFound("Không tìm thấy khoản hoàn tiền.");
        }
        if ("confirmed".equals(row.status())) {
            throw invalid("Khoản hoàn tiền này đã được xác nhận.");
        }
        confirmCore(row, admin, false, requireText(note, "note", "Ghi chu"));
        return viewAfter(adminId, row);
    }

    /** Tu xac nhan cac khoan hoan chu san da bao tu {@code autoConfirmDays} ngay ma nguoi choi khong phan hoi (job nen). */
    @Transactional
    public int autoConfirmDue(Instant now) {
        List<UUID> due = jdbc.queryForList("SELECT id FROM refunds WHERE status = 'owner_reported_refunded' AND owner_reported_at <= ? ORDER BY owner_reported_at",
                UUID.class, Timestamp.from(now.minus(Duration.ofDays(autoConfirmDays))));
        int done = 0;
        for (UUID id : due) {
            Row row = load("r.id = ?", true, id);
            if (row != null && "owner_reported_refunded".equals(row.status())) {
                confirmCore(row, null, true, null);
                done++;
            }
        }
        return done;
    }

    /** Xac nhan khoan hoan: thanh toan, hoa hong (2.3.109), audit va thong bao; chay dung mot lan nho khoa dong. */
    private void confirmCore(Row row, User actor, boolean auto, String note) {
        BigDecimal paid = jdbc.queryForObject("SELECT amount FROM payments WHERE id = ? FOR UPDATE", BigDecimal.class, row.paymentId());
        BigDecimal before = jdbc.queryForObject("SELECT coalesce(sum(amount), 0) FROM refunds WHERE payment_id = ? AND status = 'confirmed'",
                BigDecimal.class, row.paymentId());
        BigDecimal after = before.add(row.amount());
        String suffix = note == null ? "" : " | Xác nhận: " + note;
        jdbc.update("UPDATE refunds SET status = 'confirmed', confirmed_by = ?, confirmed_at = now(), auto_confirmed = ?, reason = coalesce(reason, '') || ? WHERE id = ?",
                actor == null ? null : actor.getId(), auto, suffix, row.id());
        jdbc.update("UPDATE payments SET status = ? WHERE id = ?", after.compareTo(paid) >= 0 ? "refunded" : "partially_refunded", row.paymentId());
        boolean adjusted = adminRefundService.applyDisputeRefund(actor, row.bookingId(), row.id(), row.amount(), paid, before,
                row.disputeId() != null ? "Hoàn tiền theo báo cáo " + row.disputeId() : "Hoàn tiền do người chơi hủy booking " + row.bookingCode());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "confirmed");
        data.put("auto", auto);
        data.put("amount", row.amount());
        data.put("commissionAdjusted", adjusted);
        if (note != null) {
            data.put("note", note);
        }
        auditService.record(actor, auto ? "refund.auto_confirm" : "refund.confirm", "refunds", row.id(), Map.of("status", row.status()), data);
        notifier.refundConfirmed(row.disputeId(), row.bookingId(), row.bookingCode(), row.ownerId(), row.reporterId(), row.amount(), auto, adjusted);
    }

    /** Anh chung tu: nguoi bao cao, chu san hoac quan tri vien. */
    @Transactional(readOnly = true)
    public EvidenceFile proof(UUID userId, UUID refundId) {
        Row row = load("r.id = ?", false, refundId);
        if (row == null || row.proof() == null || (!userId.equals(row.reporterId()) && !userId.equals(row.ownerId()) && !isAdmin(userId))) {
            throw ApiException.notFound("Không tìm thấy chứng từ.");
        }
        return new EvidenceFile(storage.resolveExisting(folder(row), row.proof()), VenueImageStorage.contentTypeOf(row.proof()));
    }

    public record EvidenceFile(Path path, String contentType) {
    }

    private static String requireText(String value, String field, String label) {
        String clean = value == null ? "" : value.trim();
        if (clean.length() < MIN_TEXT || clean.length() > MAX_TEXT) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, label + " không hợp lệ.",
                    Map.of(field, label + " tu " + MIN_TEXT + " den " + MAX_TEXT + " ký tự"));
        }
        return clean;
    }

    private static ApiException invalid(String message) {
        return ApiException.conflict(ErrorCode.BOOKING_DISPUTE_INVALID, message, Map.of());
    }

    private static ApiException badImage(String message) {
        return ApiException.badRequest(ErrorCode.IMAGE_INVALID, message, Map.of("file", message));
    }
}
