package com.teambaki.pulsegrid.service;

import com.teambaki.pulsegrid.dto.SopDtos.Citation;
import com.teambaki.pulsegrid.dto.SopDtos.SopIngestRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryResponse;
import com.teambaki.pulsegrid.dto.SopDtos.StructuredTriage;
import com.teambaki.pulsegrid.entity.SopDocument;
import com.teambaki.pulsegrid.repository.SopDocumentRepository;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

/**
 * Coordinates SOP indexing and cited RAG queries via Python FastAPI worker,
 * falling back to local grounded sentence scoring when running standalone/offline.
 */
@Service
public class SopRagService {

    private static final Logger log = LoggerFactory.getLogger(SopRagService.class);

    private final SopDocumentRepository sopRepository;
    private final RestClient restClient;

    public SopRagService(
        SopDocumentRepository sopRepository,
        @Value("${pulsegrid.ai-worker.url:http://localhost:8001}") String aiWorkerUrl
    ) {
        this.sopRepository = sopRepository;
        // Uvicorn expects HTTP/1.1. An h2c upgrade can leave the first POST without its body.
        HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(requests).baseUrl(aiWorkerUrl).build();
    }

    @Transactional(readOnly = true)
    public List<SopDocument> listDocuments() {
        return sopRepository.findAll();
    }

