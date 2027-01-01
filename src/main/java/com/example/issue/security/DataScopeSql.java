package com.example.issue.security;

import java.util.ArrayList;
import java.util.List;

/**
 * 第二层数据权限 SQL 生成器：所有单据查询必须调用本类生成 WHERE 条件。
 */
public final class DataScopeSql {

    private DataScopeSql() {
    }

    public static ScopeCondition forIssue(AuthUser user, String alias) {
        if (user == null) {
            return new ScopeCondition("1 = 0", List.of());
        }
        List<Object> params = new ArrayList<>();
        String sql = switch (user.dataScope()) {
            case "ALL" -> "1 = 1";
            case "DEPT_ONLY" -> append(params, alias + ".creator_dept_id = ?", user.deptId());
            case "DEPT_AND_CHILD" -> appendDeptAndChild(params, alias, user.deptId());
            case "CUSTOM" -> appendCustom(params, alias, user);
            default -> appendSelf(params, alias, user.userId());
        };
        return new ScopeCondition(sql, params);
    }

    private static String append(List<Object> params, String sql, Object value) {
        params.add(value);
        return sql;
    }

    private static String appendDeptAndChild(List<Object> params, String alias, Long deptId) {
        if (deptId == null) {
            return "1 = 0";
        }
        params.add(deptId);
        params.add(deptId);
        return alias + ".creator_dept_id IN (SELECT id FROM sys_dept WHERE id = ? OR parent_id = ?)";
    }

    private static String appendCustom(List<Object> params, String alias, AuthUser user) {
        if (user.customDeptIds().isEmpty() && user.customProducts().isEmpty()) {
            return "1 = 0";
        }
        StringBuilder sql = new StringBuilder("(");
        if (!user.customDeptIds().isEmpty()) {
            sql.append(alias).append(".creator_dept_id IN (")
                    .append(String.join(",", user.customDeptIds().stream().map(x -> "?").toList()))
                    .append(")");
            params.addAll(user.customDeptIds());
        }
        if (!user.customProducts().isEmpty()) {
            if (user.customDeptIds().isEmpty()) {
                sql.append("1 = 0");
            } else {
                sql.append(" OR ");
            }
            sql.append(alias).append(".product_code IN (")
                    .append(String.join(",", user.customProducts().stream().map(x -> "?").toList()))
                    .append(")");
            params.addAll(user.customProducts());
        }
        return sql.append(")").toString();
    }

    private static String appendSelf(List<Object> params, String alias, long userId) {
        params.add(userId);
        params.add(userId);
        params.add(userId);
        return "(" + alias + ".creator_id = ? "
                + "OR EXISTS (SELECT 1 FROM issue_task t WHERE t.issue_id = " + alias + ".id AND t.assignee_id = ?) "
                + "OR EXISTS (SELECT 1 FROM issue_transition_log l WHERE l.issue_id = "
                + alias + ".id AND l.operator_id = ?))";
    }

    public record ScopeCondition(String sql, List<Object> params) {
    }
}
