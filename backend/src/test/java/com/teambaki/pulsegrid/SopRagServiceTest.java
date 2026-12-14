package com.teambaki.pulsegrid;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.teambaki.pulsegrid.dto.SopDtos.SopIngestRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryRequest;
import com.teambaki.pulsegrid.dto.SopDtos.SopQueryResponse;
import com.teambaki.pulsegrid.entity.SopDocument;
import com.teambaki.pulsegrid.repository.SopDocumentRepository;
import com.teambaki.pulsegrid.service.SopRagService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SopRagServiceTest {

    @Mock
    private SopDocumentRepository sopRepository;

    private SopRagService sopRagService;

    @BeforeEach
    void setup() {
        // Point to an unused local port so tests deterministically exercise the local edge fallback.
        sopRagService = new SopRagService(sopRepository, "http://127.0.0.1:19999");
    }

    @Test
    void localFallbackMatchesMedicalSynonyms() {
        SopDocument doc = new SopDocument(
            "sop-01",
            "Respiratory Emergency SOP",
            "CLINICAL_SOP",
            "If patient SpO2 drops below 90 percent, classify CRITICAL and administer oxygen_cylinders immediately.",
            1,
            "READY"
        );
        when(sopRepository.findAll()).thenReturn(List.of(doc));

        SopQueryResponse res = sopRagService.query(new SopQueryRequest("What should we do for hypoxia?", 3));

        assertEquals("local-edge-fallback", res.sourceMode());
        assertTrue(res.structuredTriage().grounded());
        assertEquals("CRITICAL", res.structuredTriage().recommendedSeverity());
        assertEquals("oxygen_cylinders", res.structuredTriage().suggestedSupplyItem());
        assertFalse(res.citations().isEmpty());
    }

    @Test
    void localFallbackRefusesUngroundedQueries() {
        SopDocument doc = new SopDocument(
            "sop-01",
            "Respiratory Emergency SOP",
            "CLINICAL_SOP",
            "Administer supplemental oxygen for severe respiratory distress.",
            1,
            "READY"
        );
        when(sopRepository.findAll()).thenReturn(List.of(doc));

        SopQueryResponse res = sopRagService.query(new SopQueryRequest("orbital rocket trajectory", 3));

        assertFalse(res.structuredTriage().grounded());
        assertEquals("UNKNOWN", res.structuredTriage().recommendedSeverity());
        assertEquals("none", res.structuredTriage().suggestedSupplyItem());
        assertTrue(res.citations().isEmpty());
    }

    @Test
    void ingestPersistsLocallyWhenWorkerIsUnreachable() {
        when(sopRepository.save(any(SopDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        SopDocument saved = sopRagService.ingestDocument(
            new SopIngestRequest("Burn Protocol", null, "Cool minor thermal burns with clean running water.")
        );

        assertEquals("Burn Protocol", saved.getTitle());
        assertEquals("CLINICAL_SOP", saved.getCategory());
        assertEquals("READY", saved.getStatus());
    }
}
