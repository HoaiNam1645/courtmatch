package com.courtly.seed;

import com.courtly.domain.account.Permission;
import com.courtly.domain.account.PermissionRepository;
import com.courtly.domain.account.Role;
import com.courtly.domain.account.RolePermission;
import com.courtly.domain.account.RoleRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Buoc 1: roles, permissions, role_permissions. */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class RoleAndPermissionSeeder implements Seeder {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;

    /** code -> ten hien thi. */
    private static final Map<String, String> PERMISSIONS = new LinkedHashMap<>();

    static {
        PERMISSIONS.put("user.manage", "Quản lý tài khoản người dùng");
        PERMISSIONS.put("user.role.assign", "Phân quyền vai trò người dùng");
        PERMISSIONS.put("owner.verify", "Xác minh tài khoản chủ sân");
        PERMISSIONS.put("venue.create", "Thêm sân cầu lông mới");
        PERMISSIONS.put("venue.update", "Cập nhật thông tin sân");
        PERMISSIONS.put("venue.approve", "Phê duyệt sân cầu lông");
        PERMISSIONS.put("venue.reject", "Từ chối sân cầu lông");
        PERMISSIONS.put("court.manage", "Quản lý sân con và bảng giá");
        PERMISSIONS.put("court.block", "Khóa và mở khóa khung giờ sân");
        PERMISSIONS.put("booking.create", "Tạo yêu cầu đặt sân");
        PERMISSIONS.put("booking.view_own", "Xem lịch sử đặt sân của mình");
        PERMISSIONS.put("booking.cancel", "Hủy đặt sân");
        PERMISSIONS.put("booking.review", "Xác nhận hoặc từ chối yêu cầu đặt sân");
        PERMISSIONS.put("payment.view", "Xem lịch sử thanh toán");
        PERMISSIONS.put("refund.process", "Xử lý hoàn tiền");
        PERMISSIONS.put("finance.fee.config", "Thiet lap phi nen tang");
        PERMISSIONS.put("finance.commission.view", "Xem cong no hoa hong");
        PERMISSIONS.put("finance.commission.manage", "Xử lý công nợ hoa hồng");
        PERMISSIONS.put("finance.settlement.submit", "Gửi bằng chứng thanh toán công nợ");
        PERMISSIONS.put("finance.settlement.review", "Duyệt kỳ đối soát hoa hồng");
        PERMISSIONS.put("match.record", "Ghi nhận kết quả trận đấu");
        PERMISSIONS.put("partner.match", "Sử dụng tính năng ghép cặp đối tác");
        PERMISSIONS.put("report.handle", "Xử lý báo cáo vi phạm");
        PERMISSIONS.put("stats.system.view", "Xem thống kê hệ thống");
        PERMISSIONS.put("matching.view", "Xem phân tích và lịch sử ghép cặp");
        PERMISSIONS.put("matching.manage", "Nhập, kích hoạt và quay lại phiên bản model AI");
    }

    private static final Map<String, String> ROLE_NAMES = new LinkedHashMap<>();

    static {
        ROLE_NAMES.put(Role.PLAYER, "Người chơi");
        ROLE_NAMES.put(Role.OWNER, "Chủ sân");
        ROLE_NAMES.put(Role.STAFF, "Nhân viên sân");
        ROLE_NAMES.put(Role.ADMIN, "Quản trị viên");
    }

    private static final Map<String, List<String>> ROLE_PERMISSIONS = Map.of(
            Role.PLAYER, List.of(
                    "booking.create", "booking.view_own", "booking.cancel",
                    "payment.view", "match.record", "partner.match"),
            Role.OWNER, List.of(
                    "venue.create", "venue.update", "court.manage", "court.block",
                    "booking.review", "payment.view", "finance.commission.view",
                    "finance.settlement.submit"),
            Role.STAFF, List.of(
                    "court.block", "booking.review", "payment.view"),
            Role.ADMIN, List.copyOf(PERMISSIONS.keySet()));

    @Override
    public String name() {
        return "roles + permissions";
    }

    @Override
    @Transactional
    public void seed() {
        if (roleRepository.count() > 0) {
            log.info("  [roles] da co du lieu, bo qua");
            return;
        }

        Map<String, Permission> permissions = new LinkedHashMap<>();
        PERMISSIONS.forEach((code, label) -> {
            Permission permission = new Permission(code, label, null);
            permission.setId(SeedIds.of("permission:" + code));
            permissions.put(code, permissionRepository.save(permission));
        });

        ROLE_NAMES.forEach((code, label) -> {
            Role role = new Role(code, label, "Vai trò " + label.toLowerCase());
            role.setId(SeedIds.of("role:" + code));
            for (String permissionCode : ROLE_PERMISSIONS.get(code)) {
                role.getRolePermissions().add(new RolePermission(role, permissions.get(permissionCode)));
            }
            roleRepository.save(role);
        });

        log.info("  [roles] {} vai tro, {} quyen", ROLE_NAMES.size(), permissions.size());
    }
}
