package com.teambaki.pulsegrid;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.teambaki.pulsegrid.dto.HubDtos.CreateHubRequest;
import com.teambaki.pulsegrid.dto.HubDtos.HubMatchResponse;
import com.teambaki.pulsegrid.entity.ReliefHub;
import com.teambaki.pulsegrid.repository.ReliefHubRepository;
import com.teambaki.pulsegrid.service.HubMatchingService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HubMatchingServiceTest {

    @Mock
    private ReliefHubRepository hubRepository;

    @InjectMocks
    private HubMatchingService hubService;

    @Test
    void matchSuppliesPrioritizesFullFillNearestHubOverCloserPartialHub() {
        ReliefHub closePartial = new ReliefHub("Close Clinic", "Delhi", "oxygen_cylinders", 2, 1.5, "111");
        ReliefHub fartherFull = new ReliefHub("Sector 62 Hub", "Delhi", "oxygen_cylinders", 15, 4.0, "222");
        ReliefHub farthestFull = new ReliefHub("Outer Depot", "Delhi", "oxygen_cylinders", 30, 9.0, "333");

        when(hubRepository.findByItemNameIgnoreCaseAndCityIgnoreCaseAndAvailableQtyGreaterThan("oxygen_cylinders", "Delhi", 0))
            .thenReturn(List.of(closePartial, farthestFull, fartherFull));

        List<HubMatchResponse> matches = hubService.matchSupplies("oxygen_cylinders", "Delhi", 5);

        assertEquals(3, matches.size());
        assertEquals("Sector 62 Hub", matches.get(0).name());
        assertTrue(matches.get(0).canFulfillFully());
        assertEquals("Outer Depot", matches.get(1).name());
        assertEquals("Close Clinic", matches.get(2).name());
        assertFalse(matches.get(2).canFulfillFully());
    }

    @Test
    void matchSuppliesWithoutCitySearchesAllCitiesAndBreaksDistanceTiesByHigherStock() {
        ReliefHub smaller = new ReliefHub("Depot A", "Noida", "insulin_vials", 10, 3.0, "111");
        ReliefHub larger = new ReliefHub("Depot B", "Delhi", "insulin_vials", 25, 3.0, "222");

        when(hubRepository.findByItemNameIgnoreCaseAndAvailableQtyGreaterThan("insulin_vials", 0))
            .thenReturn(List.of(smaller, larger));

        List<HubMatchResponse> matches = hubService.matchSupplies("INSULIN_VIALS", " ", 5);

        assertEquals(2, matches.size());
        assertEquals("Depot B", matches.get(0).name());
        assertEquals("Depot A", matches.get(1).name());
    }

    @Test
    void matchSuppliesRejectsBlankItemName() {
        assertThrows(IllegalArgumentException.class, () -> hubService.matchSupplies("   ", "Delhi", 2));
    }

    @Test
    void upsertHubUpdatesExistingRecordInsteadOfCreatingDuplicate() {
        ReliefHub existing = new ReliefHub("Sector 62 Hub", "Delhi", "oxygen_cylinders", 5, 4.2, "111");
        when(hubRepository.findByNameIgnoreCaseAndCityIgnoreCaseAndItemNameIgnoreCase("Sector 62 Hub", "Delhi", "oxygen_cylinders"))
            .thenReturn(Optional.of(existing));
        when(hubRepository.save(any(ReliefHub.class))).thenAnswer(inv -> inv.getArgument(0));

        ReliefHub updated = hubService.upsertHub(
            new CreateHubRequest("Sector 62 Hub", "Delhi", "OXYGEN_CYLINDERS", 22, 3.8, "999")
        );

        assertSame(existing, updated);
        assertEquals(22, updated.getAvailableQty());
        assertEquals(3.8, updated.getDistanceKm());
        assertEquals("999", updated.getContactPhone());
    }
}
