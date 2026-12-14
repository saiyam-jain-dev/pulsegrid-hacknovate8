package com.teambaki.pulsegrid.service;

import com.teambaki.pulsegrid.dto.TriageDtos.CreateTriageRequest;
import com.teambaki.pulsegrid.dto.TriageDtos.TriageResponse;
import com.teambaki.pulsegrid.entity.Severity;
import com.teambaki.pulsegrid.entity.TriageCase;
import com.teambaki.pulsegrid.entity.TriageStatus;
import com.teambaki.pulsegrid.entity.User;
import com.teambaki.pulsegrid.repository.TriageRepository;
import com.teambaki.pulsegrid.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TriageService {

    private static final Logger log = LoggerFactory.getLogger(TriageService.class);

    private final TriageRepository triageRepository;
    private final UserRepository userRepository;

    public TriageService(TriageRepository triageRepository, UserRepository userRepository) {
        this.triageRepository = triageRepository;
        this.userRepository = userRepository;
    }

    /**
     * Creates a triage case idempotently using clientEventId so offline browser retries never duplicate rows.
     */
    @Transactional
    public TriageResponse createOrSync(CreateTriageRequest req, String actorEmail) {
        String eventId = req.clientEventId().trim();
        Optional<TriageCase> existing = triageRepository.findByClientEventId(eventId);
        if (existing.isPresent()) {
            TriageCase saved = existing.get();
            boolean sameRequest = saved.getCreatedBy() != null &&
                saved.getCreatedBy().getEmail().equalsIgnoreCase(actorEmail) &&
                saved.getPatientName().equals(req.patientName().trim()) &&
                saved.getSymptoms().equals(req.symptoms().trim()) &&
                saved.getLocation().equals(req.location().trim()) &&
                saved.getSeverity() == req.severity() &&
                saved.getNeededItem().equals(req.neededItem().trim().toLowerCase(Locale.ROOT)) &&
                req.quantity().equals(saved.getQuantity());
            if (!sameRequest) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This event ID belongs to a different request. Review the pending record.");
            }
            return toDto(existing.get(), true);
        }

        User creator = userRepository.findByEmail(actorEmail).orElse(null);
        TriageCase entity = new TriageCase();
        entity.setClientEventId(eventId);
        entity.setPatientName(req.patientName().trim());
        entity.setSymptoms(req.symptoms().trim());
        entity.setSeverity(req.severity());
        entity.setNeededItem(req.neededItem().trim().toLowerCase(Locale.ROOT));
        entity.setQuantity(req.quantity());
        entity.setLocation(req.location().trim());
        entity.setStatus(TriageStatus.PENDING);
        entity.setCreatedBy(creator);

        TriageCase saved = triageRepository.save(entity);
        log.info("Created triage case id={} severity={} item={}", saved.getId(), saved.getSeverity(), saved.getNeededItem());
        return toDto(saved, false);
    }

    @Transactional(readOnly = true)
    public List<TriageResponse> listCases(TriageStatus status, Severity severity, String owner) {
        return triageRepository.findAllFiltered(status, severity, owner).stream()
            .map(c -> toDto(c, false))
            .toList();
    }

    @Transactional
    public TriageResponse updateStatus(Long id, TriageStatus newStatus) {
        TriageCase existing = triageRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Triage case not found: " + id));
        if (existing.getStatus() == newStatus) return toDto(existing, false);
        boolean dispatch = existing.getStatus() == TriageStatus.PENDING && newStatus == TriageStatus.DISPATCHED;
        boolean resolve = existing.getStatus() == TriageStatus.DISPATCHED && newStatus == TriageStatus.RESOLVED;
        if (!dispatch && !resolve) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dispatch pending cases before resolving them.");
        }
        existing.setStatus(newStatus);
        TriageCase saved = triageRepository.save(existing);
        log.info("Updated triage case id={} status={}", saved.getId(), saved.getStatus());
        return toDto(saved, false);
    }

    private static TriageResponse toDto(TriageCase c, boolean replay) {
        return new TriageResponse(
            c.getId(),
            c.getClientEventId(),
            c.getPatientName(),
            c.getSymptoms(),
            c.getSeverity(),
            c.getNeededItem(),
            c.getQuantity(),
            c.getLocation(),
            c.getStatus(),
            c.getCreatedBy() != null ? c.getCreatedBy().getEmail() : "system",
            c.getCreatedAt(),
            replay
        );
    }
}
