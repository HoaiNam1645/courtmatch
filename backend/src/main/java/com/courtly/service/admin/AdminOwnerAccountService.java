package com.courtly.service.admin;

import com.courtly.api.admin.dto.AdminOwnerResponses;
import com.courtly.api.admin.dto.CreateOwnerAccountRequest;
import com.courtly.api.admin.dto.UpdateOwnerAccountRequest;
import com.courtly.common.PhoneNumbers;
import com.courtly.common.enums.UserStatus;
import com.courtly.common.exception.ApiException;
import com.courtly.common.exception.ErrorCode;
import com.courtly.domain.account.AdminOwnerQueries;
import com.courtly.domain.account.CourtOwnerProfile;
import com.courtly.domain.account.CourtOwnerProfileRepository;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.RoleRepository;
import com.courtly.domain.account.User;
import com.courtly.domain.account.UserRepository;
import com.courtly.domain.account.UserRole;
import com.courtly.service.audit.AuditService;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 2.3.33 - quan tri vien cap, khoa / kich hoat va dat lai thong tin dang nhap chu san.
 *
 * <p>Mat khau tam chi tra ve mot lan trong response; he thong chi luu ban bam, khong ghi log hay
 * nhat ky ban ro. Chu san phai doi mat khau tam truoc khi dung khu quan ly (2.3.1), nen token cu
 * khong dung duoc sau khi dat lai.
 */
@Service
@RequiredArgsConstructor
public class AdminOwnerAccountService {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "@#$%&*";
    private static final int PASSWORD_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AdminAccessService accessService;
    private final AdminOwnerQueries ownerQueries;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CourtOwnerProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminOwnerService ownerService;
    private final AdminUserService userService;
    private final AuditService auditService;
    private final com.courtly.service.notification.NotificationService notificationService;

