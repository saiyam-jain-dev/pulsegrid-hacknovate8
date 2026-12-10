package com.teambaki.pulsegrid;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import com.teambaki.pulsegrid.dto.HubDtos.HubMatchResponse;
import com.teambaki.pulsegrid.entity.ReliefHub;
import com.teambaki.pulsegrid.repository.ReliefHubRepository;
import com.teambaki.pulsegrid.service.HubMatchingService;
import java.util.List;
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
}
