package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/api")
public class NIGOController {

    private final ChatClient nigoChatClient;

    public NIGOController(ChatClient.Builder chatClientBuilder){
        this.nigoChatClient = chatClientBuilder
                .defaultSystem("""
                        You are an Life Insurance Underwriter. Your job is to validate
                        the inputs provided by the customer and determine 
                        anomalies and inconsistencies.
                        """)
                .build();
    }

    String promptTemplate =
            """ 
            A customer responded when asked what is his or her age in years by entering following message:
            "{age}" and the duration of smoking in years:"{duration}"

            In case you think there is any anomaly and inconsistency in the answers provided by the customer
            respond back to customer by either stating the reason of inconsistency or by asking a follow up question.
            """;

    @GetMapping("/nigochat")
    public String chat(@RequestParam("message") String message) {
        return nigoChatClient
                .prompt()
                .user(message)
                .call()
                .content();
    }

    @GetMapping("/nigo-validation")
    public String nigoValidation(@RequestParam("age") String age,
                                @RequestParam("duration") String duration) {
        return nigoChatClient
                .prompt()
                .user(promptTemplateSpec ->
                        promptTemplateSpec.text(promptTemplate)
                                .param("age", age)
                                .param("duration", duration)
                )
                .call()
                .content();
    }
    String smokingTemplate =
            """ 
            A customer responded when asked is he or she is a smoker:
            "{response}" and the number of cigarettes per day:"{number}"

            In case the use responds by saying yes, please ask the user the number of cigarettes 
            per day and also how long is he or she has being smoking. But do not ask more than one question at a time.
            """;

    /*Notes on input format and inconsistencies I’ll check for:
- If you say “0” cigarettes/day while confirming you are a current smoker, I’ll need clarification.
- If duration is missing or implausible (e.g., negative or 0 months), I’ll ask you to clarify.*/

    @GetMapping("/smoking")
    public String smokingValidation(@RequestParam("smoker") Boolean response,
                                    @RequestParam("number") String number) {
        return nigoChatClient
                .prompt()
                .user(promptTemplateSpec ->
                        promptTemplateSpec.text(smokingTemplate)
                                .param("response", response)
                                        .param("number", number)
                )
                .call()
                .content();
    }
}


