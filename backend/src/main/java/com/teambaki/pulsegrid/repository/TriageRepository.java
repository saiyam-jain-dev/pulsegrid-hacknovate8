package com.teambaki.pulsegrid.repository;

import com.teambaki.pulsegrid.entity.Severity;
import com.teambaki.pulsegrid.entity.TriageCase;
import com.teambaki.pulsegrid.entity.TriageStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TriageRepository extends JpaRepository<TriageCase, Long> {

    Optional<TriageCase> findByClientEventId(String clientEventId);

    /**
     * Fetches triage cases with creator eagerly joined in a single SQL query to avoid Hibernate N+1 queries.
     */
    @Query("""
        SELECT t FROM TriageCase t
        LEFT JOIN FETCH t.createdBy
        WHERE (:status IS NULL OR t.status = :status)
          AND (:owner IS NULL OR t.createdBy.email = :owner)
          AND (:severity IS NULL OR t.severity = :severity)
        ORDER BY t.createdAt DESC
    """)
    List<TriageCase> findAllFiltered(
        @Param("status") TriageStatus status,
        @Param("severity") Severity severity,
        @Param("owner") String owner
    );
}
