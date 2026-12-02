package com.weldstock.repository;

import com.weldstock.entity.WeldDepotInventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WeldDepotInventoryRepository extends JpaRepository<WeldDepotInventory, String> {

    List<WeldDepotInventory> findByDepotId(String depotId);

    List<WeldDepotInventory> findByProductId(String productId);

    Optional<WeldDepotInventory> findByDepotIdAndProductId(String depotId, String productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM WeldDepotInventory i WHERE i.depotId = :depotId AND i.productId = :productId")
    Optional<WeldDepotInventory> findByDepotIdAndProductIdForUpdate(
            @Param("depotId") String depotId,
            @Param("productId") String productId
    );

    @Query("SELECT COALESCE(SUM(i.stockQuantity), 0) FROM WeldDepotInventory i WHERE i.productId = :productId")
    Integer sumStockByProductId(@Param("productId") String productId);

    @Modifying
    @Query("DELETE FROM WeldDepotInventory i WHERE i.productId = :productId")
    void deleteByProductId(@Param("productId") String productId);
}