    /** Cap tai khoan chu san khi he thong chua co chu san. */
    @Transactional
    public AdminOwnerResponses.Credentials create(UUID adminId, CreateOwnerAccountRequest request) {
        User admin = accessService.requirePermission(adminId, AdminUserService.PERMISSION);
        if (!ownerQueries.findOwners().isEmpty()) {
            throw ApiException.conflict(ErrorCode.OWNER_ACCOUNT_INVALID,
                    "Hệ thống chỉ có một chủ sân và đã có tài khoản chủ sân.", Map.of("email", "Đã có tài khoản chủ sân"));
        }
        String phone = PhoneNumbers.normalize(request.phone());
        if (!PhoneNumbers.isMobile(phone)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Số điện thoại không hợp lệ.",
                    Map.of("phone", "Số điện thoại di động Việt Nam gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09"));
        }
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw ApiException.conflict(ErrorCode.EMAIL_ALREADY_EXISTS, "Email này đã được tài khoản khác sử dụng.",
                    Map.of("email", "Email đã tồn tại"));
        }
        if (userRepository.existsByPhone(phone)) {
            throw ApiException.conflict(ErrorCode.PHONE_ALREADY_EXISTS, "Số điện thoại này đã được tài khoản khác sử dụng.",
                    Map.of("phone", "Số điện thoại đã tồn tại"));
        }
        Role ownerRole = roleRepository.findByCode(Role.OWNER)
                .orElseThrow(() -> new IllegalStateException("Chưa có vai trò chủ sân."));

        String temporaryPassword = generatePassword();
        User owner = new User();
        owner.setId(UUID.randomUUID());
        owner.setFullName(request.fullName());
        owner.setEmail(request.email());
        owner.setPhone(phone);
        owner.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        owner.setPasswordChangeRequired(true);
        owner.setStatus(UserStatus.ACTIVE);
        owner.getUserRoles().add(new UserRole(owner, ownerRole));
        userRepository.saveAndFlush(owner);
        profileRepository.saveAndFlush(new CourtOwnerProfile(owner));

        auditService.record(admin, "owner.account.create", "users", owner.getId(), null,
                Map.of("email", owner.getEmail(), "phone", phone, "fullName", owner.getFullName()));
        return new AdminOwnerResponses.Credentials(ownerService.build(owner), temporaryPassword);
    }

    /**
     * Gop y #9 - sua ho ten, email dang nhap va so dien thoai cua chu san. Email/so dien thoai khong trung tai khoan khac;
     * khong doi gi thi bao loi; chu san duoc bao (trong ung dung va email moi) vi email la thong tin dang nhap.
     */
    @Transactional
    public AdminOwnerResponses.Detail update(UUID adminId, UpdateOwnerAccountRequest request) {
        User admin = accessService.requirePermission(adminId, AdminUserService.PERMISSION);
        User owner = requireOwner();
        String phone = PhoneNumbers.normalize(request.phone());
        if (!PhoneNumbers.isMobile(phone)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Số điện thoại không hợp lệ.",
                    Map.of("phone", "Số điện thoại di động Việt Nam gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09"));
        }
        if (userRepository.existsOtherWithEmail(request.email(), owner.getId())) {
            throw ApiException.conflict(ErrorCode.EMAIL_ALREADY_EXISTS, "Email này đã được tài khoản khác sử dụng.",
                    Map.of("email", "Email đã tồn tại"));
        }
        if (userRepository.existsOtherWithPhone(phone, owner.getId())) {
            throw ApiException.conflict(ErrorCode.PHONE_ALREADY_EXISTS, "Số điện thoại này đã được tài khoản khác sử dụng.",
                    Map.of("phone", "Số điện thoại đã tồn tại"));
        }
        Map<String, Object> before = new java.util.LinkedHashMap<>();
        Map<String, Object> after = new java.util.LinkedHashMap<>();
        java.util.List<String> changed = new java.util.ArrayList<>();
        if (!request.fullName().equals(owner.getFullName())) {
            before.put("fullName", owner.getFullName());
            after.put("fullName", request.fullName());
            changed.add("họ tên");
        }
        if (!request.email().equalsIgnoreCase(String.valueOf(owner.getEmail()))) {
            before.put("email", owner.getEmail());
            after.put("email", request.email());
            changed.add("email đăng nhập");
        }
        if (!phone.equals(owner.getPhone())) {
            before.put("phone", owner.getPhone());
            after.put("phone", phone);
            changed.add("số điện thoại");
        }
        if (changed.isEmpty()) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_FAILED, "Không có thay đổi nào để lưu.",
                    Map.of("fullName", "Chưa thay đổi thông tin nào"));
        }
        owner.setFullName(request.fullName());
        owner.setEmail(request.email());
        owner.setPhone(phone);
        userRepository.saveAndFlush(owner);
        auditService.record(admin, "owner.account.update", "users", owner.getId(), before, after);
        notificationService.send(owner.getId(), com.courtly.domain.notification.NotificationType.ACCOUNT_UPDATE,
                "Tài khoản của bạn vừa được cập nhật",
                "Quản trị viên Courtly đã cập nhật " + String.join(", ", changed) + " của tài khoản."
                        + (after.containsKey("email") ? " Từ nay bạn đăng nhập bằng email " + request.email() + "." : "")
                        + " Nếu bạn không yêu cầu thay đổi này, hãy liên hệ Courtly.",
                Map.of("route", "/owner/profile"));
        return ownerService.build(owner);
    }

    /** Khoa, ngung hoac kich hoat lai tai khoan chu san kem ly do; booking da xac nhan khong bi huy. */
    @Transactional
    public AdminOwnerResponses.Detail changeStatus(UUID adminId, String status, String reason) {
        User owner = requireOwner();
        userService.changeStatus(adminId, owner.getId(), status, reason);
        return ownerService.build(owner);
    }

    /** Sinh mat khau tam moi, bat buoc doi o lan dang nhap ke tiep va vo hieu hoa token cu. */
    @Transactional
    public AdminOwnerResponses.Credentials resetCredentials(UUID adminId) {
        User admin = accessService.requirePermission(adminId, AdminUserService.PERMISSION);
        User owner = requireOwner();
        String temporaryPassword = generatePassword();
        owner.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        owner.setPasswordChangeRequired(true);
        userRepository.saveAndFlush(owner);
        auditService.record(admin, "owner.credentials.reset", "users", owner.getId(), null,
                Map.of("passwordChangeRequired", true));
        return new AdminOwnerResponses.Credentials(ownerService.build(owner), temporaryPassword);
    }

    private User requireOwner() {
        List<User> owners = ownerQueries.findOwners();
        if (owners.isEmpty()) {
            throw ApiException.notFound("Hệ thống chưa có tài khoản chủ sân.");
        }
        return owners.getFirst();
    }

    /** Mat khau tam 12 ky tu co chu hoa, chu thuong, so va ky hieu; bo cac ky tu de nham (0 O 1 l I). */
    static String generatePassword() {
        String all = UPPER + LOWER + DIGITS + SYMBOLS;
        char[] chars = new char[PASSWORD_LENGTH];
        chars[0] = pick(UPPER);
        chars[1] = pick(LOWER);
        chars[2] = pick(DIGITS);
        chars[3] = pick(SYMBOLS);
        for (int i = 4; i < PASSWORD_LENGTH; i++) {
            chars[i] = pick(all);
        }
        for (int i = chars.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char swap = chars[i];
            chars[i] = chars[j];
            chars[j] = swap;
        }
        return new String(chars);
    }

    private static char pick(String source) {
        return source.charAt(RANDOM.nextInt(source.length()));
    }
}
