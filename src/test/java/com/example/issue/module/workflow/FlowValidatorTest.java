package com.example.issue.module.workflow;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowModel.PublishIssue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowValidatorTest {

    private final FlowValidator validator = new FlowValidator();

    @Test
    void shouldRejectCycle() {
        FlowNode start = node("submit", "START", null, List.of());
        FlowNode task = node("handle", "TASK", null, List.of());
        FlowNode end = node("closed", "END", null, List.of());
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "submit",
                Map.of("submit", start, "handle", task, "closed", end),
                List.of(edge(1, "submit", "handle"), edge(2, "handle", "submit"),
                        edge(3, "handle", "closed")));
        List<PublishIssue> issues = validator.validate(flow);
        assertTrue(issues.stream().anyMatch(item -> item.message().contains("环路")));
    }

    @Test
    void shouldRequireSyncUserFields() {
        FlowNode sync = node("sync_user", "TASK", "SYNC_USER",
                List.of(new FieldPermission("sync_method", "RW", true)));
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "sync_user",
                Map.of("sync_user", sync, "closed", node("closed", "END", null, List.of())),
                List.of(edge(1, "sync_user", "closed")));
        List<PublishIssue> issues = validator.validate(flow);
        assertEquals(4, issues.size());
    }

    @Test
    void shouldAcceptValidFlow() {
        FlowNode sync = node("sync_user", "TASK", "SYNC_USER", List.of(
                new FieldPermission("sync_method", "RW", true),
                new FieldPermission("sync_time", "RW", true),
                new FieldPermission("sync_contact", "RW", true),
                new FieldPermission("sync_summary", "RW", true),
                new FieldPermission("sync_result", "RW", true)));
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "sync_user",
                Map.of("sync_user", sync, "closed", node("closed", "END", null, List.of())),
                List.of(edge(1, "sync_user", "closed")));
        assertTrue(validator.validate(flow).isEmpty());
    }

    @Test
    void shouldRejectEmptyNodes() {
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "submit", Map.of(), List.of());
        List<PublishIssue> issues = validator.validate(flow);
        assertEquals(1, issues.size());
        assertTrue(issues.get(0).message().contains("至少需要一个节点"));
    }

    @Test
    void shouldRequireEndNode() {
        FlowNode start = node("submit", "START", null, List.of());
        FlowNode task = node("handle", "TASK", null, List.of());
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "submit",
                Map.of("submit", start, "handle", task),
                List.of(edge(1, "submit", "handle")));
        List<PublishIssue> issues = validator.validate(flow);
        assertTrue(issues.stream().anyMatch(item -> item.message().contains("缺少 END")));
    }

    @Test
    void shouldRejectEdgeOrStartPointingToMissingNode() {
        FlowNode start = node("submit", "START", null, List.of());
        FlowNode end = node("closed", "END", null, List.of());
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "ghost",
                Map.of("submit", start, "closed", end),
                List.of(edge(1, "submit", "missing")));
        List<PublishIssue> issues = validator.validate(flow);
        assertTrue(issues.stream().anyMatch(item -> item.message().contains("开始节点不存在")));
        assertTrue(issues.stream().anyMatch(item -> item.message().contains("连线终点不存在")));
    }

    @Test
    void shouldRejectEdgeFromMissingNode() {
        FlowNode end = node("closed", "END", null, List.of());
        FlowDefinition flow = new FlowDefinition(1, "TEST", 1, "closed",
                Map.of("closed", end),
                List.of(edge(1, "ghost", "closed")));
        List<PublishIssue> issues = validator.validate(flow);
        assertTrue(issues.stream().anyMatch(item -> item.message().contains("连线起点不存在")));
    }

    private FlowNode node(String key, String type, String category, List<FieldPermission> permissions) {
        return new FlowNode(key, key, type, category, Set.of(), "OR", false, permissions);
    }

    private FlowEdge edge(long id, String from, String to) {
        return new FlowEdge(id, from, to, null, "提交", false, Set.of());
    }
}
