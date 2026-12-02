package com.weldstock.repository;

import com.weldstock.entity.WeldInventoryTransaction;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WeldInventoryTransactionRepository extends JpaRepository<WeldInventoryTransaction, String> {

    @Query("""
            SELECT t FROM WeldInventoryTransaction t
            WHERE (:txnType IS NULL OR t.txnType = :txnType)
              AND (:depotId IS NULL OR t.depotId = :depotId)
              AND (
                    :pattern IS NULL
                 OR LOWER(t.billNumber) LIKE :pattern
                 OR LOWER(t.challanNumber) LIKE :pattern
                 OR LOWER(COALESCE(t.commentText, '')) LIKE :pattern
                 OR LOWER(t.txnId) LIKE :pattern
                 OR LOWER(t.createdByUsername) LIKE :pattern
                 OR LOWER(COALESCE(t.depotName, '')) LIKE :pattern
              )
            ORDER BY t.createdAt DESC, t.txnId DESC
            """)
    List<WeldInventoryTransaction> findFiltered(
            @Param("txnType") String txnType,
            @Param("depotId") String depotId,
            @Param("pattern") String pattern,
            Pageable pageable
    );
}
