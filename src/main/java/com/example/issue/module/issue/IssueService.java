package com.example.issue.module.issue;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.common.PageResult;
import com.example.issue.module.issue.dto.IssueRequests.CreateIssueRequest;
import com.example.issue.module.issue.dto.IssueRequests.TransferRequest;
import com.example.issue.module.issue.dto.IssueRequests.TransitionRequest;
import com.example.issue.module.meta.FormMetaService;
import com.example.issue.module.workflow.ExpressionEvaluator;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowRepository;
import com.example.issue.module.workflow.NodePermissionValidator;
import com.example.issue.security.AuthUser;
import com.example.issue.security.DataScope;
import com.example.issue.security.DataScopeContext;
import com.example.issue.security.DataScopeSql;
import com.example.issue.security.PermissionService;

@Service
public class IssueService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final JdbcTemplate jdbc;
    private final FlowRepository flowRepository;
    private final NodePermissionValidator nodeValidator;
    private final ExpressionEvaluator expressionEvaluator;
    private final PermissionService permissionService;
    private final FormMetaService formMetaService;

    public IssueService(JdbcTemplate jdbc, FlowRepository flowRepository,
                        NodePermissionValidator nodeValidator, ExpressionEvaluator expressionEvaluator,
                        PermissionService permissionService, FormMetaService formMetaService) {
        this.jdbc = jdbc;
        this.flowRepository = flowRepository;
        this.nodeValidator = nodeValidator;
        this.expressionEvaluator = expressionEvaluator;
        this.permissionService = permissionService;
        this.formMetaService = formMetaService;
    }

    @Transactional
    @DataScope
    public Map<String, Object> create(AuthUser user, CreateIssueRequest request) {
        permissionService.requirePermission(user, "issue:create");
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "问题标题不能为空");
        }
        long flowId = resolveFlowId(request.templateCode());
        FlowDefinition flow = flowRepository.loadFlow(flowId);
        long templateId = resolveTemplateId(request.templateCode());
        String issueNo = nextIssueNo();
        Map<String, Object> fields = request.fields() == null ? Map.of() : new HashMap<>(request.fields());
        fields.put("title", request.title());
        long issueId = requireLong(jdbc.queryForObject(
                "INSERT INTO issue (issue_no, title, template_id, flow_definition_id, current_node_key, status, "
                        + "priority, product_code, issue_type_code, creator_id, creator_dept_id) "
                        + "VALUES (?, ?, ?, ?, ?, 'RUNNING', ?, ?, ?, ?, ?) RETURNING id",
                Long.class, issueNo, request.title(), templateId, flowId, flow.startNode(),
                str(fields.get("priority"), "P2"), str(fields.get("product_code"), null),
                str(fields.get("issue_type_code"), null), user.userId(), user.deptId()), "创建问题单失败");
        saveFields(issueId, fields, user.userId());
        jdbc.update("INSERT INTO issue_task (issue_id, node_key, assignee_id, status, join_type) "
                + "VALUES (?, ?, ?, 'PENDING', 'OR')", issueId, flow.startNode(), user.userId());
        transitionInternal(user, issueId, new TransitionRequest(null, null, fields, null));
        return Map.of("issueId", issueId, "issueNo", issueNo);
    }

    @Transactional(readOnly = true)
    @DataScope
    public PageResult<Map<String, Object>> list(AuthUser user, String status, String priority,
                                                String keyword, int page, int size) {
        permissionService.requirePermission(user, "issue:view");
        DataScopeSql.ScopeCondition scope = DataScopeSql.forIssue(DataScopeContext.get(), "i");
        StringBuilder where = new StringBuilder(" WHERE ").append(scope.sql());
        List<Object> params = new ArrayList<>(scope.params());
        appendFilter(where, params, "i.status", status);
        appendFilter(where, params, "i.priority", priority);
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (i.title ILIKE ? OR i.issue_no ILIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
        }
        long total = requireLong(
                jdbc.queryForObject("SELECT COUNT(*) FROM issue i" + where, Long.class, params.toArray()),
                "统计问题单数量失败");
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 1);
        params.add(safeSize);
        params.add((safePage - 1) * safeSize);
        List<Map<String, Object>> items = jdbc.queryForList(
                "SELECT i.id, i.issue_no, i.title, i.status, i.priority, i.product_code, i.current_node_key, "
                        + "i.creator_id, i.created_at, i.updated_at FROM issue i" + where
                        + " ORDER BY i.created_at DESC LIMIT ? OFFSET ?",
                params.toArray());
        return PageResult.of(items, total, safePage, safeSize);
    }

    @Transactional(readOnly = true)
    @DataScope
    public Map<String, Object> detail(AuthUser user, long issueId) {
        Map<String, Object> issue = findVisible(user, issueId);
        Map<String, Object> result = new LinkedHashMap<>(issue);
        result.put("fields", loadFields(issueId));
        long flowId = ((Number) issue.get("flow_definition_id")).longValue();
        String nodeKey = (String) issue.get("current_node_key");
        FlowDefinition flow = flowRepository.loadFlow(flowId);
        FlowNode node = flow.node(nodeKey);
        if (node == null) {
            result.put("node", null);
            result.put("actions", List.of());
        } else {
            Map<String, Object> nodeView = new LinkedHashMap<>();
            nodeView.put("key", node.key());
            nodeView.put("name", node.name());
            nodeView.put("category", node.category());
            nodeView.put("joinType", node.joinType());
            nodeView.put("allowReject", node.allowReject());
            nodeView.put("fields", formMetaService.nodeFields(flow, nodeKey));
            result.put("node", nodeView);
            result.put("actions", flow.edges().stream()
                    .filter(edge -> edge.fromNode().equals(nodeKey) && !edge.reject())
                    .map(edge -> {
                        Map<String, Object> action = new LinkedHashMap<>();
                        action.put("edgeId", edge.id());
                        action.put("toNode", edge.toNode());
                        FlowNode target = flow.node(edge.toNode());
                        action.put("toNodeName", target == null ? edge.toNode() : target.name());
                        action.put("buttonLabel", edge.buttonLabel());
                        action.put("conditionExpr", edge.conditionExpr());
                        return action;
                    })
                    .toList());
        }
        result.put("tasks", jdbc.queryForList("SELECT id, node_key, assignee_id, status, join_type "
                + "FROM issue_task WHERE issue_id = ? ORDER BY created_at", issueId));
        result.put("logs", jdbc.queryForList("SELECT id, from_node_key, to_node_key, action, operator_id, "
                + "comment, created_at FROM issue_transition_log WHERE issue_id = ? ORDER BY created_at", issueId));
        return result;
    }

    @Transactional
    @DataScope
    public Map<String, Object> transition(AuthUser user, long issueId, TransitionRequest request) {
        return transitionInternal(user, issueId, request);
    }

    @Transactional
    @DataScope
    public Map<String, Object> reject(AuthUser user, long issueId, String comment) {
        Map<String, Object> issue = findVisible(user, issueId);
        String currentNode = (String) issue.get("current_node_key");
        nodeValidator.checkReject(user, issueId, currentNode);
        FlowDefinition flow = flowRepository.loadFlow(((Number) issue.get("flow_definition_id")).longValue());
        FlowEdge edge = flow.edges().stream()
                .filter(item -> item.fromNode().equals(currentNode) && item.reject())
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.TRANSITION_CONDITION_FAILED, "当前节点不允许退回"));
        closePendingTasks(issueId, currentNode);
        logTransition(issueId, currentNode, edge.toNode(), "REJECT", user.userId(), comment, edge.id());
        activateTarget(flow, edge.toNode(), issueId, ((Number) issue.get("creator_id")).longValue());
        return Map.of("issueId", issueId, "currentNode", edge.toNode());
    }

    @Transactional
    @DataScope
    public Map<String, Object> transfer(AuthUser user, long issueId, TransferRequest request) {
        Map<String, Object> issue = findVisible(user, issueId);
        permissionService.requirePermission(user, "issue:transfer");
        String currentNode = (String) issue.get("current_node_key");
        nodeValidator.checkReject(user, issueId, currentNode);
        Long target = jdbc.queryForObject("SELECT id FROM sys_user WHERE id = ? AND status = 'ACTIVE'",
                Long.class, request.targetUserId());
        if (target == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "转派目标用户不存在或已禁用");
        }
        int updated = jdbc.update("UPDATE issue_task SET assignee_id = ? WHERE issue_id = ? AND node_key = ? "
                + "AND assignee_id = ? AND status = 'PENDING'",
                target, issueId, currentNode, user.userId());
        if (updated == 0) {
            throw new BizException(ErrorCode.NO_NODE_PERMISSION);
        }
        logTransition(issueId, currentNode, currentNode, "TRANSFER", user.userId(), request.comment(), null);
        return Map.of("issueId", issueId, "assigneeId", target);
    }

    private Map<String, Object> transitionInternal(AuthUser user, long issueId, TransitionRequest request) {
        Map<String, Object> issue = findVisible(user, issueId);
        if (!"RUNNING".equals(issue.get("status"))) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "单据已关闭，无法流转");
        }
        String currentNode = (String) issue.get("current_node_key");
        long flowId = ((Number) issue.get("flow_definition_id")).longValue();
        FlowDefinition flow = flowRepository.loadFlow(flowId);
        Map<String, Object> submitted = request.fields() == null ? Map.of() : request.fields();
        nodeValidator.checkTransition(user, flow, currentNode, issueId, submitted);
        if (!submitted.isEmpty()) {
            saveFields(issueId, submitted, user.userId());
        }
        Map<String, String> allFields = loadFields(issueId);
        FlowEdge edge = selectEdge(flow, currentNode, request, allFields);
        jdbc.update("UPDATE issue_task SET status = 'DONE', completed_at = now() WHERE issue_id = ? AND node_key = ? "
                + "AND assignee_id = ? AND status = 'PENDING'", issueId, currentNode, user.userId());
        closePendingTasks(issueId, currentNode);
        logTransition(issueId, currentNode, edge.toNode(), "SUBMIT", user.userId(), null, edge.id());
        activateTarget(flow, edge.toNode(), issueId, ((Number) issue.get("creator_id")).longValue());
        return Map.of("issueId", issueId, "currentNode", edge.toNode(),
                "status", flow.node(edge.toNode()).isEnd() ? "CLOSED" : "RUNNING");
    }

    private FlowEdge selectEdge(FlowDefinition flow, String currentNode,
                                TransitionRequest request, Map<String, String> fields) {
        List<FlowEdge> candidates = flow.edges().stream()
                .filter(edge -> edge.fromNode().equals(currentNode) && !edge.reject())
                .toList();
        for (FlowEdge edge : candidates) {
            if (request.edgeId() != null && !request.edgeId().equals(edge.id())) {
                continue;
            }
            if (request.buttonLabel() != null && !request.buttonLabel().equals(edge.buttonLabel())) {
                continue;
            }
            if (expressionEvaluator.matches(edge.conditionExpr(), fields)) {
                return edge;
            }
        }
        throw new BizException(ErrorCode.TRANSITION_CONDITION_FAILED);
    }

    private void closePendingTasks(long issueId, String nodeKey) {
        jdbc.update("UPDATE issue_task SET status = 'CANCELLED', completed_at = now() "
                + "WHERE issue_id = ? AND node_key = ? AND status = 'PENDING'", issueId, nodeKey);
    }

    private void activateTarget(FlowDefinition flow, String targetKey, long issueId, long creatorId) {
        FlowNode target = flow.node(targetKey);
        if (target == null) {
            throw new BizException(ErrorCode.TRANSITION_CONDITION_FAILED, "目标节点不存在");
        }
        if (target.isEnd()) {
            jdbc.update("UPDATE issue SET current_node_key = ?, status = 'CLOSED', closed_at = now(), "
                    + "updated_at = now() WHERE id = ?", targetKey, issueId);
            return;
        }
        jdbc.update("UPDATE issue SET current_node_key = ?, updated_at = now() WHERE id = ?", targetKey, issueId);
        for (Long assignee : resolveAssignees(target, creatorId)) {
            jdbc.update("INSERT INTO issue_task (issue_id, node_key, assignee_id, status, join_type, claimed_at) "
                            + "VALUES (?, ?, ?, 'PENDING', ?, now())",
                    issueId, targetKey, assignee, target.joinType());
            jdbc.update("INSERT INTO sys_notification (user_id, issue_id, title, content) "
                            + "VALUES (?, ?, ?, ?)",
                    assignee, issueId, "待处理网上问题", "单据已进入节点：" + target.name());
        }
    }

    private List<Long> resolveAssignees(FlowNode node, long creatorId) {
        if (node.allowedRoles().isEmpty()) {
            return List.of();
        }
        if (node.allowedRoles().contains("CREATOR")) {
            return List.of(creatorId);
        }
        String placeholders = String.join(",", node.allowedRoles().stream().map(item -> "?").toList());
        List<Object> params = new ArrayList<>(node.allowedRoles());
        params.add(5);
        return jdbc.queryForList(
                "SELECT DISTINCT u.id FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id "
                        + "JOIN sys_role r ON r.id = ur.role_id WHERE u.status = 'ACTIVE' "
                        + "AND r.code IN (" + placeholders + ") ORDER BY u.id LIMIT ?",
                Long.class, params.toArray());
    }

    private Map<String, Object> findVisible(AuthUser user, long issueId) {
        DataScopeSql.ScopeCondition scope = DataScopeSql.forIssue(DataScopeContext.get(), "i");
        List<Object> params = new ArrayList<>(scope.params());
        params.add(issueId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT i.id, i.issue_no, i.title, i.flow_definition_id, i.current_node_key, i.status, "
                        + "i.priority, i.product_code, i.issue_type_code, i.creator_id, i.created_at, "
                        + "i.updated_at, i.closed_at FROM issue i WHERE " + scope.sql() + " AND i.id = ?",
                params.toArray());
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NO_DATA_PERMISSION);
        }
        return rows.get(0);
    }

    private Map<String, String> loadFields(long issueId) {
        Map<String, String> result = new LinkedHashMap<>();
        jdbc.query("SELECT field_key, value_json #>> '{}' AS value FROM issue_field_value "
                        + "WHERE issue_id = ? ORDER BY field_key",
                rs -> {
                    result.put(rs.getString("field_key"), rs.getString("value"));
                }, issueId);
        return result;
    }

    private void saveFields(long issueId, Map<String, Object> fields, long userId) {
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            String value = toStoredText(entry.getValue());
            jdbc.update("INSERT INTO issue_field_value (issue_id, field_key, value_json, updated_by) "
                            + "VALUES (?, ?, COALESCE(to_jsonb(?::text), 'null'::jsonb), ?) "
                            + "ON CONFLICT (issue_id, field_key) DO UPDATE SET "
                            + "value_json = EXCLUDED.value_json, updated_by = EXCLUDED.updated_by, updated_at = now()",
                    issueId, entry.getKey(), value, userId);
        }
    }

    private String toStoredText(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.util.Collection<?> items) {
            return items.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        }
        return String.valueOf(value);
    }

    private void logTransition(long issueId, String from, String to, String action,
                               long operatorId, String comment, Long edgeId) {
        jdbc.update("INSERT INTO issue_transition_log (issue_id, from_node_key, to_node_key, action, "
                        + "operator_id, comment, edge_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                issueId, from, to, action, operatorId, comment, edgeId);
    }

    private long resolveFlowId(String templateCode) {
        if (templateCode == null || templateCode.isBlank()) {
            return flowRepository.latestPublishedFlowId("ONLINE_ISSUE");
        }
        Long version = jdbc.queryForObject("SELECT flow_version FROM cfg_template WHERE code = ?",
                Long.class, templateCode);
        if (version != null) {
            Long id = jdbc.queryForObject(
                    "SELECT id FROM cfg_flow_definition WHERE code = 'ONLINE_ISSUE' AND version = ? "
                            + "AND status = 'PUBLISHED'",
                    Long.class, version.intValue());
            if (id != null) {
                return id;
            }
        }
        return flowRepository.latestPublishedFlowId("ONLINE_ISSUE");
    }

    private Long resolveTemplateId(String templateCode) {
        if (templateCode == null || templateCode.isBlank()) {
            return null;
        }
        return jdbc.queryForObject("SELECT id FROM cfg_template WHERE code = ?", Long.class, templateCode);
    }

    private String nextIssueNo() {
        long seq = requireLong(jdbc.queryForObject("SELECT nextval('issue_no_seq')", Long.class), "生成问题单号失败");
        return "WT-" + LocalDate.now().format(DATE_FORMAT) + "-" + String.format("%04d", seq);
    }

    private long requireLong(Long value, String message) {
        if (value == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, message);
        }
        return value;
    }

    private void appendFilter(StringBuilder where, List<Object> params, String column, String value) {
        if (value != null && !value.isBlank()) {
            where.append(" AND ").append(column).append(" = ?");
            params.add(value);
        }
    }

    private String str(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }
}
