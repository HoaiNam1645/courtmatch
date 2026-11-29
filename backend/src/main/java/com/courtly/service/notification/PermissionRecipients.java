package com.courtly.service.notification;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** S7 - nguoi nhan thong bao theo quyen: chi quan tri vien dang hoat dong co dung quyen xu ly viec do. */
@Component
@RequiredArgsConstructor
public class PermissionRecipients {

    private final JdbcTemplate jdbc;

    public List<UUID> withPermission(String permissionCode) {
        return jdbc.queryForList("""
                SELECT DISTINCT u.id FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN role_permissions rp ON rp.role_id = ur.role_id
                JOIN permissions p ON p.id = rp.permission_id
                WHERE p.code = ? AND u.status = 'active'
                """, UUID.class, permissionCode);
    }
}
