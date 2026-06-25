package com.example.openai.workbench.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RulesetVersion(String id, String version, String productName, String jurisdiction, String kind,
                              List<String> disabledBaseRuleIds, String effectiveDate, String status,
                              List<CaptureFieldDto> captureSchema, List<RuleDto> rules) {}
