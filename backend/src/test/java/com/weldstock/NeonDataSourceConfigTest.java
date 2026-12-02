package com.weldstock;

import com.weldstock.config.NeonDataSourceConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NeonDataSourceConfigTest {

    @Test
    @DisplayName("Parses postgresql://, postgres://, jdbc:postgresql:// with sslmode=require and falls back to H2")
    void testNeonUrlParsingAndH2Fallback() {
        // 1. Standard Neon postgresql:// URI with URL-encoded credentials & sslmode=require
        NeonDataSourceConfig.ResolvedDataSourceSpec neonSpec = NeonDataSourceConfig.resolveSpec(
                "postgresql://neondb_owner:npg_Abc%40123+xyz@ep-cool-pooler.ap-southeast-1.aws.neon.tech/neondb?sslmode=require",
                null,
                null
        );
        assertTrue(neonSpec.postgreSql());
        assertEquals(NeonDataSourceConfig.ENGINE_NEON_POSTGRES, neonSpec.databaseEngine());
        assertEquals("org.postgresql.Driver", neonSpec.driverClassName());
        assertEquals("jdbc:postgresql://ep-cool-pooler.ap-southeast-1.aws.neon.tech:5432/neondb?sslmode=require",
                neonSpec.jdbcUrl());
        assertEquals("neondb_owner", neonSpec.username());
        assertEquals("npg_Abc@123+xyz", neonSpec.password());

        // 2. postgres:// scheme without sslmode and with custom port
        NeonDataSourceConfig.ResolvedDataSourceSpec postgresSpec = NeonDataSourceConfig.resolveSpec(
                "postgres://welduser:secret%231@db.neon.tech:5433/weldstock",
                null,
                null
        );
        assertTrue(postgresSpec.postgreSql());
        assertEquals("jdbc:postgresql://db.neon.tech:5433/weldstock?sslmode=require", postgresSpec.jdbcUrl());
        assertEquals("welduser", postgresSpec.username());
        assertEquals("secret#1", postgresSpec.password());

        // 3. postgresql:// with existing query param appends &sslmode=require
        NeonDataSourceConfig.ResolvedDataSourceSpec extraQuerySpec = NeonDataSourceConfig.resolveSpec(
                "postgresql://welduser:pass@db.neon.tech/weldstock?connect_timeout=10",
                null,
                null
        );
        assertEquals("jdbc:postgresql://db.neon.tech:5432/weldstock?connect_timeout=10&sslmode=require",
                extraQuerySpec.jdbcUrl());

        // 4. Direct jdbc:postgresql:// without sslmode appends sslmode=require
        NeonDataSourceConfig.ResolvedDataSourceSpec jdbcSpec = NeonDataSourceConfig.resolveSpec(
                "jdbc:postgresql://ep-direct.aws.neon.tech:5432/neondb",
                "pg_user",
                "pg_pass"
        );
        assertTrue(jdbcSpec.postgreSql());
        assertEquals("jdbc:postgresql://ep-direct.aws.neon.tech:5432/neondb?sslmode=require", jdbcSpec.jdbcUrl());
        assertEquals("pg_user", jdbcSpec.username());
        assertEquals("pg_pass", jdbcSpec.password());

        // 5. Missing URL falls back to H2 PostgreSQL-Mode
        NeonDataSourceConfig.ResolvedDataSourceSpec h2Spec = NeonDataSourceConfig.resolveSpec("   ", null, null);
        assertFalse(h2Spec.postgreSql());
        assertEquals(NeonDataSourceConfig.ENGINE_H2_POSTGRES_MODE, h2Spec.databaseEngine());
        assertEquals("org.h2.Driver", h2Spec.driverClassName());
        assertEquals(NeonDataSourceConfig.H2_POSTGRES_MODE_URL, h2Spec.jdbcUrl());
        assertEquals("sa", h2Spec.username());
        assertEquals("", h2Spec.password());
    }

    @Test
    @DisplayName("Configures HikariCP pool sizing (max=5, min=1) and runs db/schema.sql across all 7 tables")
    void testHikariPoolAndSchemaInitializationOnH2Fallback() {
        NeonDataSourceConfig config = new NeonDataSourceConfig();
        DataSource ds = config.dataSource(new MockEnvironment());
        try {
            assertInstanceOf(HikariDataSource.class, ds);
            HikariDataSource hikari = (HikariDataSource) ds;
            assertEquals(5, hikari.getMaximumPoolSize());
            assertEquals(1, hikari.getMinimumIdle());

            JdbcTemplate jdbc = new JdbcTemplate(ds);
            Integer ping = jdbc.queryForObject("SELECT 1", Integer.class);
            assertEquals(1, ping);

            List<String> expectedTables = List.of(
                    "weld_users",
                    "weld_depots",
                    "weld_depot_inventory",
                    "weld_categories",
                    "weld_products",
                    "weld_product_images",
                    "weld_inventory_transactions",
                    "weld_inventory_transaction_items",
                    "weld_audit_logs"
            );
            for (String table : expectedTables) {
                Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
                assertNotNull(count, "Expected table to exist: " + table);
            }
        } finally {
            if (ds instanceof HikariDataSource hikari) {
                hikari.close();
            }
        }
    }
}
