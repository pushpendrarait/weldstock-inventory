package com.weldstock.service;

import com.weldstock.dto.CategoryResponse;
import com.weldstock.dto.CreateCategoryRequest;
import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldDepot;
import com.weldstock.entity.WeldDepotInventory;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.DuplicateResourceException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldDepotInventoryRepository;
import com.weldstock.repository.WeldProductRepository;
import com.weldstock.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class CategoryService {

    private final WeldCategoryRepository categoryRepository;
    private final WeldProductRepository productRepository;
    private final WeldDepotInventoryRepository depotInventoryRepository;
    private final DepotService depotService;
    private final AuditLogService auditLogService;

    public CategoryService(WeldCategoryRepository categoryRepository,
                           WeldProductRepository productRepository,
                           WeldDepotInventoryRepository depotInventoryRepository,
                           DepotService depotService,
                           AuditLogService auditLogService) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.depotInventoryRepository = depotInventoryRepository;
        this.depotService = depotService;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(String query, String depotId) {
        String filter = query != null && !query.trim().isEmpty() ? query.trim().toLowerCase(Locale.ROOT) : null;
        WeldDepot depot = depotService.resolveDepotOrDefault(depotId);

        List<WeldCategory> categories = categoryRepository.findAllByOrderByDisplayOrderAscNameAsc();
        List<WeldProduct> activeProducts = productRepository.findByActiveTrueOrderByNameAsc();

        Map<String, Integer> depotStockByProduct = new HashMap<>();
        for (WeldDepotInventory inv : depotInventoryRepository.findByDepotId(depot.getDepotId())) {
            depotStockByProduct.put(inv.getProductId(), inv.getStockQuantity());
        }

        Map<String, CategoryStats> statsByCat = new HashMap<>();
        for (WeldProduct p : activeProducts) {
            int qty = depotStockByProduct.getOrDefault(p.getProductId(), 0);
            CategoryStats stats = statsByCat.computeIfAbsent(p.getCategoryId(), k -> new CategoryStats());
            stats.productCount++;
            stats.totalStock += qty;
            if (qty <= p.getMinStockAlert()) {
                stats.lowStockCount++;
            }
        }

        return categories.stream()
                .filter(c -> filter == null
                        || c.getName().toLowerCase(Locale.ROOT).contains(filter)
                        || (c.getDescription() != null && c.getDescription().toLowerCase(Locale.ROOT).contains(filter)))
                .map(c -> {
                    CategoryStats st = statsByCat.getOrDefault(c.getCategoryId(), new CategoryStats());
                    return toResponse(c, st.productCount, st.totalStock, st.lowStockCount);
                })
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(CreateCategoryRequest req, AuthenticatedUser actor) {
        String cleanName = req.getName().trim();
        if (categoryRepository.existsByNameIgnoreCase(cleanName)) {
            throw new DuplicateResourceException("DUPLICATE_CATEGORY",
                    "Category '" + cleanName + "' already exists");
        }

        WeldCategory saved = persistCategory(
                cleanName,
                trimToNull(req.getDescription()),
                hasText(req.getIconKey()) ? req.getIconKey().trim() : "electrode",
                hasText(req.getAccentColorHex()) ? req.getAccentColorHex().trim() : "#0C831F",
                req.getDisplayOrder(),
                actor
        );
        return toResponse(saved, 0, 0, 0);
    }

    @Transactional
    public WeldCategory resolveOrCreateCategory(String categoryId, String newCategoryName, AuthenticatedUser actor) {
        if (hasText(categoryId)) {
            return categoryRepository.findById(categoryId.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId.trim()));
        }
        if (hasText(newCategoryName)) {
            String cleanName = newCategoryName.trim();
            return categoryRepository.findByNameIgnoreCase(cleanName)
                    .orElseGet(() -> persistCategory(
                            cleanName,
                            "Custom welding inventory category",
                            "electrode",
                            "#0C831F",
                            null,
                            actor
                    ));
        }
        throw new IllegalArgumentException("Either categoryId or newCategoryName must be provided");
    }

    private WeldCategory persistCategory(String cleanName,
                                         String description,
                                         String iconKey,
                                         String accentColorHex,
                                         Integer requestedDisplayOrder,
                                         AuthenticatedUser actor) {
        long now = System.currentTimeMillis();
        int order = requestedDisplayOrder != null
                ? requestedDisplayOrder
                : categoryRepository.findMaxDisplayOrder() + 1;

        String slug = cleanName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            slug = "custom";
        }
        if (slug.length() > 30) {
            slug = slug.substring(0, 30);
        }
        String categoryId = "cat_" + slug + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 6);

        WeldCategory cat = new WeldCategory();
        cat.setCategoryId(categoryId);
        cat.setName(cleanName);
        cat.setDescription(description);
        cat.setIconKey(iconKey);
        cat.setAccentColorHex(accentColorHex);
        cat.setDisplayOrder(order);
        cat.setCreatedBy(actor != null ? actor.uid() : "system");
        cat.setCreatedAt(now);
        cat.setUpdatedAt(now);

        WeldCategory saved = categoryRepository.saveAndFlush(cat);
        auditLogService.record(
                "CATEGORY_CREATED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "CATEGORY",
                saved.getCategoryId(),
                Map.of("name", saved.getName(), "displayOrder", saved.getDisplayOrder())
        );
        return saved;
    }

    public static CategoryResponse toResponse(WeldCategory c, long productCount, long totalStock, long lowStockCount) {
        return new CategoryResponse(
                c.getCategoryId(),
                c.getName(),
                c.getDescription(),
                c.getIconKey(),
                c.getAccentColorHex(),
                c.getDisplayOrder(),
                productCount,
                totalStock,
                lowStockCount,
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String trimToNull(String s) {
        return hasText(s) ? s.trim() : null;
    }

    private static final class CategoryStats {
        long productCount;
        long totalStock;
        long lowStockCount;
    }
}
