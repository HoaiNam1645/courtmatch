package com.courtly.service.notification;

import com.courtly.api.notification.dto.NotificationResponses;
import com.courtly.api.notification.dto.UpdatePreferencesRequest;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.notification.NotificationPreference;
import com.courtly.domain.notification.NotificationPreferenceId;
import com.courtly.domain.notification.NotificationPreferenceRepository;
import com.courtly.domain.notification.NotificationType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 2.3.62 - xem va bat/tat tung loai thong bao theo kenh trong ung dung / email. */
@Service
@RequiredArgsConstructor
public class NotificationPreferenceService {

    /** @param audience vai trò có thể nhận loại này; trang cài đặt chỉ hiện các loại thuộc vai trò của người dùng. */
    private record Meta(String label, String description, Set<String> audience) {
    }

    private static final Map<String, Meta> META = new LinkedHashMap<>();

    static {
        META.put(NotificationType.BOOKING_CONFIRMED, new Meta("Xác nhận đặt sân", "Chủ sân chấp nhận hoặc từ chối đặt sân, xác nhận đã thu tiền.", Set.of(Role.PLAYER)));
        META.put(NotificationType.BOOKING_CANCELLED, new Meta("Hủy đặt sân", "Đặt sân bị hủy hoặc hết hạn.", Set.of(Role.PLAYER, Role.OWNER)));
        META.put(NotificationType.PAYMENT_STATUS, new Meta("Trạng thái thanh toán", "Báo đã thanh toán, xác nhận hoặc từ chối thanh toán, xử lý công nợ hoa hồng.", Set.of(Role.PLAYER, Role.OWNER)));
        META.put(NotificationType.BOOKING_REQUEST, new Meta("Yêu cầu đặt sân mới", "Có yêu cầu đặt sân mới, yêu cầu sắp hết hạn duyệt hoặc booking tự hết hạn (bắt buộc với chủ sân).", Set.of(Role.OWNER)));
        META.put(NotificationType.BOOKING_PARTNER, new Meta("Mời chơi cùng", "Bạn được mời chơi cùng trong booking của người khác, hoặc đối tác trả lời lời mời trong booking của bạn.", Set.of(Role.PLAYER)));
        META.put(NotificationType.BOOKING_COMPLETED, new Meta("Sau buổi chơi", "Gợi ý ghi kết quả trận và đánh giá sân sau khi booking hoàn thành.", Set.of(Role.PLAYER)));
        META.put(NotificationType.REVIEW_RECEIVED, new Meta("Đánh giá mới", "Bạn nhận được đánh giá đối tác, hoặc sân của bạn có đánh giá mới.", Set.of(Role.PLAYER, Role.OWNER)));
        META.put(NotificationType.VENUE_APPROVAL, new Meta("Duyệt sân", "Sân gửi duyệt, được duyệt hoặc bị từ chối.", Set.of(Role.OWNER, Role.ADMIN)));
        META.put(NotificationType.COMMISSION_UPDATE, new Meta("Công nợ hoa hồng", "Chốt kỳ công nợ, hoa hồng sắp tới hạn hoặc quá hạn, chủ sân báo đã thanh toán.", Set.of(Role.OWNER, Role.ADMIN)));
        META.put(NotificationType.PLAYER_RESTRICTED, new Meta("Người chơi bị khóa", "Người chơi có booking đang xử lý tại sân của bạn bị khóa tài khoản.", Set.of(Role.OWNER)));
        META.put(NotificationType.REPORT_UPDATE, new Meta("Báo cáo vi phạm", "Bạn gửi báo cáo người chơi hoặc đánh giá và nhận kết luận; quản trị viên nhận báo cáo mới.", Set.of(Role.PLAYER, Role.ADMIN)));
        META.put(NotificationType.VOUCHER_AVAILABLE, new Meta("Ưu đãi", "Có voucher mới bạn dùng được, hoặc bạn vừa đủ điều kiện nhận một voucher.", Set.of(Role.PLAYER)));
        META.put(NotificationType.BOOKING_REMINDER, new Meta("Nhắc nhở đặt sân", "Nhắc trước giờ chơi của booking đã xác nhận.", Set.of(Role.PLAYER, Role.OWNER)));
        META.put(NotificationType.PARTNER_REQUEST, new Meta("Yêu cầu ghép cặp", "Có người gửi lời mời ghép cặp cho bạn.", Set.of(Role.PLAYER)));
        META.put(NotificationType.PARTNER_REQUEST_RESPONSE, new Meta("Phản hồi ghép cặp", "Lời mời ghép cặp của bạn được chấp nhận hoặc từ chối.", Set.of(Role.PLAYER)));
        META.put(NotificationType.PARTNER_REQUEST_EXPIRED, new Meta("Lời mời ghép cặp hết hạn", "Lời mời ghép cặp của bạn không được phản hồi kịp thời gian.", Set.of(Role.PLAYER)));
        META.put(NotificationType.PARTNER_CONNECTION, new Meta("Hủy kết nối đối tác", "Một đối tác hủy kết nối với bạn, kèm lý do.", Set.of(Role.PLAYER)));
        META.put(NotificationType.VENUE_REVIEW_REPLIED, new Meta("Chủ sân trả lời đánh giá", "Chủ sân trả lời đánh giá sân bạn đã viết.", Set.of(Role.PLAYER)));
        META.put(NotificationType.VENUE_REVIEW_HIDDEN, new Meta("Đánh giá sân bị ẩn", "Quản trị viên ẩn đánh giá sân bạn đã viết vì nội dung không phù hợp.", Set.of(Role.PLAYER)));
        META.put(NotificationType.BOOKING_DISPUTE_OPENED, new Meta("Báo cáo về đơn đặt sân", "Người chơi báo cáo vấn đề về đơn đặt sân của sân bạn, kèm hạn giải trình.", Set.of(Role.OWNER)));
        META.put(NotificationType.BOOKING_DISPUTE_UPDATED, new Meta("Bổ sung báo cáo đơn đặt sân", "Người chơi bổ sung thông tin cho báo cáo đang chờ bạn giải trình.", Set.of(Role.OWNER)));
        META.put(NotificationType.BOOKING_DISPUTE_CANCELLED, new Meta("Báo cáo đơn bị hủy", "Người chơi hủy báo cáo về đơn đặt sân, bạn không cần giải trình nữa.", Set.of(Role.OWNER)));
        META.put(NotificationType.BOOKING_DISPUTE_RESPONDED, new Meta("Chủ sân giải trình báo cáo", "Chủ sân đã giải trình về báo cáo đơn đặt sân của bạn, quản trị viên sẽ xem xét.", Set.of(Role.PLAYER)));
        META.put(NotificationType.BOOKING_DISPUTE_RESOLVED, new Meta("Kết luận báo cáo đơn đặt sân", "Quản trị viên có kết luận về báo cáo đơn đặt sân của bạn hoặc của sân bạn, kèm số tiền phải hoàn nếu có.", Set.of(Role.PLAYER, Role.OWNER)));
        META.put(NotificationType.BOOKING_DISPUTE_REMINDER, new Meta("Nhắc giải trình báo cáo", "Nhắc chủ sân giải trình báo cáo trước khi hết hạn 48 giờ.", Set.of(Role.OWNER)));
        META.put(NotificationType.BOOKING_REFUND_UPDATED, new Meta("Hoàn tiền trực tiếp", "Chủ sân báo đã hoàn tiền, người chơi xác nhận hoặc khiếu nại, hệ thống tự xác nhận.", Set.of(Role.PLAYER, Role.OWNER, Role.ADMIN)));
        META.put(NotificationType.COMMISSION_RESTORED, new Meta("Hoa hồng quay lại công nợ", "Khoản hoa hồng bị tạm hoãn do báo cáo được khôi phục vào công nợ.", Set.of(Role.OWNER)));
        META.put(NotificationType.VENUE_SUSPENDED, new Meta("Sân bị tạm ngưng", "Sân bị tạm ngưng hoạt động do bị xử thua nhiều lần trong báo cáo đơn đặt sân.", Set.of(Role.OWNER, Role.ADMIN)));
        META.put(NotificationType.MATCH_SCHEDULED, new Meta("Lịch thi đấu", "Bạn được ghi vào một trận đấu, kết quả cần bạn xác nhận hoặc trận bị hủy.", Set.of(Role.PLAYER)));
        META.put(NotificationType.MATCH_REMINDER, new Meta("Nhắc nhở trận đấu", "Nhắc xác nhận kết quả trận đấu sắp tự xác nhận.", Set.of(Role.PLAYER)));
        META.put(NotificationType.DEBT_RESTRICTION, new Meta("Hạn chế do công nợ", "Chủ sân bị hạn chế hoặc được gỡ hạn chế vì công nợ hoa hồng quá hạn (bắt buộc).", Set.of(Role.OWNER)));
        META.put(NotificationType.ACCOUNT_UPDATE, new Meta("Thông tin tài khoản", "Quản trị viên cập nhật họ tên, email đăng nhập hoặc số điện thoại của tài khoản (bắt buộc).", Set.of(Role.OWNER)));
    }

    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;

