package com.teambaki.pulsegrid;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.teambaki.pulsegrid.dto.TriageDtos.CreateTriageRequest;
import com.teambaki.pulsegrid.dto.TriageDtos.TriageResponse;
import com.teambaki.pulsegrid.entity.Severity;
import com.teambaki.pulsegrid.entity.TriageCase;
import com.teambaki.pulsegrid.entity.TriageStatus;
import com.teambaki.pulsegrid.repository.TriageRepository;
import com.teambaki.pulsegrid.repository.UserRepository;
import com.teambaki.pulsegrid.service.TriageService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TriageServiceTest {

    @Mock
    private TriageRepository triageRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private TriageService triageService;

    @Test
    void createOrSyncReturnsExistingCaseOnDuplicateClientEventId() {
        TriageCase existing = new TriageCase();
        existing.setClientEventId("evt-offline-101");
        existing.setPatientName("Asha Devi");
        existing.setSymptoms("Low SpO2 86%");
        existing.setSeverity(Severity.CRITICAL);
        existing.setNeededItem("oxygen_cylinders");
        existing.setQuantity(2);
        existing.setLocation("Noida");
        existing.setStatus(TriageStatus.PENDING);

        when(triageRepository.findByClientEventId("evt-offline-101")).thenReturn(Optional.of(existing));

        CreateTriageRequest req = new CreateTriageRequest(
            "evt-offline-101", "Asha Devi", "Low SpO2 86%", Severity.CRITICAL, "oxygen_cylinders", 2, "Noida"
        );
        TriageResponse res = triageService.createOrSync(req, "responder@pulsegrid.org");

        assertTrue(res.idempotentReplay());
        assertEquals("Asha Devi", res.patientName());
        verify(triageRepository, never()).save(any());
    }
}
