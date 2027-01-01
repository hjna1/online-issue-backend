package com.example.issue.security;

/**
 * 微信 OAuth 扩展点（D-05 预留，一期不启用）。
 * 二期确定微信登录形态后新增实现类，返回 openid/unionid 供 sys_user_auth 绑定。
 */
public interface WeChatOAuthClient {

    String authorizeUrl(String state);

    String exchangeOpenId(String code);
}
