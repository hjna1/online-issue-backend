package com.example.issue.security;

import java.util.Map;

import com.example.issue.config.AppProperties;

/**
 * 认证扩展点：一期仅 PasswordAuthProvider 启用；微信与手机号短信按 D-05 预留。
 */
public interface AuthProvider {

    String type();

    boolean isEnabled(AppProperties properties);

    AuthResult authenticate(Map<String, String> payload);

    record AuthResult(long userId, String username, String displayName, String roles) {
    }
}
