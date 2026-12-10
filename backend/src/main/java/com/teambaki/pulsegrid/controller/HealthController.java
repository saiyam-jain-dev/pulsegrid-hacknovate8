package com.teambaki.pulsegrid.controller;

import com.teambaki.pulsegrid.service.SopRagService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final SopRagService sopService;

    public HealthController(SopRagService sopService) {
        this.sopService = sopService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        boolean workerUp = sopService.isAiWorkerUp();
        return ResponseEntity.ok(Map.of(
            "status", "up",
            "service", "pulsegrid-backend",
            "aiWorker", workerUp ? "up" : "local-fallback"
        ));
    }
}
