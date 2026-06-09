package com.example.openai.controller;

import com.example.openai.advisor.TokenUsageAuditAdvisor;
import com.example.openai.tools.TimeTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

@RestController
@RequestMapping("/api")
public class TimeController {
    private final ChatClient chatClient;
    private final TimeTools timeTools;

    public TimeController(ChatClient.Builder chatClientBuilder, TimeTools timeTools){
        this.chatClient = chatClientBuilder
                .build();
        this.timeTools =timeTools;
    }

    @GetMapping("/localtime")
    public ResponseEntity<String> localTime(@RequestHeader("username") String username,
                                            @RequestParam("message") String message) {
        String answer = chatClient.prompt()
                .tools(timeTools)
                .advisors(a -> a.param(CONVERSATION_ID, username))
                .user(message)
                .call().content();

        return ResponseEntity.ok(answer);
    }
}