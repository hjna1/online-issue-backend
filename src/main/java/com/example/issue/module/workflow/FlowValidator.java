package com.example.issue.module.workflow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowModel.PublishIssue;

@Component
public class FlowValidator {

    private static final List<String> SYNC_REQUIRED_FIELDS = List.of(
            "sync_method", "sync_time", "sync_contact", "sync_summary", "sync_result");

    public List<PublishIssue> validate(FlowDefinition flow) {
        List<PublishIssue> issues = new ArrayList<>();
        if (flow.nodes().isEmpty()) {
            issues.add(new PublishIssue("", "流程至少需要一个节点"));
            return issues;
        }
        if (!flow.nodes().containsKey(flow.startNode())) {
            issues.add(new PublishIssue(flow.startNode(), "开始节点不存在"));
        }
        boolean hasEnd = false;
        for (FlowNode node : flow.nodes().values()) {
            if (node.isEnd()) {
                hasEnd = true;
            }
            if (node.isSyncUser()) {
                checkSyncNode(node, issues);
            }
        }
        if (!hasEnd) {
            issues.add(new PublishIssue("", "流程缺少 END 结束节点"));
        }
        for (FlowEdge edge : flow.edges()) {
            if (!flow.nodes().containsKey(edge.fromNode())) {
                issues.add(new PublishIssue(edge.fromNode(), "连线起点不存在"));
            }
            if (!flow.nodes().containsKey(edge.toNode())) {
                issues.add(new PublishIssue(edge.toNode(), "连线终点不存在"));
            }
        }
        checkCycle(flow, issues);
        return issues;
    }

    private void checkSyncNode(FlowNode node, List<PublishIssue> issues) {
        Set<String> rwFields = new HashSet<>();
        for (var permission : node.fieldPermissions()) {
            if ("RW".equals(permission.permission())) {
                rwFields.add(permission.fieldKey());
            }
        }
        for (String required : SYNC_REQUIRED_FIELDS) {
            if (!rwFields.contains(required)) {
                issues.add(new PublishIssue(node.key(), "同步用户节点缺少可写必填字段：" + required));
            }
        }
    }

    private void checkCycle(FlowDefinition flow, List<PublishIssue> issues) {
        Map<String, Integer> state = new HashMap<>();
        for (String key : flow.nodes().keySet()) {
            state.put(key, 0);
        }
        for (String key : flow.nodes().keySet()) {
            if (state.get(key) == 0 && hasCycle(key, flow, state)) {
                issues.add(new PublishIssue(key, "流程存在环路，无法发布"));
                return;
            }
        }
    }

    private boolean hasCycle(String key, FlowDefinition flow, Map<String, Integer> state) {
        state.put(key, 1);
        for (FlowEdge edge : flow.edges()) {
            if (!edge.fromNode().equals(key)) {
                continue;
            }
            int nextState = state.getOrDefault(edge.toNode(), 0);
            if (nextState == 1) {
                return true;
            }
            if (nextState == 0 && hasCycle(edge.toNode(), flow, state)) {
                return true;
            }
        }
        state.put(key, 2);
        return false;
    }
}
