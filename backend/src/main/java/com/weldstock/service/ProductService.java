package com.weldstock.service;

import com.weldstock.dto.CreateProductRequest;
import com.weldstock.dto.ProductResponse;
import com.weldstock.dto.UpdateProductRequest;
import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldDepot;
import com.weldstock.entity.WeldDepotInventory;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.DuplicateResourceException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldDepotInventoryRepository;
import com.weldstock.repository.WeldDepotRepository;
import com.weldstock.repository.WeldInventoryTransactionItemRepository;
import com.weldstock.repository.WeldInventoryTransactionRepository;
import com.weldstock.repository.WeldProductRepository;
import com.weldstock.entity.WeldInventoryTransaction;
import com.weldstock.entity.WeldInventoryTransactionItem;
import com.weldstock.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ProductService {

    private final WeldProductRepository productRepository;
    private final WeldCategoryRepository categoryRepository;
    private final WeldDepotRepository depotRepository;
    private final WeldDepotInventoryRepository depotInventoryRepository;
    private final CategoryService categoryService;
    private final DepotService depotService;
    private final ProductImageService productImageService;
    private final WeldInventoryTransactionRepository transactionRepository;
    private final WeldInventoryTransactionItemRepository transactionItemRepository;
    private final AuditLogService auditLogService;

    public ProductService(WeldProductRepository productRepository,
                          WeldCategoryRepository categoryRepository,
                          WeldDepotRepository depotRepository,
                          WeldDepotInventoryRepository depotInventoryRepository,
                          CategoryService categoryService,
                          DepotService depotService,
                          ProductImageService productImageService,
                          WeldInventoryTransactionRepository transactionRepository,
                          WeldInventoryTransactionItemRepository transactionItemRepository,
                          AuditLogService auditLogService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.depotRepository = depotRepository;
        this.depotInventoryRepository = depotInventoryRepository;
        this.categoryService = categoryService;
        this.depotService = depotService;
        this.productImageService = productImageService;
        this.transactionRepository = transactionRepository;
        this.transactionItemRepository = transactionItemRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> listProducts(String categoryId, String query, Boolean lowStockOnly, String depotId) {
        String catFilter = hasText(categoryId) ? categoryId.trim() : null;
        String qFilter = hasText(query) ? query.trim().toLowerCase(Locale.ROOT) : null;
        boolean lowOnly = Boolean.TRUE.equals(lowStockOnly);
        WeldDepot depot = depotService.resolveDepotOrDefault(depotId);

        Map<String, WeldCategory> categoryMap = new HashMap<>();
        for (WeldCategory c : categoryRepository.findAll()) {
            categoryMap.put(c.getCategoryId(), c);
        }

        Map<String, Integer> depotStockMap = new HashMap<>();
        for (WeldDepotInventory inv : depotInventoryRepository.findByDepotId(depot.getDepotId())) {
            depotStockMap.put(inv.getProductId(), inv.getStockQuantity());
        }

        return productRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(p -> catFilter == null || catFilter.equals(p.getCategoryId()))
                .filter(p -> {
                    int depotQty = depotStockMap.getOrDefault(p.getProductId(), 0);
                    return !lowOnly || depotQty <= p.getMinStockAlert();
                })
                .filter(p -> {
                    if (qFilter == null) return true;
                    WeldCategory cat = categoryMap.get(p.getCategoryId());
                    String catName = cat != null ? cat.getName() : "";
                    return containsIgnoreCase(p.getName(), qFilter)
                            || containsIgnoreCase(p.getBrand(), qFilter)
                            || containsIgnoreCase(p.getSizeSpec(), qFilter)
                            || containsIgnoreCase(p.getSku(), qFilter)
                            || containsIgnoreCase(catName, qFilter);
                })
                .sorted(Comparator
                        .comparingInt((WeldProduct p) -> {
                            WeldCategory c = categoryMap.get(p.getCategoryId());
                            return c != null ? c.getDisplayOrder() : Integer.MAX_VALUE;
                        })
                        .thenComparing(WeldProduct::getName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(p -> p.getSizeSpec() != null ? p.getSizeSpec() : "", String.CASE_INSENSITIVE_ORDER))
                .map(p -> {
                    WeldCategory c = categoryMap.get(p.getCategoryId());
                    int depotQty = depotStockMap.getOrDefault(p.getProductId(), 0);
                    return toResponse(
                            p,
                            c != null ? c.getName() : null,
                            depot.getDepotId(),
                            depot.getName(),
                            depotQty,
                            p.getStockQuantity()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(String productId, String depotId) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));
        WeldDepot depot = depotService.resolveDepotOrDefault(depotId);
        int depotQty = depotInventoryRepository.findByDepotIdAndProductId(depot.getDepotId(), product.getProductId())
                .map(WeldDepotInventory::getStockQuantity)
                .orElse(0);
        String categoryName = categoryRepository.findById(product.getCategoryId())
                .map(WeldCategory::getName)
                .orElse(null);
        return toResponse(product, categoryName, depot.getDepotId(), depot.getName(), depotQty, product.getStockQuantity());
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest req, AuthenticatedUser actor) {
        String sku = trimToNull(req.getSku());
        if (sku != null && productRepository.existsBySkuIgnoreCaseAndActiveTrue(sku)) {
            throw new DuplicateResourceException("DUPLICATE_SKU", "Product SKU '" + sku + "' already exists");
        }

        ProductImageService.ValidatedImage validatedImage = null;
        if (hasText(req.getImageBase64())) {
            validatedImage = productImageService.decodeAndValidateBase64(req.getImageBase64(), req.getImageContentType());
        }

        WeldDepot targetDepot = depotService.resolveDepotOrDefault(req.getDepotId());
        WeldCategory category = categoryService.resolveOrCreateCategory(
                req.getCategoryId(), req.getNewCategoryName(), actor);

        int openingStock = req.getOpeningStock() != null ? req.getOpeningStock() : 0;
        int minStockAlert = req.getMinStockAlert() != null ? req.getMinStockAlert() : 10;
        String unit = hasText(req.getUnit()) ? req.getUnit().trim() : "Boxes";
        long now = System.currentTimeMillis();

        String slug = req.getName().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "item";
        if (slug.length() > 28) slug = slug.substring(0, 28);
        String productId = "prod_" + slug + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        WeldProduct product = new WeldProduct();
        product.setProductId(productId);
        product.setCategoryId(category.getCategoryId());
        product.setName(req.getName().trim());
        product.setSku(sku);
        product.setBrand(trimToNull(req.getBrand()));
        product.setSizeSpec(trimToNull(req.getSizeSpec()));
        product.setUnit(unit);
        product.setStockQuantity(openingStock);
        product.setMinStockAlert(minStockAlert);
        product.setHasImage(validatedImage != null);
        product.setActive(true);
        product.setCreatedBy(actor != null ? actor.uid() : "system");
        product.setCreatedAt(now);
        product.setUpdatedAt(now);

        WeldProduct saved = productRepository.saveAndFlush(product);

        // Initialize independent per-depot inventory rows (openingStock in targetDepot, 0 in all others)
        for (WeldDepot d : depotRepository.findByActiveTrueOrderByDisplayOrderAscNameAsc()) {
            WeldDepotInventory inv = new WeldDepotInventory();
            inv.setInventoryId("dinv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            inv.setDepotId(d.getDepotId());
            inv.setProductId(saved.getProductId());
            inv.setStockQuantity(d.getDepotId().equals(targetDepot.getDepotId()) ? openingStock : 0);
            inv.setMinStockAlert(minStockAlert);
            inv.setUpdatedAt(now);
            depotInventoryRepository.save(inv);
        }

        if (validatedImage != null) {
            productImageService.upsertImageBytes(saved.getProductId(), validatedImage.contentType(), validatedImage.bytes(), now);
            auditLogService.record(
                    "IMAGE_UPLOADED",
                    actor != null ? actor.uid() : null,
                    actor != null ? actor.username() : null,
                    "PRODUCT",
                    saved.getProductId(),
                    Map.of("contentType", validatedImage.contentType(), "sizeBytes", validatedImage.bytes().length)
            );
        }

        if (openingStock > 0) {
            recordOpeningStockTransaction(saved, category.getName(), targetDepot, openingStock, actor, now);
        }

        auditLogService.record(
                "PRODUCT_CREATED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "PRODUCT",
                saved.getProductId(),
                Map.of(
                        "name", saved.getName(),
                        "categoryId", category.getCategoryId(),
                        "depotId", targetDepot.getDepotId(),
                        "openingStock", openingStock,
                        "hasImage", saved.isHasImage()
                )
        );

        return toResponse(saved, category.getName(), targetDepot.getDepotId(), targetDepot.getName(),
                openingStock, saved.getStockQuantity());
    }

    @Transactional
    public ProductResponse updateProduct(String productId, UpdateProductRequest req, AuthenticatedUser actor) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));

        String sku = trimToNull(req.getSku());
        if (sku != null && productRepository.existsBySkuIgnoreCaseAndActiveTrueAndProductIdNot(sku, productId)) {
            throw new DuplicateResourceException("DUPLICATE_SKU", "Product SKU '" + sku + "' already exists");
        }

        ProductImageService.ValidatedImage validatedImage = null;
        if (!req.isRemoveImage() && hasText(req.getImageBase64())) {
            validatedImage = productImageService.decodeAndValidateBase64(req.getImageBase64(), req.getImageContentType());
        }

        WeldDepot targetDepot = depotService.resolveDepotOrDefault(req.getDepotId());
        WeldCategory category;
        if (hasText(req.getCategoryId()) || hasText(req.getNewCategoryName())) {
            category = categoryService.resolveOrCreateCategory(req.getCategoryId(), req.getNewCategoryName(), actor);
        } else {
            category = categoryRepository.findById(product.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + product.getCategoryId()));
        }

        long now = System.currentTimeMillis();
        product.setCategoryId(category.getCategoryId());
        product.setName(req.getName().trim());
        product.setSku(sku);
        product.setBrand(trimToNull(req.getBrand()));
        product.setSizeSpec(trimToNull(req.getSizeSpec()));
        if (hasText(req.getUnit())) {
            product.setUnit(req.getUnit().trim());
        }
        if (req.getMinStockAlert() != null) {
            product.setMinStockAlert(req.getMinStockAlert());
        }

        if (req.isRemoveImage()) {
            productImageService.deleteImageBytes(product.getProductId());
            product.setHasImage(false);
        } else if (validatedImage != null) {
            productImageService.upsertImageBytes(product.getProductId(), validatedImage.contentType(), validatedImage.bytes(), now);
            product.setHasImage(true);
        }

        WeldDepotInventory depotInv = depotService.getOrCreateInventoryForUpdate(targetDepot.getDepotId(), product, now);
        int depotQty = depotInv.getStockQuantity();
        if (req.getStockQuantity() != null) {
            depotQty = req.getStockQuantity();
            depotInv.setStockQuantity(depotQty);
        }
        depotInv.setMinStockAlert(product.getMinStockAlert());
        depotInv.setUpdatedAt(now);
        depotInventoryRepository.saveAndFlush(depotInv);

        Integer globalSum = depotInventoryRepository.sumStockByProductId(product.getProductId());
        product.setStockQuantity(globalSum != null ? globalSum : depotQty);
        product.setUpdatedAt(now);

        WeldProduct saved = productRepository.saveAndFlush(product);

        auditLogService.record(
                "PRODUCT_UPDATED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "PRODUCT",
                saved.getProductId(),
                Map.of(
                        "name", saved.getName(),
                        "categoryId", category.getCategoryId(),
                        "depotId", targetDepot.getDepotId(),
                        "depotStock", depotQty,
                        "totalGlobalStock", saved.getStockQuantity()
                )
        );

        return toResponse(saved, category.getName(), targetDepot.getDepotId(), targetDepot.getName(),
                depotQty, saved.getStockQuantity());
    }

    @Transactional
    public Map<String, Object> deleteProduct(String productId, AuthenticatedUser actor) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));

        long now = System.currentTimeMillis();
        boolean hasLedgerHistory = transactionItemRepository.existsByProductId(productId);
        productImageService.deleteImageBytes(productId);
        depotInventoryRepository.deleteByProductId(productId);

        if (hasLedgerHistory) {
            product.setActive(false);
            product.setHasImage(false);
            product.setStockQuantity(0);
            product.setSku(null);
            product.setUpdatedAt(now);
            productRepository.saveAndFlush(product);
        } else {
            productRepository.delete(product);
            productRepository.flush();
        }

        auditLogService.record(
                hasLedgerHistory ? "PRODUCT_ARCHIVED" : "PRODUCT_DELETED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "PRODUCT",
                productId,
                Map.of("name", product.getName(), "archived", hasLedgerHistory)
        );

        return Map.of(
                "productId", productId,
                "deleted", true,
                "archived", hasLedgerHistory
        );
    }

    private void recordOpeningStockTransaction(WeldProduct product,
                                               String categoryName,
                                               WeldDepot depot,
                                               int openingStock,
                                               AuthenticatedUser actor,
                                               long now) {
        String txnId = "txn_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String actorUid = actor != null ? actor.uid() : "system";
        String actorUsername = actor != null ? actor.username() : "system";

        WeldInventoryTransaction txn = new WeldInventoryTransaction();
        txn.setTxnId(txnId);
        txn.setTxnType("ADD");
        txn.setBillNumber("OPENING-STOCK");
        txn.setChallanNumber("INIT");
        txn.setCommentText("Opening stock on product creation");
        txn.setDepotId(depot.getDepotId());
        txn.setDepotName(depot.getName());
        txn.setTotalItems(1);
        txn.setTotalUnits(openingStock);
        txn.setCreatedByUid(actorUid);
        txn.setCreatedByUsername(actorUsername);
        txn.setCreatedAt(now);
        transactionRepository.save(txn);

        WeldInventoryTransactionItem item = new WeldInventoryTransactionItem();
        item.setItemId("txni_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        item.setTxnId(txnId);
        item.setProductId(product.getProductId());
        item.setProductName(product.getName());
        item.setCategoryName(categoryName);
        item.setUnit(product.getUnit());
        item.setQuantity(openingStock);
        item.setStockBefore(0);
        item.setStockAfter(openingStock);
        item.setCreatedAt(now);
        transactionItemRepository.save(item);

        auditLogService.record(
                "INVENTORY_ADD_COMMITTED",
                actorUid,
                actorUsername,
                "INVENTORY_TRANSACTION",
                txnId,
                Map.of("billNumber", "OPENING-STOCK", "challanNumber", "INIT", "depotId", depot.getDepotId(), "totalUnits", openingStock)
        );
    }

    public static ProductResponse toResponse(WeldProduct p, String categoryName) {
        return toResponse(p, categoryName, null, null, p.getStockQuantity(), p.getStockQuantity());
    }

    public static ProductResponse toResponse(WeldProduct p,
                                             String categoryName,
                                             String depotId,
                                             String depotName,
                                             int depotStock,
                                             int totalGlobalStock) {
        String imageUrl = p.isHasImage() ? "/api/v1/products/" + p.getProductId() + "/image" : null;
        return new ProductResponse(
                p.getProductId(),
                p.getCategoryId(),
                categoryName,
                p.getName(),
                p.getSku(),
                p.getBrand(),
                p.getSizeSpec(),
                p.getUnit(),
                depotStock,
                totalGlobalStock,
                p.getMinStockAlert(),
                depotStock <= p.getMinStockAlert(),
                p.isHasImage(),
                imageUrl,
                p.isActive(),
                depotId,
                depotName,
                p.getCreatedAt(),
                p.getUpdatedAt()
        );
    }

    private static boolean containsIgnoreCase(String value, String lowerNeedle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerNeedle);
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String trimToNull(String s) {
        return hasText(s) ? s.trim() : null;
    }
}