    @Transactional
    public SopDocument ingestDocument(SopIngestRequest req) {
        String docKey = "sop-" + UUID.randomUUID().toString().substring(0, 8);
        String category = (req.category() != null && !req.category().isBlank()) ? req.category().trim() : "CLINICAL_SOP";
        int chunkCount = Math.max(1, (int) Math.ceil(req.content().length() / 420.0));

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> workerRes = restClient.post()
                .uri("/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                    "document_id", docKey,
                    "title", req.title().trim(),
                    "category", category,
                    "content", req.content().trim()
                ))
                .retrieve()
                .body(Map.class);
            if (workerRes != null && workerRes.get("chunkCount") instanceof Number n) {
                chunkCount = n.intValue();
            }
        } catch (Exception ex) {
            log.warn("AI worker unreachable during ingest ({}), persisting locally for edge fallback", ex.getMessage());
        }

        SopDocument doc = new SopDocument(docKey, req.title().trim(), category, req.content().trim(), chunkCount, "READY");
        return sopRepository.save(doc);
    }

    @Transactional(readOnly = true)
    public SopQueryResponse query(SopQueryRequest req) {
        int topK = req.topK() != null ? req.topK() : 3;
        try {
            SopQueryResponse remote = restClient.post()
                .uri("/query")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("question", req.question(), "top_k", topK))
                .retrieve()
                .body(SopQueryResponse.class);
            if (remote != null) {
                return new SopQueryResponse(remote.answer(), remote.citations(), remote.structuredTriage(), "fastapi-rag");
            }
        } catch (Exception ex) {
            log.warn("AI worker unreachable during query ({}), using local grounded fallback", ex.getMessage());
        }

        return localGroundedQuery(req.question(), topK);
    }

    public boolean isAiWorkerUp() {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> res = restClient.get().uri("/health").retrieve().body(Map.class);
            return res != null && "up".equals(res.get("status"));
        } catch (Exception ex) {
            return false;
        }
    }

    private static final Set<String> STOPWORDS = Set.of(
        "the", "and", "for", "with", "that", "this", "what", "when", "how", "who",
        "which", "are", "was", "were", "from", "into", "should", "does", "can", "could",
        "would", "have", "has", "need", "give", "use", "about", "please"
    );

    private static final Map<String, String> SYNONYMS = Map.ofEntries(
        Map.entry("hypoxia", "oxygen"),
        Map.entry("spo2", "oxygen"),
        Map.entry("respiratory", "breathing"),
        Map.entry("breathless", "breathing"),
        Map.entry("breathlessness", "breathing"),
        Map.entry("cardiac", "heart"),
        Map.entry("myocardial", "heart"),
        Map.entry("diabetic", "insulin"),
        Map.entry("diabetes", "insulin"),
        Map.entry("glucose", "insulin"),
        Map.entry("ketoacidosis", "insulin"),
        Map.entry("diarrhea", "dehydration"),
        Map.entry("ors", "rehydration"),
        Map.entry("burns", "burn"),
        Map.entry("thermal", "burn"),
        Map.entry("hemorrhage", "bleeding")
    );

    private SopQueryResponse localGroundedQuery(String question, int topK) {
        Set<String> qTokens = tokenize(question);
        List<Citation> hits = new ArrayList<>();

        if (!qTokens.isEmpty()) {
            for (SopDocument doc : sopRepository.findAll()) {
                String[] sentences = doc.getContent().split("(?<=[.!?])\\s+");
                for (int idx = 0; idx < sentences.length; idx++) {
                    String sentence = sentences[idx].trim();
                    if (sentence.isEmpty()) continue;
                    Set<String> sTokens = tokenize(doc.getTitle() + " " + sentence);
                    long overlap = qTokens.stream().filter(sTokens::contains).count();
                    double score = (double) overlap / qTokens.size();
                    boolean hasSubject = qTokens.stream().filter(sTokens::contains)
                        .anyMatch(term -> !Set.of("critical", "high", "low", "medium", "urgent").contains(term));
                    if (hasSubject && score >= 0.2) {
                        hits.add(new Citation(doc.getDocKey(), doc.getTitle(), idx, Math.round(score * 1000.0) / 1000.0, sentence));
                    }
                }
            }
        }

        hits.sort(Comparator.comparingDouble(Citation::score).reversed());
        List<Citation> top = hits.stream().limit(topK).toList();
        if (top.isEmpty()) {
            return new SopQueryResponse(
                "No matching protocol found in uploaded documents.",
                List.of(),
                new StructuredTriage("UNKNOWN", "none", false, 0),
                "local-edge-fallback"
            );
        }

        Citation best = top.get(0);
        String combined = (question + " " + best.excerpt()).toLowerCase();
        String severity = (combined.contains("critical") || combined.contains("oxygen") || combined.contains("spo2")
            || combined.contains("hypoxia") || combined.contains("cardiac") || combined.contains("bleeding"))
            ? "CRITICAL"
            : ((combined.contains("high") || combined.contains("insulin") || combined.contains("dehydration") || combined.contains("diarrhea"))
                ? "HIGH"
                : "MEDIUM");

        String item = "general_medical_kit";
        if (combined.contains("oxygen") || combined.contains("spo2") || combined.contains("hypoxia")) {
            item = "oxygen_cylinders";
        } else if (combined.contains("insulin") || combined.contains("diabetic") || combined.contains("glucose")) {
            item = "insulin_vials";
        } else if (combined.contains("oral_rehydration_salts") || combined.contains("rehydration") || combined.contains("diarrhea") || combined.contains("ors")) {
            item = "oral_rehydration_salts";
        } else if (combined.contains("sterile_dressings") || combined.contains("burn")) {
            item = "sterile_dressings";
        } else if (combined.contains("blood") || combined.contains("hemorrhage")) {
            item = "blood_units";
        } else if (combined.contains("antibiotic")) {
            item = "antibiotics";
        }

        return new SopQueryResponse(
            "Based on " + best.documentTitle() + " (chunk #" + best.chunkIndex() + "): " + best.excerpt(),
            top,
            new StructuredTriage(severity, item, true, top.size()),
            "local-edge-fallback"
        );
    }

    private static Set<String> tokenize(String text) {
        return Arrays.stream(text.toLowerCase().split("[^a-z0-9]+"))
            .filter(t -> t.length() >= 3 && !STOPWORDS.contains(t))
            .map(t -> SYNONYMS.getOrDefault(t, t))
            .collect(Collectors.toSet());
    }
}
