package com.weldstock.repository;

import com.weldstock.entity.WeldInventoryTransactionItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface WeldInventoryTransactionItemRepository extends JpaRepository<WeldInventoryTransactionItem, String> {
    List<WeldInventoryTransactionItem> findByTxnIdInOrderByCreatedAtAscItemIdAsc(Collection<String> txnIds);
    boolean existsByProductId(String productId);
}
