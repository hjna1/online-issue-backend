package com.example.issue.module.system;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.common.Result;
import com.example.issue.config.AppProperties;
import com.example.issue.security.AuthProvider;
import com.example.issue.security.AuthUser;
import com.example.issue.security.JwtService;
import com.example.issue.security.PermissionService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppProperties properties;
    private final JwtService jwtService;
    private final PermissionService permissionService;
    private final List<AuthProvider> providers;

    public AuthController(AppProperties properties, JwtService jwtService,
                          PermissionService permissionService, List<AuthProvider> providers) {
        this.properties = properties;
        this.jwtService = jwtService;
        this.permissionService = permissionService;
        this.providers = providers;
    }

    @GetMapping("/providers")
    public Result<List<ProviderInfo>> providers() {
        return Result.ok(List.of(
                new ProviderInfo("PASSWORD", properties.getAuth().getPassword().isEnabled()),
                new ProviderInfo("PHONE", properties.getAuth().getSms().isEnabled()),
                new ProviderInfo("WECHAT", properties.getAuth().getWechat().isEnabled())));
    }

    @PostMapping("/password/login")
    public Result<TokenPair> passwordLogin(@RequestBody Map<String, String> payload) {
        AuthProvider provider = providers.stream()
                .filter(item -> "PASSWORD".equals(item.type()))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.AUTH_METHOD_DISABLED));
        AuthProvider.AuthResult result = provider.authenticate(payload);
        return Result.ok(new TokenPair(
                jwtService.issueAccess(result.userId(), result.username(), result.roles()),
                jwtService.issueRefresh(result.userId(), result.username(), result.roles()),
                permissionService.loadUser(result.userId())));
    }

    @PostMapping("/refresh")
    public Result<Map<String, String>> refresh(@RequestBody Map<String, String> payload) {
        JwtService.TokenClaims claims = jwtService.verify(payload.get("refreshToken"), "refresh");
        String access = jwtService.issueAccess(claims.userId(), claims.username(), claims.roles());
        return Result.ok(Map.of("accessToken", access));
    }

    @GetMapping("/me")
    public Result<AuthUser> me(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthUser user)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return Result.ok(user);
    }

    @PostMapping("/sms/send")
    public Result<Void> smsSend() {
        throw new BizException(ErrorCode.AUTH_METHOD_DISABLED, "手机号短信登录尚未启用（D-05 预留接口）");
    }

    @PostMapping("/sms/login")
    public Result<Void> smsLogin() {
        throw new BizException(ErrorCode.AUTH_METHOD_DISABLED, "手机号短信登录尚未启用（D-05 预留接口）");
    }

    @GetMapping("/wechat/authorize")
    public Result<Void> wechatAuthorize() {
        throw new BizException(ErrorCode.AUTH_METHOD_DISABLED, "微信登录尚未启用（D-05 预留接口）");
    }

    @PostMapping("/wechat/callback")
    public Result<Void> wechatCallback() {
        throw new BizException(ErrorCode.AUTH_METHOD_DISABLED, "微信登录尚未启用（D-05 预留接口）");
    }

    public record ProviderInfo(String type, boolean enabled) {
    }

    public record TokenPair(String accessToken, String refreshToken, AuthUser user) {
    }
}
