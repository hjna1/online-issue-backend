package com.example.issue.security;

/**
 * 短信发送扩展点（D-05 预留，一期不启用）。
 * 二期选定服务商后新增实现类并注册为 Spring Bean。
 */
public interface SmsSender {

    void send(String phone, String code);
}
