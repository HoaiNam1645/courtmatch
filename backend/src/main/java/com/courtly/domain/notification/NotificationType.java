package com.courtly.domain.notification;

/**
 * Cac loai thong bao he thong (2.3.53 - 2.3.60).
 *
 * <p>Dung String thay vi enum vi danh sach loai thong bao se con mo rong,
 * va nguoi dung co the bat/tat tung loai trong notification_preferences.
 */
public final class NotificationType {

    public static final String BOOKING_CONFIRMED = "booking_confirmed";
    public static final String BOOKING_CANCELLED = "booking_cancelled";
    public static final String BOOKING_REMINDER = "booking_reminder";
    /** Chu san co yeu cau dat san moi, sap het han duyet, hoac yeu cau/booking tu het han (S1): bat buoc. */
    public static final String BOOKING_REQUEST = "booking_request";
    /** S5 - duoc moi choi cung trong booking cua nguoi khac, va nguoi dat nhan tra loi cua doi tac. */
    public static final String BOOKING_PARTNER = "booking_partner";
    /** S7 - booking da choi xong: goi y ghi ket qua tran va danh gia san truoc khi het han. */
    public static final String BOOKING_COMPLETED = "booking_completed";
    /** S7 - nhan danh gia moi: nguoi choi duoc danh gia doi tac, chu san co danh gia san moi. */
    public static final String REVIEW_RECEIVED = "review_received";
    /** S7 - san gui duyet (bao admin), san duoc duyet hoac bi tu choi (bao chu san). */
    public static final String VENUE_APPROVAL = "venue_approval";
    /** S7 - cong no hoa hong: chu san bao da tra (bao admin), chot ky, sap toi han, qua han (bao chu san). */
    public static final String COMMISSION_UPDATE = "commission_update";
    /** S7 - nguoi choi co booking dang xu ly bi khoa tai khoan: bao chu san. */
    public static final String PLAYER_RESTRICTED = "player_restricted";
    /** S8 - bao cao cua nguoi choi: admin nhan bao cao moi, nguoi bao cao nhan ket luan. */
    public static final String REPORT_UPDATE = "report_update";
    /** S10 - co voucher nguoi choi dung duoc (vua phat hanh hoac vua du dieu kien). */
    public static final String VOUCHER_AVAILABLE = "voucher_available";
    public static final String PAYMENT_STATUS = "payment_status";
    public static final String PARTNER_REQUEST = "partner_request";
    public static final String PARTNER_REQUEST_RESPONSE = "partner_request_response";
    public static final String PARTNER_REQUEST_EXPIRED = "partner_request_expired";
    /** Chu san tra loi danh gia san cua nguoi choi (2.3.81). */
    public static final String VENUE_REVIEW_REPLIED = "venue_review_replied";
    /** Quan tri vien an danh gia san cua nguoi choi sau khi chu san bao cao (2.3.84). */
    public static final String VENUE_REVIEW_HIDDEN = "venue_review_hidden";
    /** Nguoi choi tao bao cao ve don dat san: bao chu san va han giai trinh (2.3.85). */
    public static final String BOOKING_DISPUTE_OPENED = "booking_dispute_opened";
    /** Nguoi choi bo sung thong tin cho bao cao khi chu san chua giai trinh (2.3.91). */
    public static final String BOOKING_DISPUTE_UPDATED = "booking_dispute_updated";
    /** Nguoi choi huy bao cao: bao chu san khoi phai giai trinh (2.3.92). */
    public static final String BOOKING_DISPUTE_CANCELLED = "booking_dispute_cancelled";
    /** Chu san giai trinh bao cao: bao nguoi choi (2.3.95). */
    public static final String BOOKING_DISPUTE_RESPONDED = "booking_dispute_responded";
    /** Quan tri vien co ket luan ve bao cao don dat san: bao nguoi choi va chu san (2.3.100-102). */
    public static final String BOOKING_DISPUTE_RESOLVED = "booking_dispute_resolved";
    /** Nhac chu san giai trinh o gio thu 24 (2.3.107). */
    public static final String BOOKING_DISPUTE_REMINDER = "booking_dispute_reminder";
    /** Theo doi khoan hoan tien truc tiep: chu san bao da hoan, nguoi choi xac nhan / khieu nai, tu xac nhan (2.3.108). */
    public static final String BOOKING_REFUND_UPDATED = "booking_refund_updated";
    /** Hoa hong tam hoan duoc khoi phuc vao cong no (2.3.110). */
    public static final String COMMISSION_RESTORED = "commission_restored";
    /** San bi tam ngung do bi xu thua nhieu lan (2.3.104). */
    public static final String VENUE_SUSPENDED = "venue_suspended";
    public static final String MATCH_SCHEDULED = "match_scheduled";
    public static final String MATCH_REMINDER = "match_reminder";
    /** Han che chu san do cong no hoa hong qua han (B2): bat buoc, khong tat duoc kenh trong ung dung. */
    public static final String DEBT_RESTRICTION = "debt_restriction";
    /** Quan tri vien sua thong tin dang nhap/lien he cua tai khoan (gop y #9): bat buoc vi lien quan dang nhap. */
    public static final String ACCOUNT_UPDATE = "account_update";
    /** Gop y #3 - doi tac huy ket noi kem ly do. */
    public static final String PARTNER_CONNECTION = "partner_connection";

    /** Danh sach day du, dung khi tao notification_preferences mac dinh cho user moi. */
    public static final String[] ALL = {
            BOOKING_CONFIRMED,
            BOOKING_CANCELLED,
            BOOKING_REMINDER,
            BOOKING_REQUEST,
            BOOKING_PARTNER,
            BOOKING_COMPLETED,
            REVIEW_RECEIVED,
            VENUE_APPROVAL,
            COMMISSION_UPDATE,
            PLAYER_RESTRICTED,
            REPORT_UPDATE,
            VOUCHER_AVAILABLE,
            PAYMENT_STATUS,
            PARTNER_REQUEST,
            PARTNER_REQUEST_RESPONSE,
            PARTNER_REQUEST_EXPIRED,
            VENUE_REVIEW_REPLIED,
            VENUE_REVIEW_HIDDEN,
            BOOKING_DISPUTE_OPENED,
            BOOKING_DISPUTE_UPDATED,
            BOOKING_DISPUTE_CANCELLED,
            BOOKING_DISPUTE_RESPONDED,
            BOOKING_DISPUTE_RESOLVED,
            BOOKING_DISPUTE_REMINDER,
            BOOKING_REFUND_UPDATED,
            COMMISSION_RESTORED,
            VENUE_SUSPENDED,
            MATCH_SCHEDULED,
            MATCH_REMINDER,
            DEBT_RESTRICTION,
            ACCOUNT_UPDATE,
            PARTNER_CONNECTION
    };

    /** Loai bat buoc: luon co thong bao trong ung dung du nguoi dung tat tuy chon. */
    public static final java.util.Set<String> MANDATORY = java.util.Set.of(BOOKING_REQUEST, DEBT_RESTRICTION, BOOKING_DISPUTE_RESOLVED, BOOKING_REFUND_UPDATED, COMMISSION_RESTORED, VENUE_SUSPENDED, ACCOUNT_UPDATE);

    private NotificationType() {
    }
}
