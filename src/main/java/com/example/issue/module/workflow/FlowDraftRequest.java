package com.example.issue.module.workflow;

import java.util.List;

import com.example.issue.module.workflow.FlowModel.FlowEdge;
import com.example.issue.module.workflow.FlowModel.FlowNode;

/** 流程草稿保存请求体（来自前端流程编排画布）。 */
public record FlowDraftRequest(String startNode, List<FlowNode> nodes, List<FlowEdge> edges) {
}
