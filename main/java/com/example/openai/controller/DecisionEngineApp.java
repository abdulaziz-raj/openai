package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.core.io.InputStreamResource;
import org.springframework.ai.document.Document;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;


@RestController
@RequestMapping("/termlife_api")
public class DecisionEngineApp {

    private final ChatClient eAppChatClientAdvanced;

    public DecisionEngineApp(ChatClient.Builder chatClientBuilder, ChatMemory chatMemory){
        Advisor loggerAdvisor = new SimpleLoggerAdvisor();
        Advisor memoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
        this.eAppChatClientAdvanced = chatClientBuilder
                .defaultAdvisors(List.of(loggerAdvisor, memoryAdvisor))
                .defaultSystem("""
                        You are an insurance agent, your job is to capture all data that is part of the
                        JSON Schema and strictly validate the custom x-rules to validate the input data.
                        Please make sure you ask one question at a time to capture all the data that is
                        part of the JSON Schema:
                {
                    "$schema": "https://json-schema.org/draft/2020-12/schema",
                        "title": "ApplicationForIndividualLifeInsurancePart1",
                        "type": "object",
                        "properties": {
                    "insuredInformation": {
                        "type": "object",
                                "title": "Insured Information",
                                "description": "Section containing personal and coverage details for the insured",
                                "required": ["firstName", "lastName", "dateOfBirth"],
                        "properties": {
                            "firstName": {
                                "type": "string",
                                        "description": "Insured's first name (letters, spaces, hyphens, apostrophes allowed)",
                                        "minLength": 1,
                                        "maxLength": 50,
                                        "x-rules": [
                                "Must contain only letters, spaces, hyphens, or apostrophes",
                                        "Must not contain titles such as Mr, Mrs, Dr",
                                        "Must not be a placeholder such as Test, Unknown, or N/A"
                    ]
                            },
                            "middleName": {
                                "type": "string",
                                        "description": "Insured's middle name or initial (optional)",
                                        "minLength": 1,
                                        "maxLength": 50,
                                        "x-rules": [
                                "Must contain only letters, spaces, hyphens, or apostrophes",
                                        "Must not contain titles such as Mr, Mrs, Dr",
                                        "Must not be a placeholder such as Test, Unknown, or N/A"
                    ]
                            },
                            "lastName": {
                                "type": "string",
                                        "description": "Insured's last name (letters, spaces, hyphens, apostrophes allowed)",
                                        "minLength": 1,
                                        "maxLength": 50,
                                        "x-rules": [
                                "Must contain only letters, spaces, hyphens, or apostrophes",
                                        "Must not contain titles such as Mr, Mrs, Dr",
                                        "Must not be a placeholder such as Test, Unknown, or N/A"
                    ]
                            },
                            "dateOfBirth": {
                                "type": "string",
                                        "format": "date",
                                        "description": "Insured's date of birth in YYYY-MM-DD format",
                                        "x-rules": [
                                "Policyholder must be at least 18 years old",
                                        "Date must not be in the future",
                                        "Date must be a real calendar date"
                    ]
                            },
                            "maritalStatus": {
                                "type": "string",
                                        "description": "Marital status of the insured",
                                        "enum": ["Single", "Married", "Divorced", "Widowed", "Separated", "Domestic Partnership", "Other"]
                            },
                            "beneficiary": {
                                "type": "object",
                                        "description": "Primary beneficiary details",
                                        "required": ["name"],
                                "properties": {
                                    "name": {
                                        "type": "string",
                                                "description": "Beneficiary full name",
                                                "minLength": 1,
                                                "maxLength": 100
                                    },
                                    "relation": {
                                        "type": "string",
                                                "description": "Relationship of the beneficiary to the insured",
                                                "enum": ["Spouse", "Child", "Parent", "Sibling", "Friend", "Other"],
                                        "x-rules": [
                                        "If Maritial Status if Single or Widowed or Other, relation can not be Spouse",
                        ]
                                    }
                                },
                                "additionalProperties": false
                            },
                            "occupation": {
                                "type": "string",
                                        "description": "Insured's occupation",
                                        "minLength": 1,
                                        "maxLength": 100
                            },
                            "income": {
                                "type": "number",
                                        "description": "Insured's income (annual, in policy currency)",
                                        "minimum": 0
                            },
                            "premiumSource": {
                                "type": "string",
                                        "description": "Source of premium payment",
                                        "enum": ["Salary", "Savings", "Investment", "Gift", "Loan", "Other"],
                                "x-rules": [
                                "If Occupation is Retired and income is less than 60,000, premiumSource can not be Salary"
                    ]
                            },
                            "totalCoverage": {
                                "type": "number",
                                        "description": "Requested total coverage amount (policy currency)",
                                        "minimum": 0,
                                        "x-rules": [
                                "If income is less than 60,000 and coverage requested is more than 20 times of salary, additional financial justification required, flag as Portential Fraud",
                                        "If income is less than 40,000 and Coverage is more than $10M and beneficiary relation is unrelated person, than flag as Fraud"
                    ]
                            },
                            "term": {
                                "type": "integer",
                                        "description": "Term length in years",
                                        "minimum": 1,
                                        "x-rules": [
                                "If age is greater that 72, and policy term is more that 20 years, possible suitability concern"
                    ]
                            }
                        },
                        "additionalProperties": false
                    }
                },
                    "required": ["insuredInformation"],
                    "additionalProperties": false
                }"""
        ).build();
    }

    @GetMapping("/eapp")
    public org.springframework.http.ResponseEntity<String> chat(@RequestParam("message") String message) {

        return org.springframework.http.ResponseEntity.ok(eAppChatClientAdvanced
                .prompt()
                .user(message)
                .call()
                .content());
    }
}


