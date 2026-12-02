package com.weldstock.service;

import com.weldstock.dto.CreateProductRequest;
import com.weldstock.dto.ProductResponse;
import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldInventoryTransaction;
import com.weldstock.entity.WeldInventoryTransactionItem;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.DuplicateResourceException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldInventoryTransactionItemRepository;
import com.weldstock.repository.WeldInventoryTransactionRepository;
import com.weldstock.repository.WeldProductRepository;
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
    private final CategoryService categoryService;
    private final ProductImageService productImageService;
    private final WeldInventoryTransactionRepository transactionRepository;
    private final WeldInventoryTransactionItemRepository transactionItemRepository;
    private final AuditLogService auditLogService;

    public ProductService(WeldProductRepository productRepository,
                          WeldCategoryRepository categoryRepository,
                          CategoryService categoryService,
                          ProductImageService productImageService,
                          WeldInventoryTransactionRepository transactionRepository,
                          WeldInventoryTransactionItemRepository transactionItemRepository,
                          AuditLogService auditLogService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.categoryService = categoryService;
        this.productImageService = productImageService;
        this.transactionRepository = transactionRepository;
        this.transactionItemRepository = transactionItemRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> listProducts(String categoryId, String query, Boolean lowStockOnly) {
        String catFilter = hasText(categoryId) ? categoryId.trim() : null;
        String qFilter = hasText(query) ? query.trim().toLowerCase(Locale.ROOT) : null;
        boolean lowOnly = Boolean.TRUE.equals(lowStockOnly);

        Map<String, WeldCategory> categoryMap = new HashMap<>();
        for (WeldCategory c : categoryRepository.findAll()) {
            categoryMap.put(c.getCategoryId(), c);
        }

        return productRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(p -> catFilter == null || catFilter.equals(p.getCategoryId()))
                .filter(p -> !lowOnly || p.getStockQuantity() <= p.getMinStockAlert())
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
                    return toResponse(p, c != null ? c.getName() : null);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(String productId) {
        WeldProduct product = productRepository.findByProductIdAndActiveTrue(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));
        String categoryName = categoryRepository.findById(product.getCategoryId())
                .map(WeldCategory::getName)
                .orElse(null);
        return toResponse(product, categoryName);
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest req, AuthenticatedUser actor) {
        String sku = trimToNull(req.getSku());
        if (sku != null && productRepository.existsBySkuIgnoreCaseAndActiveTrue(sku)) {
            throw new DuplicateResourceException("DUPLICATE_SKU", "Product SKU '" + sku + "' already exists");
        }

        // Validate optional Base64 image upfront before saving product or category
        ProductImageService.ValidatedImage validatedImage = null;
        if (hasText(req.getImageBase64())) {
            validatedImage = productImageService.decodeAndValidateBase64(req.getImageBase64(), req.getImageContentType());
        }

        WeldCategory category = categoryService.resolveOrCreateCategory(
                req.getCategoryId(), req.getNewCategoryName(), actor);

        int openingStock = req.getOpeningStock() != null ? req.getOpeningStock() : 0;
        int minStockAlert = req.getMinStockAlert() != null ? req.getMinStockAlert() : 10;
        String unit = hasText(req.getUnit()) ? req.getUnit().trim() : "Boxes";
        long now = System.currentTimeMillis();

        String slug = req.getName().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            slug = "item";
        }
        if (slug.length() > 28) {
            slug = slug.substring(0, 28);
        }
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
            recordOpeningStockTransaction(saved, category.getName(), openingStock, actor, now);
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
                        "openingStock", openingStock,
                        "hasImage", saved.isHasImage()
                )
        );

        return toResponse(saved, category.getName());
    }

    private void recordOpeningStockTransaction(WeldProduct product,
                                               String categoryName,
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
                Map.of("billNumber", "OPENING-STOCK", "challanNumber", "INIT", "totalUnits", openingStock)
        );
    }

    public static ProductResponse toResponse(WeldProduct p, String categoryName) {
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
                p.getStockQuantity(),
                p.getMinStockAlert(),
                p.getStockQuantity() <= p.getMinStockAlert(),
                p.isHasImage(),
                imageUrl,
                p.isActive(),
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
