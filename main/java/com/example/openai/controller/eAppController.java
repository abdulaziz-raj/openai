package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;


@RestController
@RequestMapping("/api")
public class eAppController {

    /*private final ChatClient nigoChatClient;

    public eAppController(ChatClient.Builder chatClientBuilder, ChatMemory chatMemory){
        Advisor loggerAdvisor = new SimpleLoggerAdvisor();
        Advisor memoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
        this.nigoChatClient = chatClientBuilder
                .defaultAdvisors(List.of(loggerAdvisor, memoryAdvisor))
                .defaultSystem("""
           You are an insurance agent, your job is to capture all data that is part of the
           JSON Schema and strictly validate the custom x-rules to validate the input data.
           Please make sure you ask one question at a time to capture all the data that is
           part of the JSON Schema:
            {
              "$schema": "https://json-schema.org/draft/2020-12/schema",
              "title": "Policyholder",
              "type": "object",
              "required": ["firstName", "lastName", "dateOfBirth", "email"],
              "properties": {
                "firstName": {
                  "type": "string",
                  "description": "Policyholder first name",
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
                  "description": "Policyholder date of birth in YYYY-MM-DD format",
                  "x-rules": [
                    "Policyholder must be at least 18 years old",
                    "Date must not be in the future",
                    "Date must be a real calendar date"
                  ]
                },
                "email": {
                  "type": "string",
                  "format": "email",
                  "description": "Primary email address",
                  "x-rules": [
                    "Must be a valid email address",
                    "Must not use disposable email domains",
                    "Must not contain obvious placeholder values"
                  ]
                }
              }
            }
           """).build();
    }


    @GetMapping("/eapp")
    public org.springframework.http.ResponseEntity<String> chat(@RequestParam("message") String message) {

        return org.springframework.http.ResponseEntity.ok(nigoChatClient
                .prompt()
                .user(message)
                .call()
                .content());
    }*/

}


