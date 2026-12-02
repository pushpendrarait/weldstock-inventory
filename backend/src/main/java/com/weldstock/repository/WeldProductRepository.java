package com.weldstock.repository;

import com.weldstock.entity.WeldProduct;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WeldProductRepository extends JpaRepository<WeldProduct, String> {

    List<WeldProduct> findByActiveTrueOrderByNameAsc();

    Optional<WeldProduct> findByProductIdAndActiveTrue(String productId);

    boolean existsBySkuIgnoreCaseAndActiveTrue(String sku);

    boolean existsBySkuIgnoreCaseAndActiveTrueAndProductIdNot(String sku, String productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM WeldProduct p WHERE p.productId = :productId")
    Optional<WeldProduct> findByIdForUpdate(@Param("productId") String productId);
}
