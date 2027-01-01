package com.example.issue.security;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.config.AppProperties;

@Component
public class PasswordAuthProvider implements AuthProvider {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCK_MINUTES = 15;

    private final JdbcTemplate jdbc;
    private final AppProperties properties;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public PasswordAuthProvider(JdbcTemplate jdbc, AppProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Override
    public String type() {
        return "PASSWORD";
    }

    @Override
    public boolean isEnabled(AppProperties props) {
        return props.getAuth().getPassword().isEnabled();
    }

    @Override
    public AuthResult authenticate(Map<String, String> payload) {
        if (!isEnabled(properties)) {
            throw new BizException(ErrorCode.AUTH_METHOD_DISABLED);
        }
        String username = payload.getOrDefault("username", "").trim();
        String password = payload.getOrDefault("password", "");
        if (username.isEmpty() || password.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名与密码不能为空");
        }
        List<UserRow> rows = jdbc.query(
                "SELECT u.id, u.username, u.display_name, u.status, u.failed_attempts, u.locked_until, "
                        + "a.credential FROM sys_user u "
                        + "JOIN sys_user_auth a ON a.user_id = u.id AND a.provider = 'PASSWORD' "
                        + "WHERE a.identifier = ?",
                (rs, rowNum) -> new UserRow(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getString("status"),
                        rs.getInt("failed_attempts"),
                        rs.getTimestamp("locked_until"),
                        rs.getString("credential")),
                username);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        UserRow row = rows.get(0);
        if (!"ACTIVE".equals(row.status())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已禁用或锁定");
        }
        if (row.lockedUntil() != null && row.lockedUntil().toInstant().isAfter(java.time.Instant.now())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已临时锁定，请稍后再试");
        }
        if (row.credential() == null || !encoder.matches(password, row.credential())) {
            recordFailure(row.id(), row.failedAttempts());
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        jdbc.update("UPDATE sys_user SET failed_attempts = 0, locked_until = NULL, last_login_at = now() WHERE id = ?",
                row.id());
        String roles = jdbc.queryForObject(
                "SELECT COALESCE(string_agg(r.code, ','), '') FROM sys_role r "
                        + "JOIN sys_user_role ur ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class, row.id());
        return new AuthResult(row.id(), row.username(), row.displayName(), roles == null ? "" : roles);
    }

    private void recordFailure(long userId, int previous) {
        int attempts = previous + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            jdbc.update("UPDATE sys_user SET failed_attempts = ?, locked_until = now() + (? || ' minutes')::interval "
                    + "WHERE id = ?", attempts, LOCK_MINUTES, userId);
        } else {
            jdbc.update("UPDATE sys_user SET failed_attempts = ? WHERE id = ?", attempts, userId);
        }
    }

    private record UserRow(long id, String username, String displayName, String status,
                           int failedAttempts, java.sql.Timestamp lockedUntil, String credential) {
    }
}
