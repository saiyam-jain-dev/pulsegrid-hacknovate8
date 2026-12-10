package com.teambaki.pulsegrid.repository;

import com.teambaki.pulsegrid.entity.SopDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SopDocumentRepository extends JpaRepository<SopDocument, Long> {
    Optional<SopDocument> findByDocKey(String docKey);
}
