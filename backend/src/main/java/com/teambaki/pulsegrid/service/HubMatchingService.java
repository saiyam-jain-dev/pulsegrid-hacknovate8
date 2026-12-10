package com.teambaki.pulsegrid.service;

import com.teambaki.pulsegrid.dto.HubDtos.CreateHubRequest;
import com.teambaki.pulsegrid.dto.HubDtos.HubMatchResponse;
import com.teambaki.pulsegrid.entity.ReliefHub;
import com.teambaki.pulsegrid.repository.ReliefHubRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HubMatchingService {

    private final ReliefHubRepository hubRepository;

    public HubMatchingService(ReliefHubRepository hubRepository) {
        this.hubRepository = hubRepository;
    }

    @Transactional(readOnly = true)
    public List<ReliefHub> listAll() {
        return hubRepository.findAll();
    }

    @Transactional
    public ReliefHub upsertHub(CreateHubRequest req) {
        ReliefHub hub = new ReliefHub(
            req.name().trim(),
            req.city().trim(),
            req.itemName().trim().toLowerCase(),
            req.availableQty(),
            req.distanceKm(),
            req.contactPhone().trim()
        );
        return hubRepository.save(hub);
    }

    /**
     * Ranks matching hubs by whether they can fulfill the full quantity first, then shortest distance.
     */
    @Transactional(readOnly = true)
    public List<HubMatchResponse> matchSupplies(String itemName, String city, int neededQty) {
        String normalizedItem = itemName.trim().toLowerCase();
        List<ReliefHub> candidates = (city != null && !city.isBlank())
            ? hubRepository.findByItemNameIgnoreCaseAndCityIgnoreCaseAndAvailableQtyGreaterThan(normalizedItem, city.trim(), 0)
            : hubRepository.findByItemNameIgnoreCaseAndAvailableQtyGreaterThan(normalizedItem, 0);

        return candidates.stream()
            .sorted(
                Comparator.comparing((ReliefHub h) -> h.getAvailableQty() >= neededQty).reversed()
                    .thenComparingDouble(ReliefHub::getDistanceKm)
                    .thenComparing(Comparator.comparingInt(ReliefHub::getAvailableQty).reversed())
            )
            .map(h -> new HubMatchResponse(
                h.getId(),
                h.getName(),
                h.getCity(),
                h.getItemName(),
                h.getAvailableQty(),
                h.getDistanceKm(),
                h.getContactPhone(),
                h.getAvailableQty() >= neededQty
            ))
            .toList();
    }
}
