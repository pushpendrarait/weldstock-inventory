package com.weldstock.service;

import com.weldstock.dto.CreateTransactionRequest;
import com.weldstock.dto.TransactionItemRequest;
import com.weldstock.dto.TransactionItemResponse;
import com.weldstock.dto.TransactionResponse;
import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldDepot;
import com.weldstock.entity.WeldDepotInventory;
import com.weldstock.entity.WeldInventoryTransaction;
import com.weldstock.entity.WeldInventoryTransactionItem;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.InsufficientStockException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldDepotInventoryRepository;
import com.weldstock.repository.WeldInventoryTransactionItemRepository;
import com.weldstock.repository.WeldInventoryTransactionRepository;
import com.weldstock.repository.WeldProductRepository;
import com.weldstock.security.AuthenticatedUser;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class TransactionService {

    private final WeldProductRepository productRepository;
    private final WeldCategoryRepository categoryRepository;
    private final WeldDepotInventoryRepository depotInventoryRepository;
    private final DepotService depotService;
    private final WeldInventoryTransactionRepository transactionRepository;
    private final WeldInventoryTransactionItemRepository transactionItemRepository;
    private final AuditLogService auditLogService;

    public TransactionService(WeldProductRepository productRepository,
                              WeldCategoryRepository categoryRepository,
                              WeldDepotInventoryRepository depotInventoryRepository,
                              DepotService depotService,
                              WeldInventoryTransactionRepository transactionRepository,
                              WeldInventoryTransactionItemRepository transactionItemRepository,
                              AuditLogService auditLogService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.depotInventoryRepository = depotInventoryRepository;
        this.depotService = depotService;
        this.transactionRepository = transactionRepository;
        this.transactionItemRepository = transactionItemRepository;
        this.auditLogService = auditLogService;
    }

    /**
     * Executes an atomic single-mode (+ ADD or - SELL) batch inventory transaction
     * scoped to a specific Depot. Sorts product IDs ascending before acquiring row locks
     * (SELECT ... FOR UPDATE) to prevent circular deadlocks.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionResponse commitTransaction(CreateTransactionRequest req, AuthenticatedUser actor) {
        String txnType = normalizeTxnType(req.getTxnType());
        String billNumber = requireTrimmed(req.getBillNumber(), "billNumber", 128);
        String challanNumber = requireTrimmed(req.getChallanNumber(), "challanNumber", 128);
        String commentText = hasText(req.getComment()) ? req.getComment().trim() : null;
        WeldDepot depot = depotService.resolveDepotOrDefault(req.getDepotId());

        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw new IllegalArgumentException("Transaction must contain at least one item");
        }

        TreeMap<String, Integer> aggregatedByProductId = new TreeMap<>();
        for (TransactionItemRequest itemReq : req.getItems()) {
            if (itemReq == null || !hasText(itemReq.getProductId())) {
                throw new IllegalArgumentException("Each item must specify a non-blank productId");
            }
            if (itemReq.getQuantity() == null || itemReq.getQuantity() <= 0) {
                throw new IllegalArgumentException("Item quantity must be greater than 0");
            }
            String pid = itemReq.getProductId().trim();
            aggregatedByProductId.merge(pid, itemReq.getQuantity(), Math::addExact);
        }

        Map<String, String> categoryNames = new HashMap<>();
        for (WeldCategory c : categoryRepository.findAll()) {
            categoryNames.put(c.getCategoryId(), c.getName());
        }

        long now = System.currentTimeMillis();
        String txnId = "txn_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String actorUid = actor != null ? actor.uid() : "system";
        String actorUsername = actor != null ? actor.username() : "system";

        List<WeldInventoryTransactionItem> lineItems = new ArrayList<>();
        int totalUnits = 0;

        for (Map.Entry<String, Integer> entry : aggregatedByProductId.entrySet()) {
            String productId = entry.getKey();
            int qty = entry.getValue();

            WeldProduct product = productRepository.findByIdForUpdate(productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));
            if (!product.isActive()) {
                throw new ResourceNotFoundException("Product is archived/inactive: " + productId);
            }

            WeldDepotInventory depotInv = depotService.getOrCreateInventoryForUpdate(depot.getDepotId(), product, now);
            int stockBefore = depotInv.getStockQuantity();
            int stockAfter;
            if ("SELL".equals(txnType)) {
                if (stockBefore < qty) {
                    throw new InsufficientStockException(
                            product.getProductId(), product.getName(), qty, stockBefore, depot.getName());
                }
                stockAfter = stockBefore - qty;
            } else {
                stockAfter = Math.addExact(stockBefore, qty);
            }

            depotInv.setStockQuantity(stockAfter);
            depotInv.setUpdatedAt(now);
            depotInventoryRepository.saveAndFlush(depotInv);

            Integer globalSum = depotInventoryRepository.sumStockByProductId(product.getProductId());
            product.setStockQuantity(globalSum != null ? globalSum : stockAfter);
            product.setUpdatedAt(now);
            productRepository.save(product);

            WeldInventoryTransactionItem item = new WeldInventoryTransactionItem();
            item.setItemId("txni_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            item.setTxnId(txnId);
            item.setProductId(product.getProductId());
            item.setProductName(product.getName());
            item.setCategoryName(categoryNames.get(product.getCategoryId()));
            item.setUnit(product.getUnit());
            item.setQuantity(qty);
            item.setStockBefore(stockBefore);
            item.setStockAfter(stockAfter);
            item.setCreatedAt(now);
            lineItems.add(item);

            totalUnits = Math.addExact(totalUnits, qty);
        }

        WeldInventoryTransaction header = new WeldInventoryTransaction();
        header.setTxnId(txnId);
        header.setTxnType(txnType);
        header.setBillNumber(billNumber);
        header.setChallanNumber(challanNumber);
        header.setCommentText(commentText);
        header.setDepotId(depot.getDepotId());
        header.setDepotName(depot.getName());
        header.setTotalItems(lineItems.size());
        header.setTotalUnits(totalUnits);
        header.setCreatedByUid(actorUid);
        header.setCreatedByUsername(actorUsername);
        header.setCreatedAt(now);

        transactionRepository.save(header);
        transactionItemRepository.saveAll(lineItems);

        auditLogService.record(
                "INVENTORY_" + txnType + "_COMMITTED",
                actorUid,
                actorUsername,
                "INVENTORY_TRANSACTION",
                txnId,
                Map.of(
                        "txnType", txnType,
                        "depotId", depot.getDepotId(),
                        "depotName", depot.getName(),
                        "billNumber", billNumber,
                        "challanNumber", challanNumber,
                        "totalItems", lineItems.size(),
                        "totalUnits", totalUnits
                )
        );

        return toResponse(header, lineItems);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> listTransactions(String type, String q, String depotId, Integer limit) {
        String normalizedType = hasText(type) ? normalizeTxnType(type) : null;
        String cleanDepotId = hasText(depotId) ? depotId.trim() : null;
        String pattern = hasText(q) ? "%" + q.trim().toLowerCase(Locale.ROOT) + "%" : null;

        int resolvedLimit = limit != null ? Math.min(200, Math.max(1, limit)) : 50;
        Pageable pageable = PageRequest.of(0, resolvedLimit);

        List<WeldInventoryTransaction> headers =
                transactionRepository.findFiltered(normalizedType, cleanDepotId, pattern, pageable);

        if (headers.isEmpty()) {
            return List.of();
        }

        List<String> txnIds = headers.stream().map(WeldInventoryTransaction::getTxnId).toList();
        Map<String, List<WeldInventoryTransactionItem>> itemsByTxn = new HashMap<>();
        for (WeldInventoryTransactionItem item : transactionItemRepository.findByTxnIdInOrderByCreatedAtAscItemIdAsc(txnIds)) {
            itemsByTxn.computeIfAbsent(item.getTxnId(), k -> new ArrayList<>()).add(item);
        }

        return headers.stream()
                .map(h -> toResponse(h, itemsByTxn.getOrDefault(h.getTxnId(), List.of())))
                .toList();
    }

    private static TransactionResponse toResponse(WeldInventoryTransaction header,
                                                  List<WeldInventoryTransactionItem> items) {
        List<TransactionItemResponse> itemDtos = items.stream()
                .map(i -> new TransactionItemResponse(
                        i.getItemId(),
                        i.getProductId(),
                        i.getProductName(),
                        i.getCategoryName(),
                        i.getUnit(),
                        i.getQuantity(),
                        i.getStockBefore(),
                        i.getStockAfter()
                ))
                .toList();

        return new TransactionResponse(
                header.getTxnId(),
                header.getTxnType(),
                header.getBillNumber(),
                header.getChallanNumber(),
                header.getCommentText(),
                header.getDepotId(),
                header.getDepotName(),
                header.getTotalItems(),
                header.getTotalUnits(),
                header.getCreatedByUid(),
                header.getCreatedByUsername(),
                header.getCreatedAt(),
                itemDtos
        );
    }

    private static String normalizeTxnType(String raw) {
        if (!hasText(raw)) {
            throw new IllegalArgumentException("txnType must be 'ADD' or 'SELL'");
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!"ADD".equals(upper) && !"SELL".equals(upper)) {
            throw new IllegalArgumentException("Unsupported txnType '" + raw + "'. Must be 'ADD' or 'SELL'");
        }
        return upper;
    }

    private static String requireTrimmed(String raw, String fieldName, int maxLen) {
        if (!hasText(raw)) {
            throw new IllegalArgumentException(fieldName + " is required and must not be blank");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLen) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + maxLen + " characters");
        }
        return trimmed;
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
