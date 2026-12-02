package com.weldstock.controller;

import com.weldstock.config.NeonDataSourceConfig;
import com.weldstock.dto.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final NeonDataSourceConfig dataSourceConfig;

    public HealthController(JdbcTemplate jdbcTemplate, NeonDataSourceConfig dataSourceConfig) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSourceConfig = dataSourceConfig;
    }

    @GetMapping("/health")
    public ResponseEntity<ApiResponse<Map<String, Object>>> health() {
        boolean dbConnected = false;
        try {
            Integer ping = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dbConnected = (ping != null && ping == 1);
        } catch (Exception ignored) {
            dbConnected = false;
        }

        long depotsCount = dbConnected ? safeCount("SELECT COUNT(*) FROM weld_depots WHERE is_active = TRUE") : 0L;
        long categoriesCount = dbConnected ? safeCount("SELECT COUNT(*) FROM weld_categories") : 0L;
        long productsCount = dbConnected ? safeCount("SELECT COUNT(*) FROM weld_products WHERE is_active = TRUE") : 0L;
        long transactionsCount = dbConnected ? safeCount("SELECT COUNT(*) FROM weld_inventory_transactions") : 0L;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", dbConnected ? "UP" : "DOWN");
        payload.put("service", "weldstock-backend");
        payload.put("hosting", "Render");
        payload.put("runtime", "Java 21 LTS + Spring Boot 3.2.3");
        payload.put("database", dataSourceConfig.getDatabaseEngine());
        payload.put("dbConnected", dbConnected);
        payload.put("depotsCount", depotsCount);
        payload.put("categoriesCount", categoriesCount);
        payload.put("productsCount", productsCount);
        payload.put("transactionsCount", transactionsCount);
        payload.put("timestamp", System.currentTimeMillis());

        if (!dbConnected) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error("DB_UNAVAILABLE", "Database health check failed", payload));
        }

        return ResponseEntity.ok(ApiResponse.ok("WeldStock Backend is healthy and operational", payload));
    }

    private long safeCount(String sql) {
        try {
            Long count = jdbcTemplate.queryForObject(sql, Long.class);
            return count != null ? count : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }
}
