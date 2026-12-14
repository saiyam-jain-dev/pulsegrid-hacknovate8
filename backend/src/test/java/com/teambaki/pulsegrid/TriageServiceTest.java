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
import com.teambaki.pulsegrid.entity.User;
import com.teambaki.pulsegrid.entity.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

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
        existing.setCreatedBy(new User("Field", "responder@pulsegrid.org", "unused", Role.RESPONDER));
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

    @Test
    void createOrSyncNormalizesNeededItemAndStartsPending() {
        when(triageRepository.findByClientEventId("evt-new-202")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("responder@pulsegrid.org")).thenReturn(Optional.empty());
        when(triageRepository.save(any(TriageCase.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateTriageRequest req = new CreateTriageRequest(
            "evt-new-202", "Ravi Verma", "High blood sugar", Severity.HIGH, " INSULIN_VIALS ", 3, "Delhi"
        );
        TriageResponse res = triageService.createOrSync(req, "responder@pulsegrid.org");

        assertFalse(res.idempotentReplay());
        assertEquals("insulin_vials", res.neededItem());
        assertEquals(TriageStatus.PENDING, res.status());
        assertEquals("system", res.createdByEmail());
    }

    @Test
    void updateStatusThrows404WhenCaseMissing() {
        when(triageRepository.findById(999L)).thenReturn(Optional.empty());
        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> triageService.updateStatus(999L, TriageStatus.DISPATCHED)
        );
        assertEquals(404, ex.getStatusCode().value());
    }
}
