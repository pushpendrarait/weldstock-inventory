package com.weldstock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.weldstock.config.NeonDataSourceConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class WeldStockIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("token").asText();
    }

    @Test
    @DisplayName("GET /api/v1/health executes SELECT 1 and reports UP with seeded counts")
    void testHealthEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.timestamp").isNumber())
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.service").value("weldstock-backend"))
                .andExpect(jsonPath("$.data.hosting").value("Render"))
                .andExpect(jsonPath("$.data.runtime").value("Java 21 LTS + Spring Boot 3.2.3"))
                .andExpect(jsonPath("$.data.database").value(NeonDataSourceConfig.ENGINE_H2_POSTGRES_MODE))
                .andExpect(jsonPath("$.data.dbConnected").value(true))
                .andExpect(jsonPath("$.data.categoriesCount", greaterThanOrEqualTo(6)))
                .andExpect(jsonPath("$.data.productsCount", greaterThanOrEqualTo(19)))
                .andExpect(jsonPath("$.data.transactionsCount", greaterThanOrEqualTo(0)));
    }

    @Test
    @DisplayName("Auth login, register, /me, seeded accounts, duplicate guard, and 401 JSON enforcement")
    void testAuthAndSecurityBoundaries() throws Exception {
        // Unauthorized requests return clean JSON 401
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // Invalid login -> 401 INVALID_CREDENTIALS
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "operator1",
                                "password", "WrongPass123"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        // All 3 seeded users can sign in
        loginAndGetToken("admin", "WeldAdmin@2026");
        loginAndGetToken("storekeeper", "Store@2026");
        String opToken = loginAndGetToken("operator1", "WeldStock@2026");

        // /api/v1/auth/me returns operator1 profile
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.username").value("operator1"))
                .andExpect(jsonPath("$.data.fullName").value("Ramesh Kumar"))
                .andExpect(jsonPath("$.data.role").value("ROLE_OPERATOR"));

        // Self-service registration -> 201 Created
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "welder_amit",
                                "password", "Weld@2026",
                                "fullName", "Amit Verma",
                                "businessName", "Amit Fabrication Depot"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresInSeconds").value(86400))
                .andExpect(jsonPath("$.data.user.username").value("welder_amit"))
                .andExpect(jsonPath("$.data.user.role").value("ROLE_OPERATOR"))
                .andReturn();

        String newToken = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("token").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("welder_amit"));

        // Case-insensitive duplicate registration -> 409 Conflict
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "Welder_Amit",
                                "password", "Weld@2026",
                                "fullName", "Amit Duplicate"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("DUPLICATE_USERNAME"));
    }

    @Test
    @DisplayName("Categories & Products catalog, inline category creation, and opening stock ledger")
    void testCategoriesAndProductCreationWithInlineCategoryAndOpeningStock() throws Exception {
        String token = loginAndGetToken("operator1", "WeldStock@2026");

        // Verify 6 seeded categories in order
        mockMvc.perform(get("/api/v1/categories")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(6))))
                .andExpect(jsonPath("$.data[0].categoryId").value("cat_electrodes"))
                .andExpect(jsonPath("$.data[0].name").value("Welding Electrodes"))
                .andExpect(jsonPath("$.data[0].productCount", greaterThanOrEqualTo(4)));

        // Create explicit category & reject case-insensitive duplicate
        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Flux & Brazing Powders",
                                "description", "Borax and silver brazing flux",
                                "iconKey", "flux",
                                "accentColorHex", "#00695C"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Flux & Brazing Powders"));

        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "flux & brazing powders"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CATEGORY"));

        // Verify seeded Mangalam 6013 exists with 0 initial stock
        mockMvc.perform(get("/api/v1/products")
                        .param("categoryId", "cat_electrodes")
                        .param("q", "Mangalam 6013")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value("prod_elec_mangalam_6013"))
                .andExpect(jsonPath("$.data[0].name").value("Mangalam 6013"))
                .andExpect(jsonPath("$.data[0].categoryName").value("Welding Electrodes"))
                .andExpect(jsonPath("$.data[0].stockQuantity").value(0));

        // Create product with inline newCategoryName + openingStock > 0
        MvcResult prodRes = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newCategoryName", "Silver Brazing Alloys",
                                "name", "Silver Brazing Rod 45%",
                                "brand", "Harris",
                                "sizeSpec", "2.0mm x 500mm",
                                "unit", "Tubes",
                                "openingStock", 25,
                                "minStockAlert", 5
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.categoryName").value("Silver Brazing Alloys"))
                .andExpect(jsonPath("$.data.stockQuantity").value(25))
                .andExpect(jsonPath("$.data.hasImage").value(false))
                .andReturn();

        String createdProductId = objectMapper.readTree(prodRes.getResponse().getContentAsString())
                .path("data").path("productId").asText();

        // Single product lookup
        mockMvc.perform(get("/api/v1/products/{id}", createdProductId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(createdProductId))
                .andExpect(jsonPath("$.data.stockQuantity").value(25));

        // Verify opening stock ADD ledger transaction was created automatically
        mockMvc.perform(get("/api/v1/transactions")
                        .param("type", "ADD")
                        .param("q", "OPENING-STOCK")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].billNumber").value("OPENING-STOCK"))
                .andExpect(jsonPath("$.data[0].challanNumber").value("INIT"))
                .andExpect(jsonPath("$.data[0].items[0].productId").value(createdProductId))
                .andExpect(jsonPath("$.data[0].items[0].stockBefore").value(0))
                .andExpect(jsonPath("$.data[0].items[0].stockAfter").value(25));
    }

    @Test
    @DisplayName("Image BYTEA round-trip via inline JSON, multipart POST, base64 PUT, size & MIME guards")
    void testProductImageByteaRoundTrip() throws Exception {
        String token = loginAndGetToken("operator1", "WeldStock@2026");

        byte[] sampleJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F'};
        String jpegBase64 = Base64.getEncoder().encodeToString(sampleJpeg);

        // 1. Create product with inline imageBase64
        MvcResult createRes = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "categoryId", "cat_electrodes",
                                "name", "Mangalam 6013 Photo Test",
                                "unit", "Boxes",
                                "openingStock", 10,
                                "imageBase64", jpegBase64,
                                "imageContentType", "image/jpeg"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.hasImage").value(true))
                .andReturn();

        String productId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("productId").asText();

        // GET raw bytes is PermitAll and sets Content-Type + Cache-Control
        mockMvc.perform(get("/api/v1/products/{id}/image", productId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(header().string("Cache-Control", containsString("max-age=300")))
                .andExpect(content().bytes(sampleJpeg));

        // 2. Replace via multipart/form-data POST
        byte[] samplePng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        MockMultipartFile pngFile = new MockMultipartFile("file", "electrode.png", "image/png", samplePng);

        mockMvc.perform(multipart("/api/v1/products/{id}/image", productId)
                        .file(pngFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasImage").value(true))
                .andExpect(jsonPath("$.data.imageUrl").value("/api/v1/products/" + productId + "/image"));

        mockMvc.perform(get("/api/v1/products/{id}/image", productId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(samplePng));

        // 3. Replace via PUT JSON base64
        byte[] sampleWebp = new byte[]{'R', 'I', 'F', 'F', 0x20, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 1, 2};
        mockMvc.perform(put("/api/v1/products/{id}/image", productId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "imageBase64", Base64.getEncoder().encodeToString(sampleWebp),
                                "contentType", "image/webp"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasImage").value(true));

        mockMvc.perform(get("/api/v1/products/{id}/image", productId))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/webp"))
                .andExpect(content().bytes(sampleWebp));

        // 4. Reject > 2 MB upload with 413 IMAGE_TOO_LARGE
        byte[] oversized = new byte[(2 * 1024 * 1024) + 128];
        MockMultipartFile bigFile = new MockMultipartFile("file", "huge.jpg", "image/jpeg", oversized);
        mockMvc.perform(multipart("/api/v1/products/{id}/image", productId)
                        .file(bigFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));

        // 5. Reject non-image content type with 415 UNSUPPORTED_MEDIA_TYPE
        MockMultipartFile textFile = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "not an image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/products/{id}/image", productId)
                        .file(textFile)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // 6. Product without image returns 404
        mockMvc.perform(get("/api/v1/products/prod_elec_mangalam_7018/image"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("ACID + ADD and - SELL checkout, Bill/Challan validation, and Ledger history")
    void testAddSellTransactionsAndLedger() throws Exception {
        String token = loginAndGetToken("operator1", "WeldStock@2026");

        // Create isolated test products for deterministic stock math
        String pA = createTestProduct(token, "Acid Test 6013", 50);
        String pB = createTestProduct(token, "Acid Test 7018", 30);

        // Missing billNumber / challanNumber -> 400 Bad Request
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "ADD",
                                "billNumber", "   ",
                                "challanNumber", "CH-100",
                                "items", List.of(Map.of("productId", pA, "quantity", 5))
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Batch ADD (+): pA +15 -> 65, pB +10 -> 40
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "ADD",
                                "billNumber", "BILL-IN-9001",
                                "challanNumber", "CH-IN-4001",
                                "comment", "Morning supplier receipt",
                                "items", List.of(
                                        Map.of("productId", pB, "quantity", 10),
                                        Map.of("productId", pA, "quantity", 15)
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.txnType").value("ADD"))
                .andExpect(jsonPath("$.data.billNumber").value("BILL-IN-9001"))
                .andExpect(jsonPath("$.data.challanNumber").value("CH-IN-4001"))
                .andExpect(jsonPath("$.data.totalItems").value(2))
                .andExpect(jsonPath("$.data.totalUnits").value(25));

        // Batch SELL (-): pA -20 -> 45, pB -5 -> 35 (using actionType alias & empty comment)
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "actionType", "SELL",
                                "billNumber", "BILL-OUT-9002",
                                "challanNumber", "CH-OUT-4002",
                                "comment", "",
                                "items", List.of(
                                        Map.of("productId", pA, "quantity", 20),
                                        Map.of("productId", pB, "quantity", 5)
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.txnType").value("SELL"))
                .andExpect(jsonPath("$.data.totalItems").value(2))
                .andExpect(jsonPath("$.data.totalUnits").value(25));

        // Verify live stock levels
        mockMvc.perform(get("/api/v1/products/{id}", pA)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(45));
        mockMvc.perform(get("/api/v1/products/{id}", pB)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(35));

        // Verify ledger query & nested items
        mockMvc.perform(get("/api/v1/transactions")
                        .param("type", "SELL")
                        .param("q", "BILL-OUT-9002")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].billNumber").value("BILL-OUT-9002"))
                .andExpect(jsonPath("$.data[0].challanNumber").value("CH-OUT-4002"))
                .andExpect(jsonPath("$.data[0].createdByUsername").value("operator1"))
                .andExpect(jsonPath("$.data[0].items", hasSize(2)));
    }

    @Test
    @DisplayName("Insufficient stock returns 409 INSUFFICIENT_STOCK and rolls back ALL items atomically")
    void testInsufficientStockAtomicRollback() throws Exception {
        String token = loginAndGetToken("operator1", "WeldStock@2026");

        String p1 = createTestProduct(token, "Rollback Item A", 20);
        String p2 = createTestProduct(token, "Rollback Item B", 3);

        // Item 1 passes (20 >= 5), Item 2 fails (3 < 4) -> entire batch MUST roll back!
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "SELL",
                                "billNumber", "BILL-FAIL-409",
                                "challanNumber", "CH-FAIL-409",
                                "comment", "Should roll back cleanly",
                                "items", List.of(
                                        Map.of("productId", p1, "quantity", 5),
                                        Map.of("productId", p2, "quantity", 4)
                                )
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.data.productId").value(p2))
                .andExpect(jsonPath("$.data.requestedQty").value(4))
                .andExpect(jsonPath("$.data.availableQty").value(3));

        // Verify Item 1 stock was NOT modified (remains 20) and Item 2 remains 3
        mockMvc.perform(get("/api/v1/products/{id}", p1)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(20));
        mockMvc.perform(get("/api/v1/products/{id}", p2)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(3));

        // Verify no transaction header was committed for BILL-FAIL-409
        mockMvc.perform(get("/api/v1/transactions")
                        .param("q", "BILL-FAIL-409")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("Concurrent SELL race condition is serialized by FOR UPDATE row locks (1 succeeds, 1 returns 409)")
    void testConcurrentSellRowLocking() throws Exception {
        String token1 = loginAndGetToken("operator1", "WeldStock@2026");
        String token2 = loginAndGetToken("storekeeper", "Store@2026");

        String raceProductId = createTestProduct(token1, "Concurrent Race Electrode", 5);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        List<Callable<Integer>> tasks = List.of(
                () -> executeConcurrentSell(token1, raceProductId, "BILL-RACE-1", "CH-RACE-1", ready, start),
                () -> executeConcurrentSell(token2, raceProductId, "BILL-RACE-2", "CH-RACE-2", ready, start)
        );

        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> task : tasks) {
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) {
                statuses.add(f.get());
            }
            statuses.sort(Integer::compareTo);
            assertEquals(List.of(201, 409), statuses,
                    "Exactly one concurrent SELL should succeed (201) and the second must fail (409)");

            mockMvc.perform(get("/api/v1/products/{id}", raceProductId)
                            .header("Authorization", "Bearer " + token1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.stockQuantity").value(1));
        } finally {
            pool.shutdownNow();
        }
    }

    private int executeConcurrentSell(String token,
                                      String productId,
                                      String billNo,
                                      String challanNo,
                                      CountDownLatch ready,
                                      CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        MvcResult res = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "SELL",
                                "billNumber", billNo,
                                "challanNumber", challanNo,
                                "items", List.of(Map.of("productId", productId, "quantity", 4))
                        ))))
                .andReturn();
        return res.getResponse().getStatus();
    }

    @Test
    @DisplayName("Multi-depot independent inventory isolation, zero seed stock, and Admin-only Depot creation")
    void testZeroSeedStockAndMultiDepotIsolation() throws Exception {
        String opToken = loginAndGetToken("operator1", "WeldStock@2026");
        String adminToken = loginAndGetToken("admin", "WeldAdmin@2026");

        // All 3 seeded depots exist
        mockMvc.perform(get("/api/v1/depots")
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.data[0].depotId").value("depot_thane_main"));

        // Non-admin cannot create a depot
        mockMvc.perform(post("/api/v1/depots")
                        .header("Authorization", "Bearer " + opToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Unauthorized Depot",
                                "code", "UNAUTH"
                        ))))
                .andExpect(status().isForbidden());

        // Admin creates a new depot
        MvcResult depotRes = mockMvc.perform(post("/api/v1/depots")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Pune Chakan Depot",
                                "code", "PNQ-04",
                                "location", "Chakan MIDC"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Pune Chakan Depot"))
                .andExpect(jsonPath("$.data.totalStock").value(0))
                .andReturn();

        String puneDepotId = objectMapper.readTree(depotRes.getResponse().getContentAsString())
                .path("data").path("depotId").asText();

        // Create an isolated product in Thane Main Depot with 0 opening stock
        String prodId = createTestProduct(adminToken, "Multi-Depot E7018", 0);

        // Add +30 exclusively to Thane Main Depot
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + opToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "ADD",
                                "depotId", "depot_thane_main",
                                "billNumber", "BILL-DEP-THN-1",
                                "challanNumber", "CH-DEP-THN-1",
                                "items", List.of(Map.of("productId", prodId, "quantity", 30))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.depotId").value("depot_thane_main"))
                .andExpect(jsonPath("$.data.depotName").value("Thane Main Depot"));

        // Thane Main shows 30, while Bhiwandi & Pune remain 0
        mockMvc.perform(get("/api/v1/products/{id}", prodId)
                        .param("depotId", "depot_thane_main")
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(30))
                .andExpect(jsonPath("$.data.totalGlobalStock").value(30));

        mockMvc.perform(get("/api/v1/products/{id}", prodId)
                        .param("depotId", puneDepotId)
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(0))
                .andExpect(jsonPath("$.data.totalGlobalStock").value(30));

        // Selling from Pune Chakan Depot must fail with 409 because Pune has 0 stock
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + opToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "SELL",
                                "depotId", puneDepotId,
                                "billNumber", "BILL-DEP-PNQ-FAIL",
                                "challanNumber", "CH-DEP-PNQ-FAIL",
                                "items", List.of(Map.of("productId", prodId, "quantity", 5))
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // Selling 10 from Thane succeeds -> Thane=20, Bhiwandi=0
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + opToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "txnType", "SELL",
                                "depotId", "depot_thane_main",
                                "billNumber", "BILL-DEP-THN-2",
                                "challanNumber", "CH-DEP-THN-2",
                                "items", List.of(Map.of("productId", prodId, "quantity", 10))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].stockAfter").value(20));

        // Verify depot filter on ledger
        mockMvc.perform(get("/api/v1/transactions")
                        .param("depotId", puneDepotId)
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("Admin-only product edit and delete with RBAC enforcement and ledger archive safety")
    void testAdminProductEditAndDeleteRbac() throws Exception {
        String opToken = loginAndGetToken("operator1", "WeldStock@2026");
        String adminToken = loginAndGetToken("admin", "WeldAdmin@2026");

        String cleanProdId = createTestProduct(adminToken, "Admin Editable SKU", 0);
        String historyProdId = createTestProduct(adminToken, "Admin Archive SKU", 12);

        // Non-admin blocked from PUT and DELETE
        mockMvc.perform(put("/api/v1/products/{id}", cleanProdId)
                        .header("Authorization", "Bearer " + opToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Hacked Name",
                                "categoryId", "cat_electrodes"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/products/{id}", cleanProdId)
                        .header("Authorization", "Bearer " + opToken))
                .andExpect(status().isForbidden());

        // Admin edits product metadata, depot stock, and image
        byte[] sampleJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F'};
        mockMvc.perform(put("/api/v1/products/{id}", cleanProdId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "categoryId", "cat_filler_wires",
                                "name", "Admin Edited MIG Wire",
                                "brand", "ESAB",
                                "sizeSpec", "1.2mm Spool",
                                "unit", "Spools",
                                "depotId", "depot_bhiwandi",
                                "stockQuantity", 44,
                                "minStockAlert", 6,
                                "imageBase64", Base64.getEncoder().encodeToString(sampleJpeg),
                                "imageContentType", "image/jpeg"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Admin Edited MIG Wire"))
                .andExpect(jsonPath("$.data.categoryId").value("cat_filler_wires"))
                .andExpect(jsonPath("$.data.stockQuantity").value(44))
                .andExpect(jsonPath("$.data.depotId").value("depot_bhiwandi"))
                .andExpect(jsonPath("$.data.hasImage").value(true));

        // Admin hard-deletes clean product (no ledger history)
        mockMvc.perform(delete("/api/v1/products/{id}", cleanProdId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true))
                .andExpect(jsonPath("$.data.archived").value(false));

        mockMvc.perform(get("/api/v1/products/{id}", cleanProdId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        // Admin deletes product with ledger history -> archived softly, hidden from catalog
        mockMvc.perform(delete("/api/v1/products/{id}", historyProdId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true))
                .andExpect(jsonPath("$.data.archived").value(true));

        mockMvc.perform(get("/api/v1/products/{id}", historyProdId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    private String createTestProduct(String token, String name, int openingStock) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "categoryId", "cat_electrodes",
                                "name", name,
                                "unit", "Boxes",
                                "openingStock", openingStock
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("productId").asText();
    }
}
