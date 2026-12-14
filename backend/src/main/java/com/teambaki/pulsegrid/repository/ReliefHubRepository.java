package com.teambaki.pulsegrid.repository;

import com.teambaki.pulsegrid.entity.ReliefHub;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReliefHubRepository extends JpaRepository<ReliefHub, Long> {
    List<ReliefHub> findByItemNameIgnoreCaseAndAvailableQtyGreaterThan(String itemName, Integer minQty);
    List<ReliefHub> findByItemNameIgnoreCaseAndCityIgnoreCaseAndAvailableQtyGreaterThan(String itemName, String city, Integer minQty);
    Optional<ReliefHub> findByNameIgnoreCaseAndCityIgnoreCaseAndItemNameIgnoreCase(String name, String city, String itemName);
}
