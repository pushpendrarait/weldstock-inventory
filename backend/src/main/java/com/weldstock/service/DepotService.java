package com.weldstock.service;

import com.weldstock.dto.CreateDepotRequest;
import com.weldstock.dto.DepotResponse;
import com.weldstock.entity.WeldDepot;
import com.weldstock.entity.WeldDepotInventory;
import com.weldstock.entity.WeldProduct;
import com.weldstock.exception.DuplicateResourceException;
import com.weldstock.exception.ResourceNotFoundException;
import com.weldstock.repository.WeldDepotInventoryRepository;
import com.weldstock.repository.WeldDepotRepository;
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
public class DepotService {

    public static final String DEFAULT_DEPOT_ID = "depot_thane_main";

    private final WeldDepotRepository depotRepository;
    private final WeldDepotInventoryRepository depotInventoryRepository;
    private final WeldProductRepository productRepository;
    private final AuditLogService auditLogService;

    public DepotService(WeldDepotRepository depotRepository,
                        WeldDepotInventoryRepository depotInventoryRepository,
                        WeldProductRepository productRepository,
                        AuditLogService auditLogService) {
        this.depotRepository = depotRepository;
        this.depotInventoryRepository = depotInventoryRepository;
        this.productRepository = productRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public WeldDepot resolveDepotOrDefault(String depotId) {
        if (depotId != null && !depotId.trim().isEmpty()) {
            return depotRepository.findByDepotIdAndActiveTrue(depotId.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Depot not found: " + depotId.trim()));
        }
        return depotRepository.findByDepotIdAndActiveTrue(DEFAULT_DEPOT_ID)
                .or(() -> depotRepository.findFirstByActiveTrueAndDefaultDepotTrueOrderByDisplayOrderAsc())
                .or(() -> depotRepository.findFirstByActiveTrueOrderByDisplayOrderAscNameAsc())
                .orElseThrow(() -> new ResourceNotFoundException("No active depot configured"));
    }

    @Transactional(readOnly = true)
    public List<DepotResponse> listDepots() {
        List<WeldDepot> depots = depotRepository.findByActiveTrueOrderByDisplayOrderAscNameAsc();
        List<WeldProduct> activeProducts = productRepository.findByActiveTrueOrderByNameAsc();
        Map<String, WeldProduct> activeMap = new HashMap<>();
        for (WeldProduct p : activeProducts) {
            activeMap.put(p.getProductId(), p);
        }

        List<WeldDepotInventory> allInv = depotInventoryRepository.findAll();
        Map<String, Map<String, Integer>> qtyByDepotProduct = new HashMap<>();
        for (WeldDepotInventory inv : allInv) {
            if (!activeMap.containsKey(inv.getProductId())) {
                continue;
            }
            qtyByDepotProduct
                    .computeIfAbsent(inv.getDepotId(), k -> new HashMap<>())
                    .put(inv.getProductId(), inv.getStockQuantity());
        }

        return depots.stream().map(d -> {
            Map<String, Integer> stockMap = qtyByDepotProduct.getOrDefault(d.getDepotId(), Map.of());
            long totalStock = 0;
            long lowStockCount = 0;
            for (WeldProduct p : activeProducts) {
                int qty = stockMap.getOrDefault(p.getProductId(), 0);
                totalStock += qty;
                if (qty <= p.getMinStockAlert()) {
                    lowStockCount++;
                }
            }
            return toResponse(d, activeProducts.size(), totalStock, lowStockCount);
        }).toList();
    }

    @Transactional
    public DepotResponse createDepot(CreateDepotRequest req, AuthenticatedUser actor) {
        String cleanName = req.getName().trim();
        if (depotRepository.existsByNameIgnoreCase(cleanName)) {
            throw new DuplicateResourceException("DUPLICATE_DEPOT",
                    "Depot '" + cleanName + "' already exists");
        }

        long now = System.currentTimeMillis();
        String slug = cleanName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "depo";
        if (slug.length() > 26) slug = slug.substring(0, 26);
        String depotId = "depot_" + slug + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 6);

        int nextOrder = depotRepository.findMaxDisplayOrder() + 1;
        String cleanCode = hasText(req.getCode())
                ? req.getCode().trim().toUpperCase(Locale.ROOT)
                : ("DEP-" + String.format("%02d", nextOrder));

        WeldDepot depot = new WeldDepot();
        depot.setDepotId(depotId);
        depot.setName(cleanName);
        depot.setCode(cleanCode);
        depot.setLocation(hasText(req.getLocation()) ? req.getLocation().trim() : null);
        depot.setDefaultDepot(false);
        depot.setDisplayOrder(nextOrder);
        depot.setActive(true);
        depot.setCreatedBy(actor != null ? actor.uid() : "system");
        depot.setCreatedAt(now);
        depot.setUpdatedAt(now);

        WeldDepot saved = depotRepository.saveAndFlush(depot);

        List<WeldProduct> activeProducts = productRepository.findByActiveTrueOrderByNameAsc();
        long lowCount = 0;
        for (WeldProduct p : activeProducts) {
            WeldDepotInventory inv = new WeldDepotInventory();
            inv.setInventoryId("dinv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            inv.setDepotId(saved.getDepotId());
            inv.setProductId(p.getProductId());
            inv.setStockQuantity(0);
            inv.setMinStockAlert(p.getMinStockAlert());
            inv.setUpdatedAt(now);
            depotInventoryRepository.save(inv);
            if (0 <= p.getMinStockAlert()) {
                lowCount++;
            }
        }

        auditLogService.record(
                "DEPOT_CREATED",
                actor != null ? actor.uid() : null,
                actor != null ? actor.username() : null,
                "DEPOT",
                saved.getDepotId(),
                Map.of("name", saved.getName(), "code", cleanCode)
        );

        return toResponse(saved, activeProducts.size(), 0L, lowCount);
    }

    @Transactional
    public WeldDepotInventory getOrCreateInventoryForUpdate(String depotId, WeldProduct product, long now) {
        return depotInventoryRepository.findByDepotIdAndProductIdForUpdate(depotId, product.getProductId())
                .orElseGet(() -> {
                    WeldDepotInventory inv = new WeldDepotInventory();
                    inv.setInventoryId("dinv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
                    inv.setDepotId(depotId);
                    inv.setProductId(product.getProductId());
                    inv.setStockQuantity(0);
                    inv.setMinStockAlert(product.getMinStockAlert());
                    inv.setUpdatedAt(now);
                    depotInventoryRepository.saveAndFlush(inv);
                    return depotInventoryRepository.findByDepotIdAndProductIdForUpdate(depotId, product.getProductId())
                            .orElse(inv);
                });
    }

    public static DepotResponse toResponse(WeldDepot d, long productCount, long totalStock, long lowStockCount) {
        return new DepotResponse(
                d.getDepotId(),
                d.getName(),
                d.getCode(),
                d.getLocation(),
                d.isDefaultDepot(),
                d.getDisplayOrder(),
                productCount,
                totalStock,
                lowStockCount,
                d.getCreatedAt(),
                d.getUpdatedAt()
        );
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