    /** Mọi loại thông báo kèm tùy chọn hiện tại; loại chưa có bản ghi dùng mặc định (bật trong ứng dụng và email). */
    @Transactional(readOnly = true)
    public NotificationResponses.PreferenceList get(UUID userId) {
        Map<String, NotificationPreference> saved = new HashMap<>();
        preferenceRepository.findByUserId(userId).forEach(item -> saved.put(item.getId().getType(), item));
        Set<String> roles = userRepository.findById(userId)
                .map(user -> user.getUserRoles().stream().map(userRole -> userRole.getRole().getCode()).collect(java.util.stream.Collectors.toSet()))
                .orElse(Set.of());
        List<NotificationResponses.Preference> result = new ArrayList<>();
        for (Map.Entry<String, Meta> entry : META.entrySet()) {
            if (entry.getValue().audience().stream().noneMatch(roles::contains)) {
                continue;
            }
            NotificationPreference preference = saved.get(entry.getKey());
            boolean mandatory = NotificationType.MANDATORY.contains(entry.getKey());
            result.add(new NotificationResponses.Preference(entry.getKey(), entry.getValue().label(), entry.getValue().description(),
                    mandatory || preference == null || preference.isInAppEnabled(), preference == null || preference.isEmailEnabled(),
                    false, mandatory));
        }
        return new NotificationResponses.PreferenceList(result);
    }

