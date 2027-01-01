package com.example.issue.module.dashboard;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.security.AuthUser;
import com.example.issue.security.DataScope;
import com.example.issue.security.DataScopeContext;
import com.example.issue.security.DataScopeSql;
import com.example.issue.security.PermissionService;

/**
 * 分析看板统计（D-07）：默认 ALL_RELATED，可切换 MY_TODO / MY_CREATED / MY_HANDLED。
 * 所有图表共用同一 scope 过滤器，且与数据权限条件叠加。
 */
@Service
public class DashboardService {

    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;

    public DashboardService(JdbcTemplate jdbc, PermissionService permissionService) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
    }

    @DataScope
    public Map<String, Object> summary(AuthUser user, String scope) {
        permissionService.requirePermission(user, "dashboard:view");
        Filter filter = buildFilter(user, scope);
        String sql = "SELECT COUNT(*) AS total, "
                + "COUNT(*) FILTER (WHERE i.status = 'RUNNING') AS running, "
                + "COUNT(*) FILTER (WHERE i.status = 'CLOSED') AS closed, "
                + "COUNT(*) FILTER (WHERE i.priority IN ('P0','P1') AND i.status = 'RUNNING') AS high_open, "
                + "COUNT(*) FILTER (WHERE i.sla_due_at < now() AND i.status = 'RUNNING') AS overdue "
                + "FROM issue i WHERE " + filter.where();
        return jdbc.queryForMap(sql, filter.params().toArray());
    }

    @DataScope
    public Map<String, Object> distribution(AuthUser user, String scope) {
        permissionService.requirePermission(user, "dashboard:view");
        Filter filter = buildFilter(user, scope);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("byStatus", jdbc.queryForList(
                "SELECT i.status AS key, COUNT(*) AS count FROM issue i WHERE " + filter.where()
                        + " GROUP BY i.status", filter.params().toArray()));
        result.put("byPriority", jdbc.queryForList(
                "SELECT i.priority AS key, COUNT(*) AS count FROM issue i WHERE " + filter.where()
                        + " GROUP BY i.priority", filter.params().toArray()));
        result.put("byProduct", jdbc.queryForList(
                "SELECT COALESCE(i.product_code, 'UNKNOWN') AS key, COUNT(*) AS count FROM issue i WHERE "
                        + filter.where() + " GROUP BY i.product_code", filter.params().toArray()));
        return result;
    }

    @DataScope
    public List<Map<String, Object>> trend(AuthUser user, String scope, int days) {
        permissionService.requirePermission(user, "dashboard:view");
        Filter filter = buildFilter(user, scope);
        List<Object> params = new ArrayList<>(filter.params());
        params.add(Math.min(Math.max(days, 1), 180));
        return jdbc.queryForList(
                "SELECT d.day AS day, COUNT(i.id) AS created, "
                        + "COUNT(i.id) FILTER (WHERE i.status = 'CLOSED') AS closed "
                        + "FROM generate_series(current_date - (?::int * interval '1 day'), "
                        + "current_date, interval '1 day') d(day) "
                        + "LEFT JOIN issue i ON i.created_at::date = d.day::date AND (" + filter.where() + ") "
                        + "GROUP BY d.day ORDER BY d.day",
                params.toArray());
    }

    @DataScope
    public Map<String, Object> efficiency(AuthUser user, String scope) {
        permissionService.requirePermission(user, "dashboard:view");
        Filter filter = buildFilter(user, scope);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT AVG(EXTRACT(EPOCH FROM (i.closed_at - i.created_at)) / 3600.0) AS avg_close_hours "
                        + "FROM issue i WHERE " + filter.where() + " AND i.closed_at IS NOT NULL",
                filter.params().toArray());
        return Map.of("avgCloseHours", row.get("avg_close_hours") == null ? 0 : row.get("avg_close_hours"));
    }

    private Filter buildFilter(AuthUser user, String scopeName) {
        String scope = scopeName == null || scopeName.isBlank() ? "ALL_RELATED" : scopeName;
        DataScopeSql.ScopeCondition dataScope = DataScopeSql.forIssue(DataScopeContext.get(), "i");
        List<Object> params = new ArrayList<>(dataScope.params());
        String condition = switch (scope) {
            case "MY_TODO" -> {
                params.add(user.userId());
                yield "EXISTS (SELECT 1 FROM issue_task t WHERE t.issue_id = i.id "
                        + "AND t.assignee_id = ? AND t.status = 'PENDING')";
            }
            case "MY_CREATED" -> {
                params.add(user.userId());
                yield "i.creator_id = ?";
            }
            case "MY_HANDLED" -> {
                params.add(user.userId());
                params.add(user.userId());
                yield "(EXISTS (SELECT 1 FROM issue_transition_log l WHERE l.issue_id = i.id "
                        + "AND l.operator_id = ?) OR EXISTS (SELECT 1 FROM issue_task t "
                        + "WHERE t.issue_id = i.id AND t.assignee_id = ?))";
            }
            case "ALL_RELATED" -> {
                params.add(user.userId());
                params.add(user.userId());
                params.add(user.userId());
                yield "(i.creator_id = ? OR EXISTS (SELECT 1 FROM issue_task t WHERE t.issue_id = i.id "
                        + "AND t.assignee_id = ?) OR EXISTS (SELECT 1 FROM issue_transition_log l "
                        + "WHERE l.issue_id = i.id AND l.operator_id = ?))";
            }
            default -> throw new BizException(ErrorCode.BAD_REQUEST, "未知看板口径：" + scope);
        };
        return new Filter("(" + dataScope.sql() + ") AND (" + condition + ")", params);
    }

    private record Filter(String where, List<Object> params) {
    }
}
