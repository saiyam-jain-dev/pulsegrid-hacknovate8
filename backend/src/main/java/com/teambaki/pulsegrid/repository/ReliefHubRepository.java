package com.teambaki.pulsegrid.repository;

import com.teambaki.pulsegrid.entity.ReliefHub;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReliefHubRepository extends JpaRepository<ReliefHub, Long> {
    List<ReliefHub> findByItemNameIgnoreCaseAndAvailableQtyGreaterThan(String itemName, Integer minQty);
    List<ReliefHub> findByItemNameIgnoreCaseAndCityIgnoreCaseAndAvailableQtyGreaterThan(String itemName, String city, Integer minQty);
}
