package com.example.issue.module.issue.dto;

import java.util.Map;

public final class IssueRequests {

    private IssueRequests() {
    }

    public record CreateIssueRequest(String templateCode, String title, Map<String, Object> fields) {
    }

    public record TransitionRequest(Long edgeId, String buttonLabel,
                                    Map<String, Object> fields, String requestId) {
    }

    public record TransferRequest(long targetUserId, String comment) {
    }
}
