package com.courtly.service.notification;

import com.courtly.domain.booking.Booking;
import com.courtly.domain.booking.BookingItem;
import com.courtly.domain.notification.NotificationType;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Thong bao ve dat san va thanh toan (2.3.53 - 2.3.55).
 *
 * <p>Tach rieng khoi BookingService / PaymentService de nghiep vu chi goi mot dong va noi dung thong bao nam mot cho.
 * Goi ben trong transaction cua nghiep vu.
 */
@Component
@RequiredArgsConstructor
public class BookingNotifier {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final NotificationService notifications;

    /**
     * S1 - co yeu cau dat san moi: bao chu san ngay vi han duyet ngan. Loai bat buoc, khong tat duoc kenh trong ung dung.
     * Noi dung du de chu san quyet dinh ma khong can mo app: san con, gio choi, nguoi dat, doi tac, voucher, han duyet.
     */
    public void requested(Booking booking) {
        StringBuilder content = new StringBuilder("%s đặt %s, %s lúc %s. Mã %s.".formatted(booking.getUser().getFullName(),
                booking.getVenue().getName(), courtName(booking), when(booking), booking.getBookingCode()));
        if (booking.getPartner() != null) {
            content.append(" Chơi cùng ").append(booking.getPartner().getFullName()).append('.');
        }
        if (booking.getVoucher() != null) {
            content.append(" Có dùng voucher %s, Courtly bù phần giảm.".formatted(booking.getVoucher().getCode()));
        }
        if (booking.getOwnerResponseExpiresAt() != null) {
            content.append(" Hạn duyệt: ").append(NotificationText.vietnamTime(booking.getOwnerResponseExpiresAt())).append('.');
        }
        notifications.send(booking.getVenue().getOwner().getId(), NotificationType.BOOKING_REQUEST, "Yêu cầu đặt sân mới",
                content.toString(), "/owner/booking-requests", extra(booking));
    }

    /** S5 - A gan B lam doi tac: B duoc moi, xem booking va tra loi tham gia hay khong. */
    public void partnerInvited(Booking booking) {
        if (booking.getPartner() == null) {
            return;
        }
        notifications.send(booking.getPartner().getId(), NotificationType.BOOKING_PARTNER, "Bạn được mời chơi cùng",
                "%s đặt %s, %s lúc %s và mời bạn chơi cùng. Tiền sân %s, chia đều mỗi người %s (%s thanh toán cho chủ sân, hai bạn tự chia với nhau). Đang chờ chủ sân duyệt. Hãy cho %s biết bạn có tham gia không."
                        .formatted(booking.getUser().getFullName(), booking.getVenue().getName(), courtName(booking), when(booking),
                                money(booking.getPayableAmount()), money(halfShare(booking.getPayableAmount())),
                                booking.getUser().getFullName(), booking.getUser().getFullName()),
                "/bookings/" + booking.getId(), extra(booking));
    }

