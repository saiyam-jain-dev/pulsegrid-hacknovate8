package com.teambaki.pulsegrid.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

public final class SopDtos {
    private SopDtos() {}

    public record SopIngestRequest(
        @NotBlank String title,
        String category,
        @NotBlank String content
    ) {}

    public record SopQueryRequest(
        @NotBlank String question,
        @Min(1) @Max(10) Integer topK
    ) {}

    public record Citation(
        String documentId,
        String documentTitle,
        int chunkIndex,
        double score,
        String excerpt
    ) {}

    public record StructuredTriage(
        String recommendedSeverity,
        String suggestedSupplyItem,
        boolean grounded,
        int protocolCount
    ) {}

    public record SopQueryResponse(
        String answer,
        List<Citation> citations,
        StructuredTriage structuredTriage,
        String sourceMode
    ) {}
}
