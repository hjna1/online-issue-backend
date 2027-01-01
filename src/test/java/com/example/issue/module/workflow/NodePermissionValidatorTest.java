package com.example.issue.module.workflow;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.security.AuthUser;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NodePermissionValidatorTest {

    private JdbcTemplate jdbc;
    private NodePermissionValidator validator;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        validator = new NodePermissionValidator(jdbc);
    }

    @Test
    void shouldRejectUnknownOrEndNode() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"),
                List.of(new FieldPermission("description", "RW", false))));
        BizException unknown = assertThrows(BizException.class,
                () -> validator.checkTransition(admin(), flow, "ghost", 1L, Map.of()));
        assertEquals(ErrorCode.TRANSITION_CONDITION_FAILED, unknown.getErrorCode());

        FlowDefinition withEnd = flow(node("closed", "END", Set.of(), List.of()));
        BizException end = assertThrows(BizException.class,
                () -> validator.checkTransition(admin(), withEnd, "closed", 1L, Map.of()));
        assertEquals(ErrorCode.TRANSITION_CONDITION_FAILED, end.getErrorCode());
    }

    @Test
    void shouldRejectUserWithoutNodeRole() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"), List.of()));
        AuthUser member = user(Set.of("MEMBER"));
        BizException ex = assertThrows(BizException.class,
                () -> validator.checkTransition(member, flow, "handle", 1L, Map.of()));
        assertEquals(ErrorCode.NO_NODE_PERMISSION, ex.getErrorCode());
    }

    @Test
    void shouldRejectUserWhoIsNotAssignee() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"), List.of()));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        BizException ex = assertThrows(BizException.class,
                () -> validator.checkTransition(handler(), flow, "handle", 1L, Map.of()));
        assertEquals(ErrorCode.NO_NODE_PERMISSION, ex.getErrorCode());
    }

    @Test
    void shouldRejectSubmittingReadOnlyField() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"),
                List.of(new FieldPermission("description", "R", false))));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        BizException ex = assertThrows(BizException.class,
                () -> validator.checkTransition(handler(), flow, "handle", 1L,
                        Map.of("description", "x")));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectMissingRequiredField() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"),
                List.of(new FieldPermission("sync_summary", "RW", true))));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        BizException ex = assertThrows(BizException.class,
                () -> validator.checkTransition(handler(), flow, "handle", 1L, Map.of("sync_summary", " ")));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldAllowValidAssigneeWithValidFields() {
        FlowDefinition flow = flow(node("handle", "TASK", Set.of("HANDLER"),
                List.of(new FieldPermission("description", "RW", true))));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertDoesNotThrow(() -> validator.checkTransition(handler(), flow, "handle", 1L,
                Map.of("description", "已定位根因")));
    }

    @Test
    void shouldCheckAssigneeOnReject() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        assertThrows(BizException.class, () -> validator.checkReject(handler(), 1L, "handle"));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertDoesNotThrow(() -> validator.checkReject(handler(), 1L, "handle"));
    }

    private AuthUser admin() {
        return new AuthUser(1L, "admin", "管理员", 1L, Set.of("ADMIN"), Set.of(), "ALL", List.of(), List.of());
    }

    private AuthUser handler() {
        return user(Set.of("HANDLER"));
    }

    private AuthUser user(Set<String> roles) {
        return new AuthUser(2L, "lisi", "李四", 1L, roles, Set.of(), "DEPT_AND_CHILD", List.of(), List.of());
    }

    private FlowNode node(String key, String type, Set<String> roles, List<FieldPermission> permissions) {
        return new FlowNode(key, key, type, "NORMAL", roles, "OR", true, permissions);
    }

    private FlowDefinition flow(FlowNode node) {
        return new FlowDefinition(1L, "TEST", 1, node.key(), Map.of(node.key(), node),
                List.of(new FlowEdge(1L, node.key(), "closed", null, "提交", false, Set.of())));
    }
}
