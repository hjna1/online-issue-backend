package com.example.issue.module.meta;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.Result;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowRepository;

/**
 * 表单与人员元数据：仅要求登录，供普通用户在建单/处理时渲染动态表单。
 */
@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final FormMetaService formMetaService;
    private final FlowRepository flowRepository;

    public MetaController(FormMetaService formMetaService, FlowRepository flowRepository) {
        this.formMetaService = formMetaService;
        this.flowRepository = flowRepository;
    }

    @GetMapping("/form")
    public Result<Map<String, Object>> form(@RequestParam(required = false) String templateCode) {
        Map<String, Object> template = formMetaService.findTemplate(templateCode);
        long flowId = formMetaService.resolveFlowId(templateCode);
        FlowDefinition flow = flowRepository.loadFlow(flowId);
        String startNode = flow.startNode();
        FlowNode node = flow.node(startNode);
        List<Map<String, Object>> fields = formMetaService.nodeFields(flow, startNode);
        Long templateId = template == null ? null : ((Number) template.get("id")).longValue();
        formMetaService.applyTemplateFields(fields, templateId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("template", template);
        data.put("nodeKey", startNode);
        data.put("nodeName", node == null ? startNode : node.name());
        data.put("fields", fields);
        data.put("templates", formMetaService.listTemplates());
        return Result.ok(data);
    }

    @GetMapping("/users")
    public Result<List<Map<String, Object>>> users() {
        return Result.ok(formMetaService.listUserOptions());
    }
}
