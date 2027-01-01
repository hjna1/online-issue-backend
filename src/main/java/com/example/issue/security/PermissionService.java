package com.example.issue.security;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;

@Service
public class PermissionService {

    private final JdbcTemplate jdbc;

    public PermissionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AuthUser loadUser(long userId) {
        List<UserBase> bases = jdbc.query(
                "SELECT u.id, u.username, u.display_name, u.dept_id FROM sys_user u "
                        + "WHERE u.id = ? AND u.status = 'ACTIVE'",
                (rs, rowNum) -> new UserBase(rs.getLong("id"), rs.getString("username"),
                        rs.getString("display_name"), (Long) rs.getObject("dept_id")),
                userId);
        if (bases.isEmpty()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        UserBase base = bases.get(0);
        Set<String> roles = new HashSet<>(jdbc.queryForList(
                "SELECT r.code FROM sys_role r JOIN sys_user_role ur ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class, userId));
        Set<String> permissions = new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT m.permission FROM sys_menu m "
                        + "JOIN sys_role_menu rm ON rm.menu_id = m.id "
                        + "JOIN sys_user_role ur ON ur.role_id = rm.role_id "
                        + "WHERE ur.user_id = ? AND m.permission IS NOT NULL",
                String.class, userId));
        String dataScope = jdbc.queryForObject(
                "SELECT COALESCE(MIN(r.data_scope), 'SELF') FROM sys_role r "
                        + "JOIN sys_user_role ur ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class, userId);
        if (dataScope == null) {
            dataScope = "SELF";
        }
        List<String> customDepts = List.of();
        List<String> customProducts = List.of();
        if ("CUSTOM".equals(dataScope)) {
            customDepts = jdbc.queryForList(
                    "SELECT ref_id FROM sys_role_data_scope WHERE scope_type = 'DEPT' AND role_id IN "
                            + "(SELECT role_id FROM sys_user_role WHERE user_id = ?)",
                    String.class, userId);
            customProducts = jdbc.queryForList(
                    "SELECT ref_id FROM sys_role_data_scope WHERE scope_type = 'PRODUCT' AND role_id IN "
                            + "(SELECT role_id FROM sys_user_role WHERE user_id = ?)",
                    String.class, userId);
        }
        return new AuthUser(base.id(), base.username(), base.displayName(), base.deptId(),
                roles, permissions, dataScope, customDepts, customProducts);
    }

    public void requirePermission(AuthUser user, String permission) {
        if (!user.hasPermission(permission)) {
            throw new BizException(ErrorCode.NO_FUNCTION_PERMISSION, "缺少权限：" + permission);
        }
    }

    private record UserBase(long id, String username, String displayName, Long deptId) {
    }
}
