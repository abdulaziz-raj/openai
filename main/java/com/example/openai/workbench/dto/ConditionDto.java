package com.example.openai.workbench.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ConditionDto(String field, String op, Object value, List<ConditionDto> all, List<ConditionDto> any) {}
