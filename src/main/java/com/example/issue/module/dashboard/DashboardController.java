package com.example.issue.module.dashboard;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.issue.common.Result;
import com.example.issue.security.AuthUser;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary(AuthUser user,
                                               @RequestParam(defaultValue = "ALL_RELATED") String scope) {
        return Result.ok(service.summary(user, scope));
    }

    @GetMapping("/distribution")
    public Result<Map<String, Object>> distribution(AuthUser user,
                                                    @RequestParam(defaultValue = "ALL_RELATED") String scope) {
        return Result.ok(service.distribution(user, scope));
    }

    @GetMapping("/trend")
    public Result<List<Map<String, Object>>> trend(AuthUser user,
                                                   @RequestParam(defaultValue = "ALL_RELATED") String scope,
                                                   @RequestParam(defaultValue = "30") int days) {
        return Result.ok(service.trend(user, scope, days));
    }

    @GetMapping("/efficiency")
    public Result<Map<String, Object>> efficiency(AuthUser user,
                                                  @RequestParam(defaultValue = "ALL_RELATED") String scope) {
        return Result.ok(service.efficiency(user, scope));
    }
}