    /**
     * Cập nhật các loại được gửi lên; loại không gửi giữ nguyên. Loại bắt buộc không tắt được kênh trong ứng dụng.
     * Chỉ sửa tùy chọn của chính người dùng đang đăng nhập.
     */
    @Transactional
    public NotificationResponses.PreferenceList update(UUID userId, UpdatePreferencesRequest request) {
        Set<String> seen = new HashSet<>();
        Map<String, String> errors = new LinkedHashMap<>();
        for (UpdatePreferencesRequest.Item item : request.preferences()) {
            if (!META.containsKey(item.type())) {
                errors.put("preferences", "Loại thông báo không hợp lệ: " + item.type());
            } else if (!seen.add(item.type())) {
                errors.put("preferences", "Loại thông báo bị lặp: " + item.type());
            } else if (NotificationType.MANDATORY.contains(item.type()) && !item.inAppEnabled()) {
                errors.put("preferences", "Không tắt được thông báo bắt buộc: " + item.type());
            }
        }
        if (!errors.isEmpty()) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, errors.values().iterator().next(), errors);
        }
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
        for (UpdatePreferencesRequest.Item item : request.preferences()) {
            NotificationPreference preference = preferenceRepository.findById(new NotificationPreferenceId(userId, item.type()))
                    .orElseGet(() -> new NotificationPreference(user, item.type()));
            preference.setInAppEnabled(item.inAppEnabled());
            preference.setEmailEnabled(item.emailEnabled());
            preference.setPushEnabled(false);
            preferenceRepository.save(preference);
        }
        preferenceRepository.flush();
        return get(userId);
    }
}
