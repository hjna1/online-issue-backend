package com.example.issue.security;

public final class DataScopeContext {

    private static final ThreadLocal<AuthUser> HOLDER = new ThreadLocal<>();

    private DataScopeContext() {
    }

    public static void set(AuthUser user) {
        HOLDER.set(user);
    }

    public static AuthUser get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
