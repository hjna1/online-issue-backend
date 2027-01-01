package com.example.issue.module.workflow;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.security.AuthUser;

/**
 * 第三层权限：节点处理人、节点角色、节点字段读写与必填项强校验。
 */
@Component
public class NodePermissionValidator {

    private final JdbcTemplate jdbc;

    public NodePermissionValidator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void checkTransition(AuthUser user, FlowDefinition flow, String nodeKey,
                                long issueId, Map<String, Object> submittedFields) {
        FlowNode node = flow.node(nodeKey);
        if (node == null || node.isEnd()) {
            throw new BizException(ErrorCode.TRANSITION_CONDITION_FAILED, "当前节点不可流转");
        }
        checkRole(user, node);
        checkAssignee(user, issueId, nodeKey);
        checkFields(node, submittedFields);
    }

    public void checkReject(AuthUser user, long issueId, String nodeKey) {
        checkAssignee(user, issueId, nodeKey);
    }

    private void checkRole(AuthUser user, FlowNode node) {
        if (user.hasRole("ADMIN") || node.allowedRoles().isEmpty()) {
            return;
        }
        for (String role : node.allowedRoles()) {
            if (user.hasRole(role)) {
                return;
            }
        }
        throw new BizException(ErrorCode.NO_NODE_PERMISSION, "当前角色无权处理节点：" + node.name());
    }

    private void checkAssignee(AuthUser user, long issueId, String nodeKey) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM issue_task WHERE issue_id = ? AND node_key = ? "
                        + "AND assignee_id = ? AND status = 'PENDING'",
                Integer.class, issueId, nodeKey, user.userId());
        if (count == null || count == 0) {
            throw new BizException(ErrorCode.NO_NODE_PERMISSION, "您不是当前节点的处理人");
        }
    }

    private void checkFields(FlowNode node, Map<String, Object> submittedFields) {
        for (FieldPermission permission : node.fieldPermissions()) {
            String key = permission.fieldKey();
            if ("R".equals(permission.permission()) && submittedFields.containsKey(key)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "只读字段不可提交：" + key);
            }
            if ("RW".equals(permission.permission()) && permission.required()) {
                Object value = submittedFields.get(key);
                if (value == null || String.valueOf(value).isBlank()) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "必填字段缺失：" + key);
                }
            }
        }
    }
}
