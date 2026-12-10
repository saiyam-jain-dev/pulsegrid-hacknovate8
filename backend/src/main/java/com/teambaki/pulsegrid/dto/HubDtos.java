package com.teambaki.pulsegrid.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public final class HubDtos {
    private HubDtos() {}

    public record CreateHubRequest(
        @NotBlank String name,
        @NotBlank String city,
        @NotBlank String itemName,
        @NotNull @Min(0) Integer availableQty,
        @NotNull @Min(0) Double distanceKm,
        @NotBlank String contactPhone
    ) {}

    public record HubMatchResponse(
        Long id,
        String name,
        String city,
        String itemName,
        Integer availableQty,
        Double distanceKm,
        String contactPhone,
        boolean canFulfillFully
    ) {}
}
