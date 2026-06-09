package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.*;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class ChatMemoryController {
    private final ChatClient chatClient;

    public ChatMemoryController(ChatClient.Builder chatClientBuilder, ChatMemory chatMemory){
        Advisor loggerAdvisor = new SimpleLoggerAdvisor();
        Advisor memoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
        this.chatClient = chatClientBuilder
                .defaultAdvisors(List.of(loggerAdvisor, memoryAdvisor))
                .build();
    }

    @GetMapping("/chat-memory")
    public org.springframework.http.ResponseEntity<String> chatMemory(@RequestParam("message") String message) {
        return org.springframework.http.ResponseEntity.ok(chatClient.prompt().user(message).call().content());
    }

}
