package com.teambaki.pulsegrid.controller;

import com.teambaki.pulsegrid.dto.SopDtos.SopIngestRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryResponse;
import com.teambaki.pulsegrid.entity.SopDocument;
import com.teambaki.pulsegrid.service.SopRagService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sops")
public class SopController {

    private final SopRagService sopService;

    public SopController(SopRagService sopService) {
        this.sopService = sopService;
    }

    @GetMapping
    public ResponseEntity<List<SopDocument>> list() {
        return ResponseEntity.ok(sopService.listDocuments());
    }

    @PostMapping
    public ResponseEntity<SopDocument> ingest(@Valid @RequestBody SopIngestRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sopService.ingestDocument(req));
    }

    @PostMapping("/query")
    public ResponseEntity<SopQueryResponse> query(@Valid @RequestBody SopQueryRequest req) {
        return ResponseEntity.ok(sopService.query(req));
    }
}
