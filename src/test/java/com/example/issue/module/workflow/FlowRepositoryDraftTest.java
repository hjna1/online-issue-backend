package com.example.issue.module.workflow;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FlowRepositoryDraftTest {

    private JdbcTemplate jdbc;
    private FlowRepository repository;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        repository = new FlowRepository(jdbc, new FlowValidator());
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
    }

    @Test
    void shouldRejectSavingPublishedFlow() {
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("PUBLISHED");
        BizException ex = assertThrows(BizException.class,
                () -> repository.saveDraft(1L, validDraft()));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectEmptyNodes() {
        draftStatus();
        FlowDraftRequest request = new FlowDraftRequest("submit", List.of(), List.of());
        BizException ex = assertThrows(BizException.class, () -> repository.saveDraft(2L, request));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectDuplicateNodeKeys() {
        draftStatus();
        FlowNode submit = node("submit", "START", "NORMAL");
        FlowDraftRequest request = new FlowDraftRequest("submit", List.of(submit, submit), List.of());
        BizException ex = assertThrows(BizException.class, () -> repository.saveDraft(2L, request));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectMissingStartNode() {
        draftStatus();
        FlowDraftRequest request = new FlowDraftRequest("ghost",
                List.of(node("submit", "START", "NORMAL")), List.of());
        BizException ex = assertThrows(BizException.class, () -> repository.saveDraft(2L, request));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectEdgeToMissingNode() {
        draftStatus();
        FlowDraftRequest request = new FlowDraftRequest("submit",
                List.of(node("submit", "START", "NORMAL")),
                List.of(new FlowEdge(0L, "submit", "ghost", null, "提交", false, Set.of())));
        BizException ex = assertThrows(BizException.class, () -> repository.saveDraft(2L, request));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldRejectSelfLoopEdge() {
        draftStatus();
        FlowDraftRequest request = new FlowDraftRequest("submit",
                List.of(node("submit", "START", "NORMAL")),
                List.of(new FlowEdge(0L, "submit", "submit", null, "提交", false, Set.of())));
        BizException ex = assertThrows(BizException.class, () -> repository.saveDraft(2L, request));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
    }

    @Test
    void shouldReplaceNodesAndEdgesOnValidDraft() {
        draftStatus();
        repository.saveDraft(2L, validDraft());
        verify(jdbc).update(eq("UPDATE cfg_flow_definition SET start_node = ? WHERE id = ?"), eq("submit"), eq(2L));
        verify(jdbc).update(eq("DELETE FROM cfg_flow_edge WHERE flow_id = ?"), eq(2L));
        verify(jdbc).update(eq("DELETE FROM cfg_flow_node WHERE flow_id = ?"), eq(2L));
        // 1 次更新 start_node + 2 次删除 + 3 个节点插入 + 2 条连线插入
        verify(jdbc, times(8)).update(anyString(), any(Object[].class));
    }

    private void draftStatus() {
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("DRAFT");
    }

    private FlowDraftRequest validDraft() {
        FlowNode submit = node("submit", "START", "NORMAL");
        FlowNode handle = new FlowNode("handle", "处理", "TASK", "NORMAL", Set.of("HANDLER"), "OR", true,
                List.of(new FieldPermission("description", "RW", true)));
        FlowNode closed = node("closed", "END", null);
        FlowEdge edge1 = new FlowEdge(0L, "submit", "handle", null, "提交", false, Set.of());
        FlowEdge edge2 = new FlowEdge(0L, "handle", "closed", null, "完成", false, Set.of());
        return new FlowDraftRequest("submit", List.of(submit, handle, closed), List.of(edge1, edge2));
    }

    private FlowNode node(String key, String type, String category) {
        return new FlowNode(key, key, type, category, Set.of("HANDLER"), "OR", false, List.of());
    }
}
