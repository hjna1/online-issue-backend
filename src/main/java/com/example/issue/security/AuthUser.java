package com.example.issue.security;

import java.util.List;
import java.util.Set;

public record AuthUser(
        long userId,
        String username,
        String displayName,
        Long deptId,
        Set<String> roles,
        Set<String> permissions,
        String dataScope,
        List<String> customDeptIds,
        List<String> customProducts) {

    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
