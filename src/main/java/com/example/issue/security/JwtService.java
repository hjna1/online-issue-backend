package com.example.issue.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.config.AppProperties;

/**
 * 零第三方依赖的 HMAC-SHA256 JWT 实现，避免 JJWT 版本 API 差异。
 * 生产环境如接入统一 SSO，可替换为对应实现。
 */
@Service
public final class JwtService {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final Pattern SUB_PATTERN = Pattern.compile("\"sub\":(\\d+)");
    private static final Pattern NAME_PATTERN = Pattern.compile("\"name\":\"([^\"]*)\"");
    private static final Pattern ROLES_PATTERN = Pattern.compile("\"roles\":\"([^\"]*)\"");
    private static final Pattern TYPE_PATTERN = Pattern.compile("\"typ\":\"([^\"]*)\"");
    private static final Pattern EXP_PATTERN = Pattern.compile("\"exp\":(\\d+)");

    private final AppProperties properties;

    public JwtService(AppProperties properties) {
        this.properties = properties;
        String secret = properties.getJwt().getSecret();
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET 必须配置且长度不少于 32 位");
        }
    }

    public String issueAccess(long userId, String username, String roles) {
        long now = System.currentTimeMillis() / 1000;
        long exp = now + properties.getJwt().getAccessTtlSeconds();
        return buildToken(payload(userId, username, roles, "access", now, exp));
    }

    public String issueRefresh(long userId, String username, String roles) {
        long now = System.currentTimeMillis() / 1000;
        long exp = now + properties.getJwt().getRefreshTtlSeconds();
        return buildToken(payload(userId, username, roles, "refresh", now, exp));
    }

    public TokenClaims verify(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String expected = signature(parts[0] + "." + parts[1]);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String json = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        Matcher sub = SUB_PATTERN.matcher(json);
        Matcher exp = EXP_PATTERN.matcher(json);
        Matcher typ = TYPE_PATTERN.matcher(json);
        if (!sub.find() || !exp.find() || !typ.find()) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (Long.parseLong(exp.group(1)) <= System.currentTimeMillis() / 1000
                || !expectedType.equals(typ.group(1))) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String name = findOrEmpty(NAME_PATTERN, json);
        String roles = findOrEmpty(ROLES_PATTERN, json);
        return new TokenClaims(Long.parseLong(sub.group(1)), name, roles, typ.group(1));
    }

    private String findOrEmpty(Pattern pattern, String json) {
        Matcher matcher = pattern.matcher(json);
        return matcher.find() ? matcher.group(1) : "";
    }

    private String payload(long userId, String username, String roles, String type, long now, long exp) {
        String safeName = username.replace("\"", "");
        String safeRoles = roles.replace("\"", "");
        return "{\"sub\":" + userId + ",\"name\":\"" + safeName + "\",\"roles\":\""
                + safeRoles + "\",\"typ\":\"" + type + "\",\"iat\":" + now + ",\"exp\":" + exp + "}";
    }

    private String buildToken(String content) {
        String header = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
        String body = base64Url(content);
        return header + "." + body + "." + signature(header + "." + body);
    }

    private String signature(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8),
                    HMAC_SHA256));
            byte[] raw = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 签名失败", ex);
        }
    }

    private String base64Url(String content) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    }

    public record TokenClaims(long userId, String username, String roles, String type) {
    }
}
