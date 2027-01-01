package com.example.issue.module.issue;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.PageResult;
import com.example.issue.common.Result;
import com.example.issue.module.issue.dto.IssueRequests.CreateIssueRequest;
import com.example.issue.module.issue.dto.IssueRequests.TransferRequest;
import com.example.issue.module.issue.dto.IssueRequests.TransitionRequest;
import com.example.issue.security.AuthUser;

@RestController
@RequestMapping("/api/issues")
public class IssueController {

    private final IssueService service;

    public IssueController(IssueService service) {
        this.service = service;
    }

    @GetMapping
    public Result<PageResult<Map<String, Object>>> list(AuthUser user,
                                                        @RequestParam(required = false) String status,
                                                        @RequestParam(required = false) String priority,
                                                        @RequestParam(required = false) String keyword,
                                                        @RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return Result.ok(service.list(user, status, priority, keyword, page, size));
    }

    @PostMapping
    public Result<Map<String, Object>> create(AuthUser user, @RequestBody CreateIssueRequest request) {
        return Result.ok(service.create(user, request));
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(AuthUser user, @PathVariable long id) {
        return Result.ok(service.detail(user, id));
    }

    @PostMapping("/{id}/transition")
    public Result<Map<String, Object>> transition(AuthUser user, @PathVariable long id,
                                                  @RequestBody TransitionRequest request) {
        return Result.ok(service.transition(user, id, request));
    }

    @PostMapping("/{id}/reject")
    public Result<Map<String, Object>> reject(AuthUser user, @PathVariable long id,
                                              @RequestBody(required = false) Map<String, String> body) {
        String comment = body == null ? null : body.get("comment");
        return Result.ok(service.reject(user, id, comment));
    }

    @PostMapping("/{id}/transfer")
    public Result<Map<String, Object>> transfer(AuthUser user, @PathVariable long id,
                                                @RequestBody TransferRequest request) {
        return Result.ok(service.transfer(user, id, request));
    }
}
