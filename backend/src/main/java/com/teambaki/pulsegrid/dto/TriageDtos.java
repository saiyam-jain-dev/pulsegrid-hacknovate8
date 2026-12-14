package com.teambaki.pulsegrid.dto;

import com.teambaki.pulsegrid.entity.Severity;
import com.teambaki.pulsegrid.entity.TriageStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import jakarta.validation.constraints.Size;

public final class TriageDtos {
    private TriageDtos() {}

    public record CreateTriageRequest(
        @NotBlank(message = "clientEventId is required for idempotent sync") @Size(max = 100) String clientEventId,
        @NotBlank(message = "patientName is required") @Size(max = 140) String patientName,
        @NotBlank(message = "symptoms are required") @Size(max = 1000) String symptoms,
        @NotNull(message = "severity is required") Severity severity,
        @NotBlank(message = "neededItem is required") @Size(max = 120) String neededItem,
        @NotNull(message = "quantity is required") @Min(value = 1, message = "quantity must be >= 1") Integer quantity,
        @NotBlank(message = "location is required") @Size(max = 160) String location
    ) {}

    public record UpdateStatusRequest(
        @NotNull(message = "status is required") TriageStatus status
    ) {}

    public record TriageResponse(
        Long id,
        String clientEventId,
        String patientName,
        String symptoms,
        Severity severity,
        String neededItem,
        Integer quantity,
        String location,
        TriageStatus status,
        String createdByEmail,
        Instant createdAt,
        boolean idempotentReplay
    ) {}
}
