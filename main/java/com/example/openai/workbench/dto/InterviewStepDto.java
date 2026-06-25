package com.example.openai.workbench.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Engine state from the workbench POST /rulesets/:id/interview-step. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InterviewStepDto(
        String status,               // "question" | "decision"
        String outcome,              // when decision: decline|refer|eligible|manual_review
        List<FiredRule> firedRules,
        List<FieldDto> pendingFields // info still needed to determine eligibility
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FieldDto(String id, String label, String datatype, List<String> options) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FiredRule(String id, String type, String action, String description) {}
}
