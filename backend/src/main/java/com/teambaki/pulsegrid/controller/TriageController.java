package com.teambaki.pulsegrid.controller;

import com.teambaki.pulsegrid.dto.TriageDtos.CreateTriageRequest;
import com.teambaki.pulsegrid.dto.TriageDtos.TriageResponse;
import com.teambaki.pulsegrid.dto.TriageDtos.UpdateStatusRequest;
import com.teambaki.pulsegrid.entity.Severity;
import com.teambaki.pulsegrid.entity.TriageStatus;
import com.teambaki.pulsegrid.service.TriageService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/triage")
public class TriageController {

    private final TriageService triageService;

    public TriageController(TriageService triageService) {
        this.triageService = triageService;
    }

    @GetMapping
    public ResponseEntity<List<TriageResponse>> list(
        @RequestParam(required = false) TriageStatus status,
        @RequestParam(required = false) Severity severity,
        Authentication auth
    ) {
        boolean fullQueue = auth.getAuthorities().stream().anyMatch(a ->
            a.getAuthority().equals("ROLE_REVIEWER") || a.getAuthority().equals("ROLE_ADMIN"));
        return ResponseEntity.ok(triageService.listCases(status, severity, fullQueue ? null : auth.getName()));
    }

    @PostMapping
    public ResponseEntity<TriageResponse> createOrSync(
        @Valid @RequestBody CreateTriageRequest req,
        Authentication auth
    ) {
        String email = auth != null ? auth.getName() : "system";
        TriageResponse res = triageService.createOrSync(req, email);
        HttpStatus code = res.idempotentReplay() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(code).body(res);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
    public ResponseEntity<TriageResponse> updateStatus(
        @PathVariable Long id,
        @Valid @RequestBody UpdateStatusRequest req
    ) {
        return ResponseEntity.ok(triageService.updateStatus(id, req.status()));
    }
}
