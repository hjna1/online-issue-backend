package com.example.issue.common;

public enum ErrorCode {

    OK(0, "ok"),
    BAD_REQUEST(40000, "参数校验失败"),
    UNAUTHORIZED(40100, "未登录或令牌过期"),
    NO_FUNCTION_PERMISSION(40301, "无功能权限"),
    NO_DATA_PERMISSION(40302, "无数据权限，单据不可见"),
    NO_NODE_PERMISSION(40303, "非当前节点处理人或无节点权限"),
    VERSION_CONFLICT(40901, "流程状态已变化，请刷新后重试"),
    TRANSITION_CONDITION_FAILED(40902, "流转条件不满足或无可达连线"),
    PUBLISH_VALIDATION_FAILED(42201, "流程发布校验失败"),
    AUTH_METHOD_DISABLED(50101, "登录方式未启用"),
    INTERNAL_ERROR(50000, "服务内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
