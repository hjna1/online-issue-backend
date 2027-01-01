package com.example.issue.module.system;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.Result;
import com.example.issue.security.AuthUser;
import com.example.issue.security.PermissionService;

@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;

    public SystemController(JdbcTemplate jdbc, PermissionService permissionService) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
    }

    @GetMapping("/users")
    public Result<List<Map<String, Object>>> users(AuthUser user) {
        permissionService.requirePermission(user, "system:user:view");
        return Result.ok(jdbc.queryForList(
                "SELECT u.id, u.username, u.display_name, u.phone, u.dept_id, u.status, "
                        + "COALESCE(string_agg(r.name, ','), '') AS roles "
                        + "FROM sys_user u LEFT JOIN sys_user_role ur ON ur.user_id = u.id "
                        + "LEFT JOIN sys_role r ON r.id = ur.role_id GROUP BY u.id ORDER BY u.id"));
    }

    @GetMapping("/roles")
    public Result<List<Map<String, Object>>> roles(AuthUser user) {
        permissionService.requirePermission(user, "system:role:edit");
        return Result.ok(jdbc.queryForList("SELECT id, code, name, data_scope, status FROM sys_role ORDER BY id"));
    }
}
