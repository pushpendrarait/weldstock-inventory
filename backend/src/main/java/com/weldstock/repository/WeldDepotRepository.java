package com.weldstock.repository;

import com.weldstock.entity.WeldDepot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WeldDepotRepository extends JpaRepository<WeldDepot, String> {

    List<WeldDepot> findByActiveTrueOrderByDisplayOrderAscNameAsc();

    Optional<WeldDepot> findByDepotIdAndActiveTrue(String depotId);

    Optional<WeldDepot> findFirstByActiveTrueAndDefaultDepotTrueOrderByDisplayOrderAsc();

    Optional<WeldDepot> findFirstByActiveTrueOrderByDisplayOrderAscNameAsc();

    boolean existsByNameIgnoreCase(String name);

    @Query("SELECT COALESCE(MAX(d.displayOrder), 0) FROM WeldDepot d")
    int findMaxDisplayOrder();
}