    /** S5 - B tra loi: bao nguoi dat. */
    public void partnerResponded(Booking booking) {
        boolean joined = booking.getPartnerStatus() == com.courtly.common.enums.BookingPartnerStatus.ACCEPTED;
        String reason = booking.getPartnerDeclineReason() == null ? "" : " Lý do: " + booking.getPartnerDeclineReason() + ".";
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_PARTNER,
                joined ? "Đối tác sẽ chơi cùng bạn" : "Đối tác không tham gia",
                joined
                        ? "%s xác nhận sẽ chơi cùng bạn ở booking %s tại %s lúc %s.".formatted(booking.getPartner().getFullName(),
                                booking.getBookingCode(), booking.getVenue().getName(), when(booking))
                        : "%s không tham gia booking %s tại %s lúc %s.%s Booking của bạn vẫn giữ nguyên.".formatted(
                                booking.getPartner().getFullName(), booking.getBookingCode(), booking.getVenue().getName(), when(booking), reason),
                "/bookings/" + booking.getId(), extra(booking));
    }

    /** S5 - B (chua tu choi) cung biet cac moc cua booking minh duoc moi. */
    private void toPartner(Booking booking, String type, String title, String content) {
        if (booking.getPartner() == null || booking.getPartnerStatus() == com.courtly.common.enums.BookingPartnerStatus.DECLINED) {
            return;
        }
        notifications.send(booking.getPartner().getId(), type, title, content, "/bookings/" + booking.getId(), extra(booking));
    }

    /**
     * S7 - booking da choi xong: nhac nguoi dat ghi ket qua tran va danh gia san truoc han; doi tac B da tham gia duoc nhac
     * ghi ket qua tran (B khong danh gia san thay nguoi dat).
     */
    public void completed(Booking booking, Instant reviewDeadline) {
        String partnerText = booking.getPartner() != null
                && booking.getPartnerStatus() != com.courtly.common.enums.BookingPartnerStatus.DECLINED
                ? " với " + booking.getPartner().getFullName() : "";
        String review = reviewDeadline == null ? "" : " và đánh giá sân trước " + NotificationText.vietnamTime(reviewDeadline);
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_COMPLETED, "Buổi chơi đã xong",
                "Booking %s tại %s đã hoàn thành. Ghi kết quả trận%s%s để cập nhật thành tích."
                        .formatted(booking.getBookingCode(), booking.getVenue().getName(), partnerText, review),
                "/bookings/" + booking.getId(), extra(booking));
        if (booking.getPartner() != null && booking.getPartnerStatus() == com.courtly.common.enums.BookingPartnerStatus.ACCEPTED) {
            notifications.send(booking.getPartner().getId(), NotificationType.BOOKING_COMPLETED, "Buổi chơi đã xong",
                    "Buổi chơi cùng %s tại %s đã xong. Ghi kết quả trận để cập nhật thành tích."
                            .formatted(booking.getUser().getFullName(), booking.getVenue().getName()),
                    "/bookings/" + booking.getId(), extra(booking));
        }
    }

    /** 2.3.53 - chu san chap nhan yeu cau dat san: nguoi choi can thanh toan truc tiep. */
    public void accepted(Booking booking, int paymentWindowMinutes) {
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_CONFIRMED, "Chủ sân đã chấp nhận đặt sân",
                "Booking %s tại %s lúc %s đã được chủ sân chấp nhận. Chuyển khoản cho chủ sân trong %d phút, hoặc chọn trả tiền mặt tại sân để giữ chỗ."
                        .formatted(booking.getBookingCode(), booking.getVenue().getName(), when(booking), paymentWindowMinutes),
                "/bookings/" + booking.getId(), extra(booking));
        toPartner(booking, NotificationType.BOOKING_CONFIRMED, "Chủ sân đã nhận booking bạn được mời",
                "Chủ sân đã chấp nhận booking %s của %s tại %s lúc %s.".formatted(booking.getBookingCode(),
                        booking.getUser().getFullName(), booking.getVenue().getName(), when(booking)));
    }

    /** 2.3.53 - chu san tu choi yeu cau dat san. */
    public void rejected(Booking booking, String reason) {
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_CONFIRMED, "Chủ sân đã từ chối đặt sân",
                "Booking %s tại %s lúc %s bị chủ sân từ chối. Lý do: %s."
                        .formatted(booking.getBookingCode(), booking.getVenue().getName(), when(booking), reason),
                "/bookings/" + booking.getId(), extra(booking));
        toPartner(booking, NotificationType.BOOKING_CANCELLED, "Booking bạn được mời đã bị từ chối",
                "Chủ sân từ chối booking %s của %s tại %s lúc %s.".formatted(booking.getBookingCode(),
                        booking.getUser().getFullName(), booking.getVenue().getName(), when(booking)));
    }

    /** 2.3.53 - chu san xac nhan da thu tien: booking duoc xac nhan. */
    public void paymentConfirmed(Booking booking) {
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_CONFIRMED, "Chủ sân đã xác nhận thu tiền",
                "Chủ sân đã xác nhận nhận tiền cho booking %s tại %s lúc %s. Hẹn gặp bạn tại sân!"
                        .formatted(booking.getBookingCode(), booking.getVenue().getName(), when(booking)),
                "/bookings/" + booking.getId(), extra(booking));
        toPartner(booking, NotificationType.BOOKING_CONFIRMED, "Lịch chơi đã được chốt",
                "Booking %s của %s tại %s lúc %s đã được chủ sân xác nhận. Hẹn gặp bạn tại sân!".formatted(booking.getBookingCode(),
                        booking.getUser().getFullName(), booking.getVenue().getName(), when(booking)));
    }

    /** 2.3.54 - nguoi choi huy dat san: bao cho chu san de giai phong lich va khong cho doi vo ich. */
    public void cancelledByPlayer(Booking booking, java.math.BigDecimal refundAmount, int refundPercent) {
        String reason = booking.getCancellationReason() == null || booking.getCancellationReason().isBlank()
                ? "" : " Lý do: " + booking.getCancellationReason().trim() + ".";
        // S4 - booking da thu tien: noi ro chu san phai hoan bao nhieu de khong ai phai doan.
        String refund = refundAmount == null || refundAmount.signum() <= 0 ? ""
                : " Bạn cần hoàn %s (%d%% số đã thu) trực tiếp cho người chơi và báo lại trên hệ thống."
                        .formatted(money(refundAmount), refundPercent);
        notifications.send(booking.getVenue().getOwner().getId(), NotificationType.BOOKING_CANCELLED,
                refund.isEmpty() ? "Người chơi đã hủy đặt sân" : "Người chơi hủy đặt sân, cần hoàn tiền",
                "%s đã hủy booking %s tại %s lúc %s.%s%s".formatted(booking.getUser().getFullName(), booking.getBookingCode(),
                        booking.getVenue().getName(), when(booking), reason, refund),
                "/owner/bookings?booking=" + booking.getId(), extra(booking));
        toPartner(booking, NotificationType.BOOKING_CANCELLED, "Booking bạn được mời đã bị hủy",
                "%s đã hủy booking %s tại %s lúc %s.".formatted(booking.getUser().getFullName(), booking.getBookingCode(),
                        booking.getVenue().getName(), when(booking)));
    }

    /** Gop y #1 - phan moi nguoi khi chia deu hai nguoi, lam tron len theo dong (giong giao dien). */
    static java.math.BigDecimal halfShare(java.math.BigDecimal payable) {
        return payable == null ? java.math.BigDecimal.ZERO : payable.divide(java.math.BigDecimal.valueOf(2), 0, java.math.RoundingMode.CEILING);
    }

    private static String money(java.math.BigDecimal amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount.longValue()).replace(',', '.') + "đ";
    }

    /**
     * 2.3.54 - booking het han: chu san khong phan hoi dung han hoac nguoi choi khong thanh toan kip.
     *
     * @param waitingOwner true neu dang cho chu san phan hoi, false neu dang cho thanh toan
     */
    public void expired(Booking booking, boolean waitingOwner) {
        String title = waitingOwner ? "Yêu cầu đặt sân đã hết hạn" : "Đặt sân đã hết hạn thanh toán";
        String why = waitingOwner ? "chủ sân không phản hồi đúng hạn" : "chưa thanh toán trong thời hạn";
        notifications.send(booking.getUser().getId(), NotificationType.BOOKING_CANCELLED, title,
                "Booking %s tại %s lúc %s đã bị hủy vì %s. Khung giờ đã được mở lại, bạn có thể đặt lại."
                        .formatted(booking.getBookingCode(), booking.getVenue().getName(), when(booking), why),
                "/bookings/" + booking.getId(), extra(booking));
        // S1 - chu san cung can biet: yeu cau minh bo lo, hoac khung gio da tro lai trong vi khach khong tra tien.
        String ownerTitle = waitingOwner ? "Yêu cầu đặt sân đã tự hết hạn" : "Booking đã hết hạn thanh toán";
        String ownerWhy = waitingOwner ? "bạn chưa duyệt trong thời hạn" : "người chơi chưa báo đã thanh toán trong thời hạn";
        notifications.send(booking.getVenue().getOwner().getId(), NotificationType.BOOKING_REQUEST, ownerTitle,
                "Booking %s của %s tại %s, %s lúc %s đã hủy vì %s. Khung giờ đã mở lại cho người khác đặt."
                        .formatted(booking.getBookingCode(), booking.getUser().getFullName(), booking.getVenue().getName(),
                                courtName(booking), when(booking), ownerWhy),
                "/owner/bookings?booking=" + booking.getId(), extra(booking));
        toPartner(booking, NotificationType.BOOKING_CANCELLED, "Booking bạn được mời đã hết hạn",
                "Booking %s của %s tại %s lúc %s đã bị hủy do hết hạn.".formatted(booking.getBookingCode(),
                        booking.getUser().getFullName(), booking.getVenue().getName(), when(booking)));
    }

    /** S1 - nhac chu san khi yeu cau sap het han duyet; ReminderService goi va chong gui trung. */
    static String pendingReminderContent(Booking booking, String left) {
        return "Yêu cầu %s của %s (%s, %s lúc %s) sẽ tự hết hạn sau %s nếu bạn chưa duyệt.".formatted(booking.getBookingCode(),
                booking.getUser().getFullName(), booking.getVenue().getName(), courtName(booking), when(booking), left);
    }

    static String courtName(Booking booking) {
        return booking.getItems().isEmpty() ? "—" : booking.getItems().getFirst().getCourt().getName();
    }

    static Map<String, Object> extra(Booking booking) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bookingId", booking.getId().toString());
        data.put("bookingCode", booking.getBookingCode());
        return data;
    }

    /** Gio bat dau som nhat cua booking, theo gio Viet Nam; booking khong co khung gio thi tra ve dau gach. */
    static String when(Booking booking) {
        return booking.getItems().stream().map(BookingItem::getStartTime).min(Comparator.naturalOrder())
                .map(NotificationText::vietnamTime).orElse("—");
    }

    /** Dinh dang thoi gian dung chung. */
    static final class NotificationText {
        private NotificationText() {
        }

        static String vietnamTime(Instant instant) {
            return WHEN.format(instant.atZone(ZONE));
        }
    }
}
