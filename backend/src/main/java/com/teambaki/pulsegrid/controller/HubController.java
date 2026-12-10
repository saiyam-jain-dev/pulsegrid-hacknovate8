package com.teambaki.pulsegrid.controller;

import com.teambaki.pulsegrid.dto.HubDtos.CreateHubRequest;
import com.teambaki.pulsegrid.dto.HubDtos.HubMatchResponse;
import com.teambaki.pulsegrid.entity.ReliefHub;
import com.teambaki.pulsegrid.service.HubMatchingService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/hubs")
public class HubController {

    private final HubMatchingService hubService;

    public HubController(HubMatchingService hubService) {
        this.hubService = hubService;
    }

    @GetMapping
    public ResponseEntity<List<ReliefHub>> list() {
        return ResponseEntity.ok(hubService.listAll());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
    public ResponseEntity<ReliefHub> create(@Valid @RequestBody CreateHubRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hubService.upsertHub(req));
    }

    @GetMapping("/match")
    public ResponseEntity<List<HubMatchResponse>> match(
        @RequestParam String itemName,
        @RequestParam(required = false) String city,
        @RequestParam(defaultValue = "1") int qty
    ) {
        return ResponseEntity.ok(hubService.matchSupplies(itemName, city, qty));
    }
}
