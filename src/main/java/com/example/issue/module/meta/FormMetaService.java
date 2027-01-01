package com.example.issue.module.meta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.example.issue.common.BizException;
import com.example.issue.common.ErrorCode;
import com.example.issue.module.workflow.FlowModel.FieldPermission;
import com.example.issue.module.workflow.FlowModel.FlowDefinition;
import com.example.issue.module.workflow.FlowModel.FlowNode;
import com.example.issue.module.workflow.FlowRepository;

/**
 * 表单元数据：把字段库、字典、节点字段权限组装成前端动态表单可直接渲染的结构。
 */
@Service
public class FormMetaService {

    private final JdbcTemplate jdbc;
    private final FlowRepository flowRepository;

    public FormMetaService(JdbcTemplate jdbc, FlowRepository flowRepository) {
        this.jdbc = jdbc;
        this.flowRepository = flowRepository;
    }

    /** 模板编码为空时取默认流程最新已发布版本；否则取模板绑定的流程版本。 */
    public long resolveFlowId(String templateCode) {
        if (templateCode == null || templateCode.isBlank()) {
            return flowRepository.latestPublishedFlowId("ONLINE_ISSUE");
        }
        List<Map<String, Object>> templates = jdbc.queryForList(
                "SELECT flow_code, flow_version FROM cfg_template WHERE code = ? AND status = 'ACTIVE'",
                templateCode);
        if (templates.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "模板不存在：" + templateCode);
        }
        Map<String, Object> template = templates.get(0);
        String flowCode = String.valueOf(template.get("flow_code"));
        Object version = template.get("flow_version");
        if (version == null) {
            return flowRepository.latestPublishedFlowId(flowCode);
        }
        Long flowId = jdbc.queryForObject(
                "SELECT id FROM cfg_flow_definition WHERE code = ? AND version = ? AND status = 'PUBLISHED'",
                Long.class, flowCode, version);
        if (flowId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "模板绑定的流程版本未发布");
        }
        return flowId;
    }

    public Map<String, Object> findTemplate(String templateCode) {
        if (templateCode == null || templateCode.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, code, name, flow_code AS \"flowCode\", flow_version AS \"flowVersion\", "
                        + "issue_type_code AS \"issueTypeCode\" FROM cfg_template WHERE code = ? AND status = 'ACTIVE'",
                templateCode);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> listTemplates() {
        return jdbc.queryForList("SELECT id, code, name, flow_code AS \"flowCode\", flow_version AS \"flowVersion\", "
                + "issue_type_code AS \"issueTypeCode\" FROM cfg_template WHERE status = 'ACTIVE' ORDER BY id");
    }

    public List<Map<String, Object>> listUserOptions() {
        return jdbc.queryForList("SELECT id, username, display_name AS \"displayName\" "
                + "FROM sys_user WHERE status = 'ACTIVE' ORDER BY id");
    }

    /** 返回某节点可见的字段（含权限、必填、字典选项）；节点未配置字段权限时默认全部可写。 */
    public List<Map<String, Object>> nodeFields(FlowDefinition flow, String nodeKey) {
        List<FieldRow> rows = loadFieldRows();
        Map<String, List<Map<String, Object>>> dicts = loadDictOptions();
        FlowNode node = flow.node(nodeKey);
        Map<String, FieldPermission> permissions = new LinkedHashMap<>();
        if (node != null) {
            node.fieldPermissions().forEach(item -> permissions.put(item.fieldKey(), item));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        if (permissions.isEmpty()) {
            rows.forEach(row -> result.add(view(row, "RW", row.required(), dicts)));
            return result;
        }
        Map<String, FieldRow> byKey = new LinkedHashMap<>();
        rows.forEach(row -> byKey.put(row.fieldKey(), row));
        permissions.forEach((key, permission) -> {
            FieldRow row = byKey.get(key);
            if (row != null) {
                result.add(view(row, permission.permission(), permission.required(), dicts));
            }
        });
        return result;
    }

    /** 应用模板级默认值与必填覆盖（cfg_template_field）。 */
    public void applyTemplateFields(List<Map<String, Object>> fields, Long templateId) {
        if (templateId == null) {
            return;
        }
        Map<String, TemplateField> overrides = new HashMap<>();
        jdbc.query("SELECT field_key, default_value #>> '{}' AS default_value, required "
                        + "FROM cfg_template_field WHERE template_id = ?",
                rs -> {
                    overrides.put(rs.getString("field_key"), new TemplateField(
                            rs.getString("default_value"), rs.getBoolean("required")));
                }, templateId);
        for (Map<String, Object> field : fields) {
            TemplateField override = overrides.get(String.valueOf(field.get("fieldKey")));
            if (override == null) {
                continue;
            }
            if (override.defaultValue() != null) {
                field.put("defaultValue", override.defaultValue());
            }
            boolean required = Boolean.TRUE.equals(field.get("required")) || override.required();
            field.put("required", required);
        }
    }

    private List<FieldRow> loadFieldRows() {
        return jdbc.query("SELECT field_key, label, widget_type, dict_code, default_value #>> '{}' AS default_value, "
                        + "COALESCE((validation->>'required')::boolean, false) AS required, "
                        + "CASE WHEN validation->>'max' ~ '^[0-9]+$' THEN (validation->>'max')::int END AS max_length "
                        + "FROM cfg_field WHERE status = 'ACTIVE' ORDER BY id",
                (rs, rowNum) -> new FieldRow(
                        rs.getString("field_key"),
                        rs.getString("label"),
                        rs.getString("widget_type"),
                        rs.getString("dict_code"),
                        rs.getString("default_value"),
                        rs.getBoolean("required"),
                        rs.getObject("max_length") instanceof Integer max ? max : null));
    }

    private Map<String, List<Map<String, Object>>> loadDictOptions() {
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        jdbc.query("SELECT d.code AS dict_code, i.code, i.label FROM cfg_dict_item i "
                        + "JOIN cfg_dict d ON d.id = i.dict_id WHERE d.status = 'ACTIVE' "
                        + "ORDER BY d.code, i.sort_no, i.id",
                rs -> {
                    Map<String, Object> option = new LinkedHashMap<>();
                    option.put("code", rs.getString("code"));
                    option.put("label", rs.getString("label"));
                    result.computeIfAbsent(rs.getString("dict_code"), key -> new ArrayList<>()).add(option);
                });
        return result;
    }

    private Map<String, Object> view(FieldRow row, String permission, boolean required,
                                     Map<String, List<Map<String, Object>>> dicts) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("fieldKey", row.fieldKey());
        item.put("label", row.label());
        item.put("widgetType", row.widgetType());
        item.put("dictCode", row.dictCode());
        item.put("defaultValue", row.defaultValue());
        item.put("maxLength", row.maxLength());
        item.put("required", required);
        item.put("permission", permission);
        item.put("options", row.dictCode() == null
                ? List.of() : dicts.getOrDefault(row.dictCode(), List.of()));
        return item;
    }

    private record FieldRow(String fieldKey, String label, String widgetType, String dictCode,
                            String defaultValue, boolean required, Integer maxLength) {
    }

    private record TemplateField(String defaultValue, boolean required) {
    }
}
