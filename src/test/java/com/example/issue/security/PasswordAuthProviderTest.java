package com.example.issue.security;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.config.AppProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PasswordAuthProviderTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private JdbcTemplate jdbc;
    private AppProperties properties;
    private PasswordAuthProvider provider;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        properties = new AppProperties();
        properties.getAuth().getPassword().setEnabled(true);
        provider = new PasswordAuthProvider(jdbc, properties);
    }

    @Test
    void shouldRejectWhenPasswordLoginDisabled() {
        properties.getAuth().getPassword().setEnabled(false);
        BizException ex = assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "admin", "password", "x")));
        assertEquals(ErrorCode.AUTH_METHOD_DISABLED, ex.getErrorCode());
    }

    @Test
    void shouldRejectEmptyCredentials() {
        BizException ex = assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", " ", "password", "")));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectUnknownUser() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "ghost", "password", "x")));
    }

    @Test
    void shouldRejectInactiveUser() {
        stubUserRow("DISABLED", 0, null, encoder.encode("right"));
        assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "zhangsan", "password", "right")));
    }

    @Test
    void shouldRejectTemporarilyLockedUser() {
        Timestamp locked = Timestamp.from(Instant.now().plus(10, ChronoUnit.MINUTES));
        stubUserRow("ACTIVE", 5, locked, encoder.encode("right"));
        assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "zhangsan", "password", "right")));
    }

    @Test
    void shouldRecordFailureOnWrongPassword() {
        stubUserRow("ACTIVE", 1, null, encoder.encode("right"));
        assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "zhangsan", "password", "wrong")));
        verify(jdbc).update(anyString(), eq(2), eq(1L));
    }

    @Test
    void shouldLockAfterMaxFailedAttempts() {
        stubUserRow("ACTIVE", 4, null, encoder.encode("right"));
        assertThrows(BizException.class,
                () -> provider.authenticate(Map.of("username", "zhangsan", "password", "wrong")));
        verify(jdbc).update(anyString(), eq(5), eq(15L), eq(1L));
    }

    @Test
    void shouldReturnAuthResultOnSuccess() {
        stubUserRow("ACTIVE", 0, null, encoder.encode("right"));
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("ADMIN,MEMBER");

        AuthProvider.AuthResult result = provider.authenticate(
                Map.of("username", "zhangsan", "password", "right"));

        assertEquals(1L, result.userId());
        assertEquals("zhangsan", result.username());
        assertEquals("张三", result.displayName());
        assertEquals("ADMIN,MEMBER", result.roles());
        // 登录成功只做一次「清零失败次数」更新，不触发锁定
        verify(jdbc, times(1)).update(anyString(), any(Object[].class));
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void stubUserRow(String status, int failedAttempts, Timestamp lockedUntil, String credential) {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            RowMapper mapper = invocation.getArgument(1);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getLong("id")).thenReturn(1L);
            when(rs.getString("username")).thenReturn("zhangsan");
            when(rs.getString("display_name")).thenReturn("张三");
            when(rs.getString("status")).thenReturn(status);
            when(rs.getInt("failed_attempts")).thenReturn(failedAttempts);
            when(rs.getTimestamp("locked_until")).thenReturn(lockedUntil);
            when(rs.getString("credential")).thenReturn(credential);
            return List.of(mapper.mapRow(rs, 0));
        });
    }
}
