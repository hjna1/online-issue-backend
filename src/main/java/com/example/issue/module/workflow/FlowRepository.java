package com.example.issue.module.workflow;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowModel.PublishIssue;
import com.example.issue.security.AuthUser;

@Repository
public class FlowRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final FlowValidator validator;

    public FlowRepository(JdbcTemplate jdbc, FlowValidator validator) {
        this.jdbc = jdbc;
        this.validator = validator;
    }

    public FlowDefinition loadFlow(long flowId) {
        List<FlowDefinition> definitions = jdbc.query(
                "SELECT id, code, version, start_node FROM cfg_flow_definition WHERE id = ?",
                (rs, rowNum) -> new FlowDefinition(rs.getLong("id"), rs.getString("code"),
                        rs.getInt("version"), rs.getString("start_node"), Map.of(), List.of()),
                flowId);
        if (definitions.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "流程定义不存在");
        }
        FlowDefinition base = definitions.get(0);
        Map<String, FlowNode> nodes = loadNodes(flowId);
        List<FlowEdge> edges = loadEdges(flowId);
        return new FlowDefinition(base.id(), base.code(), base.version(), base.startNode(), nodes, edges);
    }

    public long latestPublishedFlowId(String flowCode) {
        Long id = jdbc.queryForObject(
                "SELECT id FROM cfg_flow_definition WHERE code = ? AND status = 'PUBLISHED' "
                        + "ORDER BY version DESC LIMIT 1",
                Long.class, flowCode);
        if (id == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "未找到已发布的流程：" + flowCode);
        }
        return id;
    }

    public List<Map<String, Object>> listDefinitions() {
        return jdbc.queryForList(
                "SELECT id, code, name, version, status, start_node, published_at "
                        + "FROM cfg_flow_definition ORDER BY code, version DESC");
    }

    public long createDraftFrom(long sourceFlowId) {
        FlowDefinition source = loadFlow(sourceFlowId);
        Integer next = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version), 0) + 1 FROM cfg_flow_definition WHERE code = ?",
                Integer.class, source.code());
        int nextVersion = next == null ? 1 : next;
        Long insertedId = jdbc.queryForObject(
                "INSERT INTO cfg_flow_definition (code, name, version, status, start_node, description) "
                        + "VALUES (?, ?, ?, 'DRAFT', ?, ?) RETURNING id",
                Long.class, source.code(), "草稿 v" + nextVersion, nextVersion,
                source.startNode(), "基于 v" + source.version() + " 复制");
        if (insertedId == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "创建流程草稿失败");
        }
        long newId = insertedId;
        jdbc.update("INSERT INTO cfg_flow_node (flow_id, node_key, name, node_type, node_category, "
                        + "assignee_policy, allowed_roles, multi_instance, field_permissions, allow_reject, "
                        + "sla_hours, sort_no) SELECT ?, node_key, name, node_type, node_category, "
                        + "assignee_policy, allowed_roles, multi_instance, field_permissions, allow_reject, "
                        + "sla_hours, sort_no FROM cfg_flow_node WHERE flow_id = ?",
                newId, sourceFlowId);
        jdbc.update("INSERT INTO cfg_flow_edge (flow_id, from_node_key, to_node_key, condition_expr, "
                        + "button_label, is_reject, allowed_roles, sort_no) SELECT ?, from_node_key, "
                        + "to_node_key, condition_expr, button_label, is_reject, allowed_roles, sort_no "
                        + "FROM cfg_flow_edge WHERE flow_id = ?",
                newId, sourceFlowId);
        return newId;
    }

    public void publish(long flowId, AuthUser user) {
        FlowDefinition flow = loadFlow(flowId);
        List<PublishIssue> issues = validator.validate(flow);
        if (!issues.isEmpty()) {
            throw new BizException(ErrorCode.PUBLISH_VALIDATION_FAILED, "流程发布校验失败", issues);
        }
        jdbc.update("UPDATE cfg_flow_definition SET status = 'PUBLISHED', published_by = ?, published_at = now() "
                + "WHERE id = ? AND status = 'DRAFT'", user.userId(), flowId);
    }

    /** 保存草稿：仅 DRAFT 状态可改，整体替换节点与连线；已发布版本保持不可变。 */
    public void saveDraft(long flowId, FlowDraftRequest draft) {
        String status = jdbc.queryForObject("SELECT status FROM cfg_flow_definition WHERE id = ?",
                String.class, flowId);
        if (!"DRAFT".equals(status)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅草稿流程可保存，请先复制草稿");
        }
        Set<String> keys = validateNodes(draft);
        List<FlowEdge> edges = draft.edges() == null ? List.of() : draft.edges();
        validateEdges(edges, keys);
        jdbc.update("UPDATE cfg_flow_definition SET start_node = ? WHERE id = ?", draft.startNode(), flowId);
        jdbc.update("DELETE FROM cfg_flow_edge WHERE flow_id = ?", flowId);
        jdbc.update("DELETE FROM cfg_flow_node WHERE flow_id = ?", flowId);
        insertNodes(flowId, draft.nodes());
        insertEdges(flowId, edges);
    }

    private Set<String> validateNodes(FlowDraftRequest draft) {
        if (draft == null || draft.nodes() == null || draft.nodes().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "流程至少需要一个节点");
        }
        Set<String> keys = new HashSet<>();
        for (FlowNode node : draft.nodes()) {
            validateNode(node, keys);
        }
        if (draft.startNode() == null || !keys.contains(draft.startNode())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "开始节点不存在");
        }
        return keys;
    }

    private void validateNode(FlowNode node, Set<String> keys) {
        if (isBlank(node.key()) || isBlank(node.name())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点 Key 与名称不能为空");
        }
        if (!keys.add(node.key())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点 Key 重复：" + node.key());
        }
    }

    private void validateEdges(List<FlowEdge> edges, Set<String> keys) {
        for (FlowEdge edge : edges) {
            if (!keys.contains(edge.fromNode()) || !keys.contains(edge.toNode())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "连线引用了不存在的节点");
            }
            if (edge.fromNode().equals(edge.toNode())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "连线不能指向自身");
            }
        }
    }

    private void insertNodes(long flowId, List<FlowNode> nodes) {
        int order = 0;
        for (FlowNode node : nodes) {
            order += 1;
            String type = node.type() == null ? "TASK" : node.type();
            String multiInstance = "TASK".equals(type)
                    ? json(Map.of("enabled", true, "joinType", joinTypeOf(node))) : null;
            jdbc.update("INSERT INTO cfg_flow_node (flow_id, node_key, name, node_type, node_category, "
                            + "assignee_policy, allowed_roles, multi_instance, field_permissions, allow_reject, "
                            + "sort_no) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?)",
                    flowId, node.key(), node.name(), type, categoryOf(node), json(Map.of("type", "ROLE")),
                    json(node.allowedRoles() == null ? List.of() : node.allowedRoles()), multiInstance,
                    json(node.fieldPermissions() == null ? List.of() : node.fieldPermissions()),
                    node.allowReject(), order);
        }
    }

    private void insertEdges(long flowId, List<FlowEdge> edges) {
        int order = 0;
        for (FlowEdge edge : edges) {
            order += 1;
            String label = isBlank(edge.buttonLabel()) ? "流转" : edge.buttonLabel();
            jdbc.update("INSERT INTO cfg_flow_edge (flow_id, from_node_key, to_node_key, condition_expr, "
                            + "button_label, is_reject, allowed_roles, sort_no) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                    flowId, edge.fromNode(), edge.toNode(), blankToNull(edge.conditionExpr()), label,
                    edge.reject(), json(edge.allowedRoles() == null ? List.of() : edge.allowedRoles()), order);
        }
    }

    private String json(Object value) {
        return JSON.writeValueAsString(value);
    }

    private String joinTypeOf(FlowNode node) {
        return "AND".equals(node.joinType()) ? "AND" : "OR";
    }

    private String categoryOf(FlowNode node) {
        if (node.category() != null && !node.category().isBlank()) {
            return node.category();
        }
        return "TASK".equals(node.type()) ? "NORMAL" : null;
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Map<String, FlowNode> loadNodes(long flowId) {
        Map<String, FlowNode> nodes = new LinkedHashMap<>();
        jdbc.query("SELECT node_key, name, node_type, node_category, allowed_roles, multi_instance, "
                        + "allow_reject, field_permissions FROM cfg_flow_node WHERE flow_id = ? ORDER BY sort_no",
                rs -> {
                    String joinType = "OR";
                    String multi = rs.getString("multi_instance");
                    if (multi != null && multi.contains("\"AND\"")) {
                        joinType = "AND";
                    }
                    FlowNode node = new FlowNode(
                            rs.getString("node_key"),
                            rs.getString("name"),
                            rs.getString("node_type"),
                            rs.getString("node_category"),
                            parseRoles(rs.getString("allowed_roles")),
                            joinType,
                            rs.getBoolean("allow_reject"),
                            parseFieldPermissions(rs.getString("field_permissions")));
                    nodes.put(node.key(), node);
                }, flowId);
        return nodes;
    }

    private List<FlowEdge> loadEdges(long flowId) {
        List<FlowEdge> edges = new ArrayList<>();
        jdbc.query("SELECT id, from_node_key, to_node_key, condition_expr, button_label, is_reject, allowed_roles "
                        + "FROM cfg_flow_edge WHERE flow_id = ? ORDER BY sort_no, id",
                rs -> {
                    edges.add(new FlowEdge(
                            rs.getLong("id"),
                            rs.getString("from_node_key"),
                            rs.getString("to_node_key"),
                            rs.getString("condition_expr"),
                            rs.getString("button_label"),
                            rs.getBoolean("is_reject"),
                            parseRoles(rs.getString("allowed_roles"))));
                }, flowId);
        return edges;
    }

    private Set<String> parseRoles(String json) {
        Set<String> roles = new HashSet<>();
        if (json == null || json.isBlank()) {
            return roles;
        }
        String cleaned = json.replace("[", "").replace("]", "").replace("\"", "");
        for (String part : cleaned.split(",")) {
            if (!part.isBlank()) {
                roles.add(part.trim());
            }
        }
        return roles;
    }

    private List<FieldPermission> parseFieldPermissions(String json) {
        List<FieldPermission> result = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return result;
        }
        String cleaned = json.replace("[", "").replace("]", "");
        for (String item : cleaned.split("\\},\\s*\\{")) {
            String fieldKey = extract(item, "fieldKey");
            String permission = extract(item, "permission");
            if (!fieldKey.isEmpty() && !permission.isEmpty()) {
                result.add(new FieldPermission(fieldKey, permission, item.contains("\"required\":true")));
            }
        }
        return result;
    }

    private String extract(String json, String key) {
        int index = json.indexOf("\"" + key + "\"");
        if (index < 0) {
            return "";
        }
        int colon = json.indexOf(':', index + key.length() + 2);
        int quoteStart = json.indexOf('"', colon);
        int quoteEnd = json.indexOf('"', quoteStart + 1);
        return quoteStart >= 0 && quoteEnd > quoteStart ? json.substring(quoteStart + 1, quoteEnd) : "";
    }
}
