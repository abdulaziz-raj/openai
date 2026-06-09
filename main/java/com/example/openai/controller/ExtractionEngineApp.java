package com.example.openai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.core.io.InputStreamResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;


@RestController
@RequestMapping("/termlife_api")
public class ExtractionEngineApp {

    private final ChatClient eAppChatClientAdvanced;

    public ExtractionEngineApp(ChatClient.Builder chatClientBuilder, ChatMemory chatMemory){
        Advisor loggerAdvisor = new SimpleLoggerAdvisor();
        Advisor memoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
        this.eAppChatClientAdvanced = chatClientBuilder
                .defaultAdvisors(List.of(loggerAdvisor, memoryAdvisor))
                .build();
    }


    @GetMapping("/convert")
    public void generateJsonSchemaFromPdf(@RequestParam("message") String message)  throws Exception {
        // Path to a test PDF file on your local machine
        File pdfFile = new File("src/main/resources/Sample_Insurance_eApp_lite.pdf");

        if (pdfFile.exists()) {
            // Convert the standard File stream into a MultipartFile wrapper
            try (FileInputStream input = new FileInputStream(pdfFile)) {
                MultipartFile multipartFile = new MockMultipartFile(
                        "file",
                        pdfFile.getName(),
                        "application/pdf",
                        input
                );

                System.out.println("Processing local PDF and generating schema...");

                // 1. Read text from the PDF file
                PagePdfDocumentReader pdfReader = new PagePdfDocumentReader(
                        new InputStreamResource(multipartFile.getInputStream())
                );
                List<Document> documents = pdfReader.read();
                String pdfTextContent = documents.stream()
                        .map(Document::getText)
                        .collect(Collectors.joining("\n"));

                // 2. Direct the model to generate a raw JSON Schema structure
                String resultSchema = this.eAppChatClientAdvanced.prompt()
                        .user(uSpec -> uSpec
                                .text("""
                              Analyze the text layout and data fields present in this PDF document.
                              Generate a valid JSON Schema that models the keys and structures found.
                              Return ONLY the raw JSON Schema block without markdown text or surrounding backticks.
                              
                              PDF Content:
                              {pdfText}
                              """)
                                .param("pdfText", pdfTextContent)
                        )
                        .call()
                        .content(); // Returns the raw JSON Schema String

                System.out.println("--- Generated JSON Schema Output ---");
                System.out.println(resultSchema);
                Path path = Path.of("src/main/resources/Sample_Insurance_eApp_lite.JSON");
                Files.createDirectories(path.getParent());
                Files.writeString(path, resultSchema);
            }

        } else {
            System.out.println("Skipping automated run: sample.pdf not found in src/main/resources/");
        }
    }

}


