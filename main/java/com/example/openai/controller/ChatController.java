package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.*;




@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatClient chatClient;

    public ChatController(ChatClient.Builder chatClientBuilder){
        this.chatClient = chatClientBuilder
                .defaultSystem("""
                        You are an HR assistant, your jobs is to provide answers to HR related
                        questions. Such as leave policies, payroll policies, working hours
                        benefits and code of conduct. If the user asks you anything
                        outside of these topics please inform the user that you can
                        only assist with queries related to HR policies.
                        """)
                .build();
    }

    String promptTemplate =
            """ 
            A customer named {customerName} sent the following message:
            "{customerMessage}"

            Write a polite and helpful email response addressing the issue.
            Maintain a professional tone and provide reassurance.

            Respond as if you are writing the email body only. Do not include subject and signature.
            """;

    @GetMapping("/chat")
    public String chat(@RequestParam("message") String message) {
        return chatClient
                .prompt()
                .user(message)
                .call()
                .content();
    }

    @GetMapping("/email")
    public String emailResponse(@RequestParam("customerName") String customerName,
                                @RequestParam("customerMessage") String customerMessage) {
        return chatClient
                .prompt()
                .user(promptTemplateSpec ->
                        promptTemplateSpec.text(promptTemplate)
                                .param("customerName", customerName)
                                .param("customerMessage", customerMessage)
                )
                .call()
                .content();
    }
}


