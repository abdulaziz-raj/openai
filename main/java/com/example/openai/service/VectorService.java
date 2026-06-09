package com.example.openai.service;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class VectorService {

    private final VectorStore vectorStore;

    // Constructor injection
    public VectorService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    // Ingest data into the volatile in-memory database
    public void ingestStaticData() {
        List<Document> documents = List.of(
                new Document("Spring AI makes integrating LLMs into Enterprise Java apps incredibly easy.", Map.of("topic", "java")),
                new Document("In-memory vector databases like SimpleVectorStore are volatile and clear on restarts.", Map.of("topic", "databases")),
                new Document("The capital of France is Paris, famous for the Eiffel Tower.", Map.of("topic", "geography")),
                new Document("Sabyasachi is an Enterprise Architect in Accenture.", Map.of("topic", "Sabyasachi"))
        );

        vectorStore.add(documents);
    }

    // Ingest Document into the volatile in-memory database
    public void ingestDocumentData() {
        Resource resource = new FileSystemResource("src/main/resources/GroupInsuranceClaimsSOP.docx");
        // 2. Initialize the TikaDocumentReader with the resource
        TikaDocumentReader tikaReader = new TikaDocumentReader(resource);
        // 3. Extract and get the list containing the Spring AI Document object
        List<Document> documents = tikaReader.get();
        vectorStore.add(documents);
    }

    // Ingest Document into the volatile in-memory database
    public String getDocumentContent() {
        Resource resource = new FileSystemResource("src/main/resources/GroupInsuranceClaimsSOP.docx");
        // 2. Initialize the TikaDocumentReader with the resource
        TikaDocumentReader tikaReader = new TikaDocumentReader(resource);
        return tikaReader.toString();
    }

    // Search the database using vector cosine similarity
    public List<Document> queryStore(String queryText) {
        SearchRequest searchRequest = SearchRequest.builder()
                .query(queryText)
                .topK(2) // Limit results to the top 2 best matches
                .similarityThreshold(0.5) // Filter out weak matches
                .build();

        return vectorStore.similaritySearch(searchRequest);
    }
}
