package com.example.issue.module.workflow;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FlowModel {

    private FlowModel() {
    }

    public record FlowDefinition(long id, String code, int version, String startNode,
                                 Map<String, FlowNode> nodes, List<FlowEdge> edges) {

        public FlowNode node(String key) {
            return nodes.get(key);
        }
    }

    public record FlowNode(String key, String name, String type, String category,
                           Set<String> allowedRoles, String joinType, boolean allowReject,
                           List<FieldPermission> fieldPermissions) {

        public boolean isEnd() {
            return "END".equals(type);
        }

        public boolean isSyncUser() {
            return "SYNC_USER".equals(category);
        }
    }

    public record FieldPermission(String fieldKey, String permission, boolean required) {
    }

    public record FlowEdge(long id, String fromNode, String toNode, String conditionExpr,
                           String buttonLabel, boolean reject, Set<String> allowedRoles) {
    }

    public record PublishIssue(String nodeKey, String message) {
    }
}
