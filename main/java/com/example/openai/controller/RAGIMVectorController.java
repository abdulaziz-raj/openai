package com.example.openai.controller;

import com.example.openai.service.VectorService;
import org.springframework.ai.document.Document;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
public class RAGIMVectorController {

    private final VectorService vectorService;

    // Constructor injection passes the service to the controller
    public RAGIMVectorController(VectorService vectorService) {
        this.vectorService = vectorService;
    }

    @PostMapping("/ingest")
    public String ingest() {
        //vectorService.ingestStaticData();
        vectorService.ingestDocumentData();
        return "Successfully generated embeddings and loaded documents into memory!";
    }

    @GetMapping("/search")
    public List<String> search(@RequestParam(value = "query", defaultValue = "databases") String query) {
        List<Document> results = vectorService.queryStore(query);

        // Extract text payloads from matched documents
        return results.stream()
                .map(Document::getText)
                .toList();
    }
}
