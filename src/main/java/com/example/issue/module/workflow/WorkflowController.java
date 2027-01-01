package com.example.issue.module.workflow;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.Result;
import com.example.issue.security.AuthUser;
import com.example.issue.security.PermissionService;

@RestController
@RequestMapping("/api/config")
public class WorkflowController {

    private final JdbcTemplate jdbc;
    private final FlowRepository flowRepository;
    private final PermissionService permissionService;

    public WorkflowController(JdbcTemplate jdbc, FlowRepository flowRepository,
                              PermissionService permissionService) {
        this.jdbc = jdbc;
        this.flowRepository = flowRepository;
        this.permissionService = permissionService;
    }

    @GetMapping("/flows")
    public Result<List<Map<String, Object>>> definitions(AuthUser user) {
        permissionService.requirePermission(user, "config:view");
        return Result.ok(flowRepository.listDefinitions());
    }

    @GetMapping("/flows/{id}")
    public Result<FlowModel.FlowDefinition> definition(AuthUser user, @PathVariable long id) {
        permissionService.requirePermission(user, "config:view");
        return Result.ok(flowRepository.loadFlow(id));
    }

    @PostMapping("/flows/{id}/draft")
    public Result<Map<String, Object>> createDraft(AuthUser user, @PathVariable long id) {
        permissionService.requirePermission(user, "config:flow:edit");
        return Result.ok(Map.of("flowId", flowRepository.createDraftFrom(id)));
    }

    @PutMapping("/flows/{id}")
    public Result<Map<String, Object>> saveDraft(AuthUser user, @PathVariable long id,
                                                 @RequestBody FlowDraftRequest request) {
        permissionService.requirePermission(user, "config:flow:edit");
        flowRepository.saveDraft(id, request);
        return Result.ok(Map.of("flowId", id));
    }

    @PostMapping("/flows/{id}/publish")
    public Result<Map<String, Object>> publish(AuthUser user, @PathVariable long id) {
        permissionService.requirePermission(user, "config:flow:edit");
        flowRepository.publish(id, user);
        return Result.ok(Map.of("flowId", id, "status", "PUBLISHED"));
    }

    @GetMapping("/fields")
    public Result<List<Map<String, Object>>> fields(AuthUser user) {
        permissionService.requirePermission(user, "config:view");
        return Result.ok(jdbc.queryForList("SELECT * FROM cfg_field ORDER BY created_at, id"));
    }

    @PostMapping("/fields")
    public Result<Map<String, Object>> saveField(AuthUser user, @RequestBody Map<String, Object> body) {
        permissionService.requirePermission(user, "config:field:edit");
        String key = String.valueOf(body.get("fieldKey"));
        String label = String.valueOf(body.get("label"));
        String widget = String.valueOf(body.get("widgetType"));
        jdbc.update("INSERT INTO cfg_field (field_key, label, widget_type, dict_code, validation) "
                        + "VALUES (?, ?, ?, ?, '{}'::jsonb) ON CONFLICT (field_key) DO UPDATE SET "
                        + "label = EXCLUDED.label, widget_type = EXCLUDED.widget_type, updated_at = now()",
                key, label, widget, body.get("dictCode"));
        return Result.ok(Map.of("fieldKey", key));
    }

    @GetMapping("/templates")
    public Result<List<Map<String, Object>>> templates(AuthUser user) {
        permissionService.requirePermission(user, "config:view");
        return Result.ok(jdbc.queryForList("SELECT * FROM cfg_template ORDER BY id"));
    }

    @GetMapping("/dicts")
    public Result<List<Map<String, Object>>> dicts(AuthUser user) {
        permissionService.requirePermission(user, "config:view");
        return Result.ok(jdbc.queryForList("SELECT * FROM cfg_dict ORDER BY id"));
    }
}
