package com.example.openai.workbench.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RulesetSummary(String id, String version, String productName, String status,
                             String effectiveDate, String jurisdiction, String kind) {}
