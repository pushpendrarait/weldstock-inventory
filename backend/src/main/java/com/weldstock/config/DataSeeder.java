package com.weldstock.config;

import com.weldstock.entity.WeldCategory;
import com.weldstock.entity.WeldDepot;
import com.weldstock.entity.WeldDepotInventory;
import com.weldstock.entity.WeldProduct;
import com.weldstock.entity.WeldUser;
import com.weldstock.repository.WeldCategoryRepository;
import com.weldstock.repository.WeldDepotInventoryRepository;
import com.weldstock.repository.WeldDepotRepository;
import com.weldstock.repository.WeldProductRepository;
import com.weldstock.repository.WeldUserRepository;
import com.weldstock.service.DepotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Idempotently seeds baseline operator/admin accounts, multi-depot locations,
 * the 6 welding categories, and all 19 starter consumables (with 0 initial stock)
 * after db/schema.sql has initialized the database.
 */
@Component
public class DataSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final WeldUserRepository userRepository;
    private final WeldDepotRepository depotRepository;
    private final WeldCategoryRepository categoryRepository;
    private final WeldProductRepository productRepository;
    private final WeldDepotInventoryRepository depotInventoryRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${weldstock.seed.admin-password:WeldAdmin@2026}")
    private String adminPassword;

    @Value("${weldstock.seed.operator-password:WeldStock@2026}")
    private String operatorPassword;

    @Value("${weldstock.seed.storekeeper-password:Store@2026}")
    private String storekeeperPassword;

    public DataSeeder(WeldUserRepository userRepository,
                      WeldDepotRepository depotRepository,
                      WeldCategoryRepository categoryRepository,
                      WeldProductRepository productRepository,
                      WeldDepotInventoryRepository depotInventoryRepository,
                      PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.depotRepository = depotRepository;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.depotInventoryRepository = depotInventoryRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedUsers();
        seedDepots();
        seedCategories();
        seedProducts();
        ensureDepotInventoryRows();
        log.info("WeldStock DataSeeder verification complete (users={}, depots={}, categories={}, products={})",
                userRepository.count(), depotRepository.count(), categoryRepository.count(), productRepository.count());
    }

    private void seedUsers() {
        long now = System.currentTimeMillis();
        seedUserIfAbsent("usr_admin_01", "admin", adminPassword, "Rajesh Sharma",
                "WeldStock Industrial Depot", "ROLE_ADMIN", now);
        seedUserIfAbsent("usr_operator_01", "operator1", operatorPassword, "Ramesh Kumar",
                "WeldStock Industrial Depot", "ROLE_OPERATOR", now);
        seedUserIfAbsent("usr_operator_02", "storekeeper", storekeeperPassword, "Suresh Patel",
                "WeldStock Industrial Depot", "ROLE_OPERATOR", now);
    }

    private void seedUserIfAbsent(String uid, String username, String rawPassword,
                                  String fullName, String businessName, String role, long now) {
        if (userRepository.existsById(uid) || userRepository.existsByUsernameIgnoreCase(username)) {
            return;
        }
        WeldUser u = new WeldUser();
        u.setUid(uid);
        u.setUsername(username);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setFullName(fullName);
        u.setBusinessName(businessName);
        u.setRole(role);
        u.setActive(true);
        u.setCreatedAt(now);
        u.setUpdatedAt(now);
        userRepository.save(u);
    }

    private void seedDepots() {
        long now = System.currentTimeMillis();
        List<SeedDepot> depots = List.of(
                new SeedDepot(DepotService.DEFAULT_DEPOT_ID, "Thane Main Depot", "THN-01",
                        "Ghodbunder Road Godown, Thane", true, 1),
                new SeedDepot("depot_bhiwandi", "Bhiwandi Depot", "BHW-02",
                        "Mankoli Logistics Hub, Bhiwandi", false, 2),
                new SeedDepot("depot_navi_mumbai", "Navi Mumbai Depot", "NVM-03",
                        "Taloja MIDC Phase II, Navi Mumbai", false, 3)
        );
        for (SeedDepot sd : depots) {
            if (depotRepository.existsById(sd.depotId()) || depotRepository.existsByNameIgnoreCase(sd.name())) {
                continue;
            }
            WeldDepot d = new WeldDepot();
            d.setDepotId(sd.depotId());
            d.setName(sd.name());
            d.setCode(sd.code());
            d.setLocation(sd.location());
            d.setDefaultDepot(sd.defaultDepot());
            d.setDisplayOrder(sd.displayOrder());
            d.setActive(true);
            d.setCreatedBy("system");
            d.setCreatedAt(now);
            d.setUpdatedAt(now);
            depotRepository.save(d);
        }
    }

    private void seedCategories() {
        long now = System.currentTimeMillis();
        List<SeedCategory> categories = List.of(
                new SeedCategory("cat_electrodes", "Welding Electrodes",
                        "Mild steel rutile (E6013) & low-hydrogen (E7018) stick electrodes",
                        "electrode", "#0C831F", 1),
                new SeedCategory("cat_filler_wires", "MIG & TIG Filler Wires",
                        "Copper-coated MIG spools (ER70S-6) and stainless/MS TIG rods",
                        "wire_spool", "#1565C0", 2),
                new SeedCategory("cat_cutting_grinding", "Cutting & Grinding Wheels",
                        "Thin cut-off wheels, depressed-center grinding discs & flap discs",
                        "grinding_disc", "#D84315", 3),
                new SeedCategory("cat_safety_gear", "Welding Safety Gear",
                        "Auto-darkening helmets, Kevlar leather gloves, aprons & goggles",
                        "safety_helmet", "#F9A825", 4),
                new SeedCategory("cat_holders_spares", "Holders & Cable Spares",
                        "Heavy-duty electrode holders, earth clamps & copper welding cables",
                        "electrode_holder", "#6A1B9A", 5),
                new SeedCategory("cat_gas_torches", "Gas Regulators & Torches",
                        "Oxygen/Argon/CO2 pressure regulators, flowmeters & cutting torches",
                        "gas_torch", "#00838F", 6)
        );

        for (SeedCategory sc : categories) {
            if (categoryRepository.existsById(sc.categoryId()) || categoryRepository.existsByNameIgnoreCase(sc.name())) {
                continue;
            }
            WeldCategory c = new WeldCategory();
            c.setCategoryId(sc.categoryId());
            c.setName(sc.name());
            c.setDescription(sc.description());
            c.setIconKey(sc.iconKey());
            c.setAccentColorHex(sc.accentColorHex());
            c.setDisplayOrder(sc.displayOrder());
            c.setCreatedBy("system");
            c.setCreatedAt(now);
            c.setUpdatedAt(now);
            categoryRepository.save(c);
        }
    }

    private void seedProducts() {
        long now = System.currentTimeMillis();
        // All starter product quantities begin cleanly at 0 so depot stock builds from real receipts
        List<SeedProduct> products = List.of(
                // Category 1: Welding Electrodes
                new SeedProduct("prod_elec_mangalam_6013", "cat_electrodes", "Mangalam 6013",
                        "MNG-6013-315", "Mangalam", "3.15mm x 350mm (MS Rutile)", "Boxes", 0, 20),
                new SeedProduct("prod_elec_mangalam_7018", "cat_electrodes", "Mangalam 7018",
                        "MNG-7018-315", "Mangalam", "3.15mm x 450mm (Low Hydrogen)", "Boxes", 0, 15),
                new SeedProduct("prod_elec_esab_e6013", "cat_electrodes", "ESAB Ferrods E6013",
                        "ESB-FER-6013-250", "ESAB", "2.50mm x 350mm", "Boxes", 0, 20),
                new SeedProduct("prod_elec_ador_kingbond", "cat_electrodes", "Ador Kingbond",
                        "ADR-KB-6013-315", "Ador Welding", "3.15mm x 350mm (E6013)", "Boxes", 0, 20),

                // Category 2: MIG & TIG Filler Wires
                new SeedProduct("prod_wire_esab_er70s6_08", "cat_filler_wires", "ESAB Autrod ER70S-6 MIG Wire",
                        "ESB-MIG-70S6-08", "ESAB", "0.8mm x 15kg Spool", "Spools", 0, 10),
                new SeedProduct("prod_wire_ador_er70s6_12", "cat_filler_wires", "Ador Migweld ER70S-6",
                        "ADR-MIG-70S6-12", "Ador Welding", "1.2mm x 15kg Spool", "Spools", 0, 8),
                new SeedProduct("prod_wire_dh_tig_308l", "cat_filler_wires", "D&H TIG Filler Rod ER308L",
                        "DH-TIG-308L-24", "D&H Secheron", "2.4mm x 1000mm (5kg Tube)", "Tubes", 0, 8),

                // Category 3: Cutting & Grinding Wheels
                new SeedProduct("prod_wheel_norton_cut4", "cat_cutting_grinding", "Norton Cut-Off Wheel 4 Inch",
                        "NRT-CUT-107-12", "Norton", "107 x 1.2 x 16mm (25 Pcs/Box)", "Boxes", 0, 15),
                new SeedProduct("prod_wheel_bosch_grind4", "cat_cutting_grinding", "Bosch Expert Grinding Disc",
                        "BSH-GRD-100-60", "Bosch", "100 x 6.0 x 16mm (10 Pcs/Box)", "Boxes", 0, 12),
                new SeedProduct("prod_wheel_cumi_flap60", "cat_cutting_grinding", "Cumi Zirconia Flap Disc Grit 60",
                        "CMI-FLP-100-60", "Cumi", "100 x 16mm Grit 60", "Pieces", 0, 20),

                // Category 4: Welding Safety Gear
                new SeedProduct("prod_safe_karam_helmet", "cat_safety_gear", "Karam Auto-Darkening Helmet",
                        "KRM-HLM-DIN13", "Karam", "DIN 9-13 Solar Auto-Shade", "Pieces", 0, 5),
                new SeedProduct("prod_safe_udyogi_gloves", "cat_safety_gear", "Udyogi Split Leather Gloves",
                        "UDY-GLV-16KV", "Udyogi", "16-Inch Kevlar Stitched", "Pairs", 0, 15),
                new SeedProduct("prod_safe_3m_goggles", "cat_safety_gear", "3M Clear Safety Goggles",
                        "3M-GOG-AFUV", "3M", "Anti-Fog Polycarbonate UV/IR", "Pieces", 0, 12),

                // Category 5: Holders & Cable Spares
                new SeedProduct("prod_spare_esab_holder600", "cat_holders_spares", "ESAB Handy 600A Electrode Holder",
                        "ESB-HLD-600A", "ESAB", "Heavy Brass Jaw 600A", "Pieces", 0, 8),
                new SeedProduct("prod_spare_earth_clamp500", "cat_holders_spares", "Heavy Duty 500A Earth Clamp",
                        "WLD-ECL-500A", "WeldCraft", "Copper Braided 500A", "Pieces", 0, 8),
                new SeedProduct("prod_spare_finolex_cable50", "cat_holders_spares", "Finolex Copper Welding Cable",
                        "FNL-CBL-50SQ10", "Finolex", "50 sq.mm HOFR (10m Roll)", "Rolls", 0, 5),

                // Category 6: Gas Regulators & Torches
                new SeedProduct("prod_gas_messer_oxy_reg", "cat_gas_torches", "Messer Double-Stage Oxygen Regulator",
                        "MSR-REG-O2DS", "Messer", "Brass Forged Dual Gauge", "Pieces", 0, 5),
                new SeedProduct("prod_gas_esab_argon_flow", "cat_gas_torches", "ESAB Argon/CO2 Flowmeter",
                        "ESB-FLW-ARCO2", "ESAB", "0-25 LPM MIG/TIG Tube", "Pieces", 0, 4),
                new SeedProduct("prod_gas_nm250_torch", "cat_gas_torches", "NM-250 Gas Cutting Torch Set",
                        "WLD-TCH-NM250", "Victor/WeldCraft", "Heavy Brass Cutter + 3 Nozzles", "Sets", 0, 4)
        );

        for (SeedProduct sp : products) {
            if (productRepository.existsById(sp.productId())) {
                continue;
            }
            WeldProduct p = new WeldProduct();
            p.setProductId(sp.productId());
            p.setCategoryId(sp.categoryId());
            p.setName(sp.name());
            p.setSku(sp.sku());
            p.setBrand(sp.brand());
            p.setSizeSpec(sp.sizeSpec());
            p.setUnit(sp.unit());
            p.setStockQuantity(sp.stockQuantity());
            p.setMinStockAlert(sp.minStockAlert());
            p.setHasImage(false);
            p.setActive(true);
            p.setCreatedBy("system");
            p.setCreatedAt(now);
            p.setUpdatedAt(now);
            productRepository.save(p);
        }
    }

    private void ensureDepotInventoryRows() {
        long now = System.currentTimeMillis();
        List<WeldDepot> depots = depotRepository.findByActiveTrueOrderByDisplayOrderAscNameAsc();
        List<WeldProduct> products = productRepository.findByActiveTrueOrderByNameAsc();
        for (WeldDepot d : depots) {
            for (WeldProduct p : products) {
                if (depotInventoryRepository.findByDepotIdAndProductId(d.getDepotId(), p.getProductId()).isPresent()) {
                    continue;
                }
                WeldDepotInventory inv = new WeldDepotInventory();
                inv.setInventoryId("dinv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
                inv.setDepotId(d.getDepotId());
                inv.setProductId(p.getProductId());
                // Carry over non-zero default stock only to default depot if upgrading an existing product row
                int initial = d.isDefaultDepot() ? Math.max(0, p.getStockQuantity()) : 0;
                inv.setStockQuantity(initial);
                inv.setMinStockAlert(p.getMinStockAlert());
                inv.setUpdatedAt(now);
                depotInventoryRepository.save(inv);
            }
        }
    }

    private record SeedDepot(
            String depotId,
            String name,
            String code,
            String location,
            boolean defaultDepot,
            int displayOrder
    ) {}

    private record SeedCategory(
            String categoryId,
            String name,
            String description,
            String iconKey,
            String accentColorHex,
            int displayOrder
    ) {}

    private record SeedProduct(
            String productId,
            String categoryId,
            String name,
            String sku,
            String brand,
            String sizeSpec,
            String unit,
            int stockQuantity,
            int minStockAlert
    ) {}
}
