package com.example.openai.workbench.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RuleDto(String id, String type, String description, List<String> inputs,
                      ConditionDto when, OutcomeDto then, String confidence, String status) {}
