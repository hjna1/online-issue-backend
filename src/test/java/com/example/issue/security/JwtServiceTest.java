package com.example.issue.security;

import org.junit.jupiter.api.Test;

import com.example.issue.common.BizException;
import com.example.issue.config.AppProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-0123456789-abcdefghijklmnop";

    private final JwtService jwt = new JwtService(properties(SECRET));

    @Test
    void shouldIssueAndVerifyAccessToken() {
        String token = jwt.issueAccess(7L, "zhangsan", "ADMIN,HANDLER");
        JwtService.TokenClaims claims = jwt.verify(token, "access");
        assertEquals(7L, claims.userId());
        assertEquals("zhangsan", claims.username());
        assertEquals("ADMIN,HANDLER", claims.roles());
        assertEquals("access", claims.type());
    }

    @Test
    void shouldDistinguishAccessAndRefreshToken() {
        String access = jwt.issueAccess(7L, "zhangsan", "ADMIN");
        assertThrows(BizException.class, () -> jwt.verify(access, "refresh"));
        String refresh = jwt.issueRefresh(7L, "zhangsan", "ADMIN");
        assertEquals("refresh", jwt.verify(refresh, "refresh").type());
    }

    @Test
    void shouldRejectTamperedSignature() {
        String token = jwt.issueAccess(7L, "zhangsan", "ADMIN");
        String[] parts = token.split("\\.");
        char first = parts[2].charAt(0);
        parts[2] = (first == 'A' ? 'B' : 'A') + parts[2].substring(1);
        String tampered = String.join(".", parts);
        assertThrows(BizException.class, () -> jwt.verify(tampered, "access"));
    }

    @Test
    void shouldRejectBlankOrMalformedToken() {
        assertThrows(BizException.class, () -> jwt.verify(null, "access"));
        assertThrows(BizException.class, () -> jwt.verify(" ", "access"));
        assertThrows(BizException.class, () -> jwt.verify("not-a-jwt", "access"));
        assertThrows(BizException.class, () -> jwt.verify("a.b.c", "access"));
    }

    @Test
    void shouldRejectExpiredToken() {
        AppProperties expired = properties(SECRET);
        expired.getJwt().setAccessTtlSeconds(-10);
        JwtService expiredJwt = new JwtService(expired);
        String token = expiredJwt.issueAccess(1L, "u", "");
        assertThrows(BizException.class, () -> expiredJwt.verify(token, "access"));
    }

    @Test
    void shouldRequireLongSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtService(properties("short")));
        assertThrows(IllegalStateException.class, () -> new JwtService(properties(null)));
    }

    private AppProperties properties(String secret) {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret(secret);
        return properties;
    }
}
