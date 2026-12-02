package com.weldstock.repository;

import com.weldstock.entity.WeldInventoryTransaction;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WeldInventoryTransactionRepository extends JpaRepository<WeldInventoryTransaction, String> {

    List<WeldInventoryTransaction> findByOrderByCreatedAtDescTxnIdDesc(Pageable pageable);

    List<WeldInventoryTransaction> findByTxnTypeOrderByCreatedAtDescTxnIdDesc(String txnType, Pageable pageable);

    @Query("""
            SELECT t FROM WeldInventoryTransaction t
            WHERE LOWER(t.billNumber) LIKE :pattern
               OR LOWER(t.challanNumber) LIKE :pattern
               OR LOWER(COALESCE(t.commentText, '')) LIKE :pattern
               OR LOWER(t.txnId) LIKE :pattern
               OR LOWER(t.createdByUsername) LIKE :pattern
            ORDER BY t.createdAt DESC, t.txnId DESC
            """)
    List<WeldInventoryTransaction> searchByQuery(@Param("pattern") String pattern, Pageable pageable);

    @Query("""
            SELECT t FROM WeldInventoryTransaction t
            WHERE t.txnType = :txnType
              AND (
                    LOWER(t.billNumber) LIKE :pattern
                 OR LOWER(t.challanNumber) LIKE :pattern
                 OR LOWER(COALESCE(t.commentText, '')) LIKE :pattern
                 OR LOWER(t.txnId) LIKE :pattern
                 OR LOWER(t.createdByUsername) LIKE :pattern
              )
            ORDER BY t.createdAt DESC, t.txnId DESC
            """)
    List<WeldInventoryTransaction> searchByTypeAndQuery(
            @Param("txnType") String txnType,
            @Param("pattern") String pattern,
            Pageable pageable
    );
}
