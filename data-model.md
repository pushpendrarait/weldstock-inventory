# Data Model Specification: WeldStock Inventory (Neon Serverless PostgreSQL)

**Mission Slug:** `001-weldstock-inventory-mvp`  
**Architecture:** Tier 1 (Native Android Jetpack Compose) $\leftrightarrow$ Tier 2 (Render Java 21 / Spring Boot 3.2.3) $\leftrightarrow$ Tier 3 (Neon Serverless PostgreSQL)  
**Governing Agent:** `weldstock-db` (Database Creation Expert)  
**DDL Source of Truth:** [`backend/src/main/resources/db/schema.sql`](backend/src/main/resources/db/schema.sql)  
**Verified Compatibility:** Neon Serverless PostgreSQL 15/16 & H2 2.2.x (`MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`)

---

## 1. Architecture & Persistence Overview

WeldStock Inventory uses a **9-table multi-depot relational schema** hosted on **Neon Serverless PostgreSQL (PG 15/16)** for production cloud persistence, while remaining **100% DDL and query compatible with embedded H2 in PostgreSQL mode** (`MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`) for fast, isolated Maven unit and integration testing.

### 1.1 Key Design Conventions
- **UTC Epoch Millisecond Timestamps (`BIGINT`):** All timestamps (`created_at`, `updated_at`) are stored as signed 64-bit integers (`BIGINT`) representing UTC epoch milliseconds (`System.currentTimeMillis()`), eliminating timezone drift across Render containers, Neon instances, and Android clients (`Asia/Kolkata` display formatting happens at the presentation layer).
- **Idempotent DDL Only (`schema.sql`):** `backend/src/main/resources/db/schema.sql` contains exclusively `CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS` statements—with zero `DROP`, `TRUNCATE`, or `INSERT` statements—making repeated container startups completely safe.
- **Startup Java Seeding (`DataSeeder`):** Default operator/admin credentials (with live `BCryptPasswordEncoder` password hashes) and the welding inventory starter catalog are inserted idempotently by the Spring Boot `DataSeeder` component on startup rather than static SQL `INSERT`s.
- **Native Binary Image Storage (`BYTEA`):** Optional uploaded product images are stored directly as PostgreSQL `BYTEA` payloads in `weld_product_images` with metadata (`content_type`, `size_bytes`, `updated_at`) and an eager boolean projection (`has_image`) on `weld_products` for fast catalog list rendering without fetching binary blobs.
  > **Hibernate / JDBC Implementation Note:** When persisting `image_data BYTEA` from Spring Boot, use `JdbcTemplate` (`ps.setBytes(...)` / `rs.getBytes(...)`) or JPA `@JdbcTypeCode(SqlTypes.VARBINARY)` + `@Column(columnDefinition = "BYTEA")`. **Do NOT use `@Lob`** on PostgreSQL `byte[]` fields, as Hibernate maps `@Lob` to PostgreSQL `OID` large objects instead of `BYTEA`.
- **Cross-Engine JSON Audit Payloads (`TEXT`):** Structured audit metadata in `weld_audit_logs.details_json` is persisted as UTF-8 JSON inside standard `TEXT` rather than PostgreSQL-specific `JSONB`, ensuring identical JDBC binding across Neon PostgreSQL and H2 PostgreSQL-Mode.
- **Strict Referential Integrity & Soft-Delete Policy:** Foreign keys enforce category assignment (`weld_products.category_id` $\rightarrow$ `weld_categories.category_id`, `ON DELETE RESTRICT`), image lifecycle (`weld_product_images.product_id` $\rightarrow$ `weld_products.product_id`, `ON DELETE CASCADE`), and immutable stock ledger integrity (`weld_inventory_transaction_items.txn_id` $\rightarrow$ `weld_inventory_transactions.txn_id`, `ON DELETE CASCADE`; `weld_inventory_transaction_items.product_id` $\rightarrow$ `weld_products.product_id`, `ON DELETE RESTRICT`). Products with ledger history are archived via `is_active = FALSE` rather than hard-deleted.

---

## 2. HikariCP Connection Sizing & JDBC Profiles

Neon Serverless PostgreSQL Free Tier allocates shared compute (0.25–2 CU) that **scales to zero after ~5 minutes of inactivity**. Configure Spring Boot's `HikariDataSource` (`NeonDataSourceConfig`) with the following parameters:

| Property | Recommended Value | Rationale for Neon Free Tier + Render |
| :--- | :--- | :--- |
| `maximumPoolSize` | `5` | Prevents connection saturation across Render instances while staying safely inside Neon Free Tier connection limits. |
| `minimumIdle` | `1` | Keeps idle pool footprint minimal so Neon compute can scale to zero cleanly during quiet periods. |
| `idleTimeout` | `300000` (5 min) | Evicts excess connections aligned with Neon's scale-to-zero inactivity window. |
| `maxLifetime` | `600000` (10 min) | Recycles connections before stale TCP sockets accumulate across Neon compute wake-ups. |
| `connectionTimeout` | `30000` (30 sec) | Provides headroom for Neon serverless cold-start wake-up (typically 1–3 seconds). |
| JDBC `sslmode` | `require` | Enforces TLS transport between Render Java 21 middleware and Neon (`jdbc:postgresql://<host>/<db>?sslmode=require`). |

**Local / Maven Test JDBC URL (H2 PostgreSQL-Mode):**
```properties
jdbc:h2:mem:weldstockdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1
```

**Spring Boot JPA & SQL Initialization Properties:**
```properties
spring.jpa.hibernate.ddl-auto=none
spring.jpa.open-in-view=false
spring.sql.init.mode=never
```
*(Schema execution is driven programmatically via `ResourceDatabasePopulator` on `classpath:db/schema.sql` before `DataSeeder` runs.)*

---

## 3. Entity-Relationship Overview

```mermaid
erDiagram
    weld_depots ||--o{ weld_depot_inventory : "tracks stock (depot_id)"
    weld_depots ||--o{ weld_inventory_transactions : "scopes batches (depot_id)"
    weld_categories ||--o{ weld_products : "categorizes (category_id)"
    weld_products ||--o| weld_product_images : "stores photo (product_id)"
    weld_products ||--o{ weld_depot_inventory : "per-depot stock (product_id)"
    weld_products ||--o{ weld_inventory_transaction_items : "tracks movements (product_id)"
    weld_inventory_transactions ||--|{ weld_inventory_transaction_items : "contains lines (txn_id)"
    weld_users ||--o{ weld_inventory_transactions : "submits (created_by_uid)"
    weld_users ||--o{ weld_audit_logs : "performs (actor_uid)"
```

---

## 4. ACID Inventory Transaction & Pessimistic Locking Flow (`+ ADD` vs `- SELL`)

WeldStock enforces a **Single-Mode Cart Invariant**: every cart checkout is strictly either **`ADD`** (`+` Stock In / Purchase Receipt) or **`SELL`** (`-` Stock Out / Dispatch Sale)—never both in a single transaction. Every checkout also requires non-blank **`bill_number`** and **`challan_number`** alongside an optional **`comment_text`**.

### 4.1 Multi-Row Deadlock Prevention & Row-Locking Lifecycle

All checkout operations run inside a single Spring `@Transactional(isolation = Isolation.READ_COMMITTED)` boundary:

1. **Pre-Validation & Line Aggregation:**
   - Verify `txn_type` is `'ADD'` or `'SELL'`.
   - Verify `bill_number` and `challan_number` are non-blank.
   - Aggregate duplicate `product_id` entries if present and validate all `quantity > 0`.
   - **Sort `product_id`s in ascending lexicographical order** prior to acquiring database locks. *(Consistent lock ordering prevents circular deadlocks when two operators check out overlapping items such as `Mangalam 6013` and `Mangalam 7018` concurrently in opposite cart orders.)*

2. **Acquire Pessimistic Row Locks (`SELECT ... FOR UPDATE`):**
   ```sql
   SELECT product_id, category_id, name, unit, stock_quantity, is_active
   FROM weld_products
   WHERE product_id = ?
   FOR UPDATE;
   ```
   *(Batch alternative verified on both PostgreSQL 15/16 and H2 PostgreSQL-Mode: `SELECT ... FROM weld_products WHERE product_id IN (...) ORDER BY product_id FOR UPDATE`.)*

3. **Stock Calculation & Underflow Guard:**
   - Confirm each locked product exists and `is_active = TRUE`.
   - Record `stock_before = row.stock_quantity`.
   - If `txn_type = 'ADD'`:
     - `stock_after = stock_before + quantity`
   - If `txn_type = 'SELL'`:
     - If `stock_before < quantity`, immediately throw an insufficient-stock domain exception (**HTTP `409 Conflict`**) and roll back the entire transaction—zero partial deductions occur.
     - Otherwise `stock_after = stock_before - quantity`.
   - Database-level constraint `chk_weld_products_stock_nonneg CHECK (stock_quantity >= 0)` acts as an unbreakable Tier 3 failsafe against negative inventory.

4. **Atomic Stock Update:**
   ```sql
   UPDATE weld_products
   SET stock_quantity = ?, updated_at = ?
   WHERE product_id = ?;
   ```

5. **Persist Immutable Transaction Header (`weld_inventory_transactions`):**
   - Insert `txn_id`, `txn_type`, `bill_number`, `challan_number`, `comment_text`, `total_items`, `total_units`, `created_by_uid`, `created_by_username`, and `created_at`.

6. **Persist Immutable Line-Item Snapshots (`weld_inventory_transaction_items`):**
   - Insert one row per cart product with snapshotted `product_name`, `category_name`, `unit`, `quantity`, `stock_before`, `stock_after`, and `created_at`. Because display fields are snapshotted at commit time, historical receipts remain intact even if a product name or unit is later edited.

7. **Record Audit Trail (`weld_audit_logs`) & Commit:**
   - Insert audit log entry (`INVENTORY_ADD_COMMITTED` or `INVENTORY_SELL_COMMITTED`) with JSON summary in `details_json`.
   - Commit transaction, atomically releasing all `FOR UPDATE` locks and making the updated stock and ledger visible simultaneously.

---

## 5. Complete Relational Table & Index Specifications (9 Tables)

> **Multi-Depot Extension:** `weld_depots` and `weld_depot_inventory` store independent per-depot stock quantities locked with `SELECT ... FOR UPDATE` on `(depot_id, product_id)`, while `weld_products.stock_quantity` tracks the synced aggregate total across active depots and `weld_inventory_transactions` records `depot_id` and `depot_name` on every batch.

### 5.1 `weld_users`
Stores authenticated depot operators and administrators for username/password + JWT authentication.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `uid` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Stable UUID or seeded user ID (`usr_admin_01`) |
| `username` | `VARCHAR(255)` | `UNIQUE (uq_weld_users_username)` | `NO` | Case-normalized login username |
| `password_hash` | `VARCHAR(255)` | — | `NO` | BCrypt password hash (never returned in API responses) |
| `full_name` | `VARCHAR(255)` | — | `NO` | Operator/admin display name |
| `business_name` | `VARCHAR(255)` | — | `YES` | Welding depot / shop name |
| `role` | `VARCHAR(64)` | `DEFAULT 'ROLE_OPERATOR'` | `NO` | `'ROLE_ADMIN'` or `'ROLE_OPERATOR'` |
| `is_active` | `BOOLEAN` | `DEFAULT TRUE` | `NO` | Soft-disable flag for suspended accounts |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `uq_weld_users_username (username)` (unique), `idx_weld_users_role (role)`, `idx_weld_users_is_active (is_active)`

---

### 5.2 `weld_categories`
Stores BigBasket/Instamart-style visual inventory categories for the home category rail and product filtering.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `category_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Category identifier (e.g., `cat_electrodes`) |
| `name` | `VARCHAR(255)` | `UNIQUE (uq_weld_categories_name)` | `NO` | Unique display name (`Welding Electrodes`) |
| `description` | `TEXT` | — | `YES` | Category summary text |
| `icon_key` | `VARCHAR(64)` | — | `YES` | Android Material/vector icon token (`electrode`) |
| `accent_color_hex` | `VARCHAR(16)` | — | `YES` | Card/pill tint hex (`#0C831F`) |
| `display_order` | `INTEGER` | `DEFAULT 0` | `NO` | Ascending rail sort priority |
| `created_by` | `VARCHAR(255)` | — | `YES` | Creator `uid` or `'system'` |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `uq_weld_categories_name (name)` (unique), `idx_weld_categories_display_order (display_order)`

---

### 5.3 `weld_products`
Stores all welding electrode, filler wire, abrasive wheel, safety gear, holder, and gas equipment SKUs with live stock levels.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `product_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Product identifier (e.g., `prod_elec_mangalam_6013`) |
| `category_id` | `VARCHAR(255)` | `FK -> weld_categories(category_id)` (`ON UPDATE CASCADE ON DELETE RESTRICT`) | `NO` | Parent category reference |
| `name` | `VARCHAR(255)` | — | `NO` | Display product title (`Mangalam 6013`) |
| `sku` | `VARCHAR(255)` | — | `YES` | Optional warehouse/manufacturer SKU (`MNG-6013-315`) |
| `brand` | `VARCHAR(255)` | — | `YES` | Manufacturer (`Mangalam`, `ESAB`, `Ador Welding`) |
| `size_spec` | `VARCHAR(255)` | — | `YES` | Gauge/dimensions (`3.15mm x 350mm`) |
| `unit` | `VARCHAR(64)` | `DEFAULT 'Boxes'` | `NO` | Stock counting unit (`Boxes`, `Spools`, `Pieces`, `Pairs`, `Sets`, `Rolls`, `Tubes`) |
| `stock_quantity` | `INTEGER` | `DEFAULT 0`, `CHECK (stock_quantity >= 0)` | `NO` | Current on-hand inventory locked via `FOR UPDATE` |
| `min_stock_alert` | `INTEGER` | `DEFAULT 10`, `CHECK (min_stock_alert >= 0)` | `NO` | Low-stock badge threshold |
| `has_image` | `BOOLEAN` | `DEFAULT FALSE` | `NO` | Fast flag indicating row exists in `weld_product_images` |
| `is_active` | `BOOLEAN` | `DEFAULT TRUE` | `NO` | Active catalog visibility (`FALSE` = soft-archived) |
| `created_by` | `VARCHAR(255)` | — | `YES` | Creator `uid` or `'system'` |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `idx_weld_products_category_id (category_id)`, `idx_weld_products_name (name)`, `idx_weld_products_sku (sku)`, `idx_weld_products_active_cat (is_active, category_id)`

---

### 5.4 `weld_product_images`
Stores optional product photos uploaded from Android camera/gallery as binary `BYTEA` payloads.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `product_id` | `VARCHAR(255)` | `PRIMARY KEY`, `FK -> weld_products(product_id)` (`ON UPDATE CASCADE ON DELETE CASCADE`) | `NO` | 1:1 link to parent product |
| `content_type` | `VARCHAR(64)` | `DEFAULT 'image/jpeg'` | `NO` | MIME type (`image/jpeg`, `image/png`, `image/webp`) |
| `image_data` | `BYTEA` | — | `NO` | Raw compressed binary image bytes |
| `size_bytes` | `INTEGER` | `CHECK (size_bytes >= 0)` | `NO` | Payload byte length for HTTP `Content-Length` |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds (usable as cache-buster / `ETag`) |

**Image Storage Guidelines:**
- Recommend client-side compression on Android (max 800px edge, JPEG ~75–80% quality, target < 300 KB) and backend upload cap (e.g., 2 MB) to preserve Neon Free Tier storage limits.
- When uploading/replacing an image, update `weld_product_images` and set `weld_products.has_image = TRUE, updated_at = ?` within the same `@Transactional` operation. Use cross-engine upsert (`UPDATE` first, then `INSERT` if `0` rows affected) for 100% H2 + PostgreSQL parity.

---

### 5.5 `weld_inventory_transactions`
Stores the checkout header for every single-mode `+ ADD` or `- SELL` inventory batch with mandatory Bill and Challan numbers.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `txn_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Unique transaction UUID / ID |
| `depot_id` | `VARCHAR(255)` | `FK -> weld_depots(depot_id)` | `YES` | Depot where the batch occurred (`depot_thane_main`, etc.) |
| `depot_name` | `VARCHAR(255)` | — | `YES` | Denormalized depot name snapshot |
| `txn_type` | `VARCHAR(16)` | — | `NO` | Canonical mode: `'ADD'` or `'SELL'` |
| `bill_number` | `VARCHAR(128)` | — | `NO` | Mandatory supplier/sales invoice number |
| `challan_number` | `VARCHAR(128)` | — | `NO` | Mandatory delivery/dispatch challan number |
| `comment_text` | `TEXT` | — | `YES` | Optional operator remarks / site note |
| `total_items` | `INTEGER` | `CHECK (total_items > 0)` | `NO` | Distinct line-item count in transaction |
| `total_units` | `INTEGER` | `CHECK (total_units > 0)` | `NO` | Sum of quantities across all items |
| `created_by_uid` | `VARCHAR(255)` | — | `NO` | Authenticated operator `uid` |
| `created_by_username` | `VARCHAR(255)` | — | `NO` | Denormalized operator username snapshot |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `idx_weld_txns_created_at (created_at)`, `idx_weld_txns_txn_type (txn_type)`, `idx_weld_txns_bill_number (bill_number)`, `idx_weld_txns_challan_number (challan_number)`, `idx_weld_txns_created_by_uid (created_by_uid)`, `idx_weld_txns_type_created_at (txn_type, created_at)`

---

### 5.6 `weld_inventory_transaction_items`
Immutable line-item stock ledger recording exact before/after stock snapshots per product per transaction.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `item_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Unique line-item ID |
| `txn_id` | `VARCHAR(255)` | `FK -> weld_inventory_transactions(txn_id)` (`ON UPDATE CASCADE ON DELETE CASCADE`) | `NO` | Parent transaction header |
| `product_id` | `VARCHAR(255)` | `FK -> weld_products(product_id)` (`ON UPDATE CASCADE ON DELETE RESTRICT`) | `NO` | Referenced product row |
| `product_name` | `VARCHAR(255)` | — | `NO` | Denormalized product name snapshot |
| `category_name` | `VARCHAR(255)` | — | `YES` | Denormalized category name snapshot |
| `unit` | `VARCHAR(64)` | — | `YES` | Denormalized stock unit snapshot |
| `quantity` | `INTEGER` | `CHECK (quantity > 0)` | `NO` | Positive units added or sold |
| `stock_before` | `INTEGER` | `CHECK (stock_before >= 0)` | `NO` | Locked stock before mutation |
| `stock_after` | `INTEGER` | `CHECK (stock_after >= 0)` | `NO` | Resulting stock after mutation |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `idx_weld_txn_items_txn_id (txn_id)`, `idx_weld_txn_items_product_id (product_id)`, `idx_weld_txn_items_created_at (created_at)`

---

### 5.7 `weld_audit_logs`
Append-only operational and security audit log covering logins, category/product creation, image uploads, and cart transactions.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `log_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Unique audit entry ID |
| `action` | `VARCHAR(64)` | — | `NO` | Event code (e.g., `USER_LOGIN`, `PRODUCT_CREATED`, `IMAGE_UPLOADED`, `STOCK_SELL_COMMITTED`) |
| `actor_uid` | `VARCHAR(255)` | — | `YES` | Actor `uid` (nullable for failed anonymous login attempts) |
| `actor_username` | `VARCHAR(255)` | — | `YES` | Actor username |
| `entity_type` | `VARCHAR(64)` | — | `YES` | Target entity (`USER`, `CATEGORY`, `PRODUCT`, `INVENTORY_TRANSACTION`) |
| `entity_id` | `VARCHAR(255)` | — | `YES` | Target record ID |
| `details_json` | `TEXT` | — | `YES` | JSON string with structured event context |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

**Indexes:** `idx_weld_audit_logs_action (action)`, `idx_weld_audit_logs_actor_uid (actor_uid)`, `idx_weld_audit_logs_entity (entity_type, entity_id)`, `idx_weld_audit_logs_created_at (created_at)`

---

### 5.8 `weld_depots`
Warehouse / distribution depots allowing isolated inventory tracking and billing per branch.

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `depot_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Stable depot ID (`depot_thane_main`) |
| `name` | `VARCHAR(255)` | `UNIQUE (uq_weld_depots_name)` | `NO` | Depot display name (`Thane Main Depot`) |
| `code` | `VARCHAR(64)` | — | `YES` | Short branch code (`THN-01`) |
| `location` | `VARCHAR(255)` | — | `YES` | Street/industrial estate address |
| `is_default` | `BOOLEAN` | `DEFAULT FALSE` | `NO` | Default depot selected at login |
| `display_order` | `INTEGER` | `DEFAULT 0` | `NO` | Switcher sort order |
| `is_active` | `BOOLEAN` | `DEFAULT TRUE` | `NO` | Active visibility flag |
| `created_by` | `VARCHAR(255)` | — | `YES` | Admin creator `uid` or `'system'` |
| `created_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

---

### 5.9 `weld_depot_inventory`
Per-depot live stock ledger locked atomically during every checkout batch (`UNIQUE(depot_id, product_id)`).

| Column | SQL Type | Constraints / Default | Nullable | Description / Java Mapping |
| :--- | :--- | :--- | :--- | :--- |
| `inventory_id` | `VARCHAR(255)` | `PRIMARY KEY` | `NO` | Surrogate key for depot stock row |
| `depot_id` | `VARCHAR(255)` | `FK -> weld_depots(depot_id)` | `NO` | Target warehouse depot |
| `product_id` | `VARCHAR(255)` | `FK -> weld_products(product_id)` | `NO` | Referenced SKU |
| `stock_quantity` | `INTEGER` | `DEFAULT 0`, `CHECK (stock_quantity >= 0)` | `NO` | Per-depot on-hand balance (`0` on clean init) |
| `min_stock_alert` | `INTEGER` | `DEFAULT 10` | `NO` | Per-depot low-stock alert threshold |
| `updated_at` | `BIGINT` | — | `NO` | UTC epoch milliseconds |

---

## 6. Startup Seed Dataset Specification (`DataSeeder`)

Because password hashes require live `BCryptPasswordEncoder` generation, `schema.sql` contains zero DML rows. On application startup (after `schema.sql` runs), the Java `DataSeeder` inserts the following baseline records idempotently (checking existence by `username` / `category_id` / `product_id` so re-runs never duplicate or overwrite live stock edits).

### 6.1 Default Users (`weld_users`)

| `uid` | `username` | Default Demo Password (Hashed via BCrypt) | `full_name` | `business_name` | `role` | `is_active` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `usr_admin_01` | `admin` | `WeldAdmin@2026` *(or configured env override)* | `Rajesh Sharma` | `WeldStock Industrial Depot` | `ROLE_ADMIN` | `TRUE` |
| `usr_operator_01` | `operator1` | `WeldStock@2026` *(or configured env override)* | `Ramesh Kumar` | `WeldStock Industrial Depot` | `ROLE_OPERATOR` | `TRUE` |
| `usr_operator_02` | `storekeeper` | `Store@2026` *(or configured env override)* | `Suresh Patel` | `WeldStock Industrial Depot` | `ROLE_OPERATOR` | `TRUE` |

### 6.2 Welding Hardware & Electrode Categories (`weld_categories`)

| `category_id` | `name` | `description` | `icon_key` | `accent_color_hex` | `display_order` |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `cat_electrodes` | `Welding Electrodes` | `Mild steel rutile (E6013) & low-hydrogen (E7018) stick electrodes` | `electrode` | `#0C831F` | `1` |
| `cat_filler_wires` | `MIG & TIG Filler Wires` | `Copper-coated MIG spools (ER70S-6) and stainless/MS TIG rods` | `wire_spool` | `#1565C0` | `2` |
| `cat_cutting_grinding` | `Cutting & Grinding Wheels` | `Thin cut-off wheels, depressed-center grinding discs & flap discs` | `grinding_disc` | `#D84315` | `3` |
| `cat_safety_gear` | `Welding Safety Gear` | `Auto-darkening helmets, Kevlar leather gloves, aprons & goggles` | `safety_helmet` | `#F9A825` | `4` |
| `cat_holders_spares` | `Holders & Cable Spares` | `Heavy-duty electrode holders, earth clamps & copper welding cables` | `electrode_holder` | `#6A1B9A` | `5` |
| `cat_gas_torches` | `Gas Regulators & Torches` | `Oxygen/Argon/CO2 pressure regulators, flowmeters & cutting torches` | `gas_torch` | `#00838F` | `6` |

### 6.3 Starter Product Catalog (`weld_products` — Clean `0` Opening Stock)

All starter catalog items initialize with `stock_quantity = 0` across every seeded depot (`depot_thane_main`, `depot_bhiwandi`, `depot_navi_mumbai`) so warehouse operators start cleanly and build live depot balances through `+ ADD` receipts or Admin edits.

#### Category 1: `Welding Electrodes` (`cat_electrodes`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_elec_mangalam_6013` | `Mangalam 6013` | `MNG-6013-315` | `Mangalam` | `3.15mm x 350mm (MS Rutile)` | `Boxes` | `0` | `20` |
| `prod_elec_mangalam_7018` | `Mangalam 7018` | `MNG-7018-315` | `Mangalam` | `3.15mm x 450mm (Low Hydrogen)` | `Boxes` | `0` | `15` |
| `prod_elec_esab_e6013` | `ESAB Ferrods E6013` | `ESB-FER-6013-250` | `ESAB` | `2.50mm x 350mm` | `Boxes` | `0` | `20` |
| `prod_elec_ador_kingbond` | `Ador Kingbond` | `ADR-KB-6013-315` | `Ador Welding` | `3.15mm x 350mm (E6013)` | `Boxes` | `0` | `20` |

#### Category 2: `MIG & TIG Filler Wires` (`cat_filler_wires`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_wire_esab_er70s6_08` | `ESAB Autrod ER70S-6 MIG Wire` | `ESB-MIG-70S6-08` | `ESAB` | `0.8mm x 15kg Spool` | `Spools` | `0` | `10` |
| `prod_wire_ador_er70s6_12` | `Ador Migweld ER70S-6` | `ADR-MIG-70S6-12` | `Ador Welding` | `1.2mm x 15kg Spool` | `Spools` | `0` | `8` |
| `prod_wire_dh_tig_308l` | `D&H TIG Filler Rod ER308L` | `DH-TIG-308L-24` | `D&H Secheron` | `2.4mm x 1000mm (5kg Tube)` | `Tubes` | `0` | `8` |

#### Category 3: `Cutting & Grinding Wheels` (`cat_cutting_grinding`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_wheel_norton_cut4` | `Norton Cut-Off Wheel 4 Inch` | `NRT-CUT-107-12` | `Norton` | `107 x 1.2 x 16mm (25 Pcs/Box)` | `Boxes` | `0` | `15` |
| `prod_wheel_bosch_grind4` | `Bosch Expert Grinding Disc` | `BSH-GRD-100-60` | `Bosch` | `100 x 6.0 x 16mm (10 Pcs/Box)` | `Boxes` | `0` | `12` |
| `prod_wheel_cumi_flap60` | `Cumi Zirconia Flap Disc Grit 60` | `CMI-FLP-100-60` | `Cumi` | `100 x 16mm Grit 60` | `Pieces` | `0` | `20` |

#### Category 4: `Welding Safety Gear` (`cat_safety_gear`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_safe_karam_helmet` | `Karam Auto-Darkening Helmet` | `KRM-HLM-DIN13` | `Karam` | `DIN 9-13 Solar Auto-Shade` | `Pieces` | `0` | `5` |
| `prod_safe_udyogi_gloves` | `Udyogi Split Leather Gloves` | `UDY-GLV-16KV` | `Udyogi` | `16-Inch Kevlar Stitched` | `Pairs` | `0` | `15` |
| `prod_safe_3m_goggles` | `3M Clear Safety Goggles` | `3M-GOG-AFUV` | `3M` | `Anti-Fog Polycarbonate UV/IR` | `Pieces` | `0` | `12` |

#### Category 5: `Holders & Cable Spares` (`cat_holders_spares`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_spare_esab_holder600` | `ESAB Handy 600A Electrode Holder` | `ESB-HLD-600A` | `ESAB` | `Heavy Brass Jaw 600A` | `Pieces` | `0` | `8` |
| `prod_spare_earth_clamp500` | `Heavy Duty 500A Earth Clamp` | `WLD-ECL-500A` | `WeldCraft` | `Copper Braided 500A` | `Pieces` | `0` | `8` |
| `prod_spare_finolex_cable50` | `Finolex Copper Welding Cable` | `FNL-CBL-50SQ10` | `Finolex` | `50 sq.mm HOFR (10m Roll)` | `Rolls` | `0` | `5` |

#### Category 6: `Gas Regulators & Torches` (`cat_gas_torches`)
| `product_id` | `name` | `sku` | `brand` | `size_spec` | `unit` | `stock_quantity` | `min_stock_alert` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `prod_gas_messer_oxy_reg` | `Messer Double-Stage Oxygen Regulator` | `MSR-REG-O2DS` | `Messer` | `Brass Forged Dual Gauge` | `Pieces` | `0` | `5` |
| `prod_gas_esab_argon_flow` | `ESAB Argon/CO2 Flowmeter` | `ESB-FLW-ARCO2` | `ESAB` | `0-25 LPM MIG/TIG Tube` | `Pieces` | `0` | `4` |
| `prod_gas_nm250_torch` | `NM-250 Gas Cutting Torch Set` | `WLD-TCH-NM250` | `Victor/WeldCraft` | `Heavy Brass Cutter + 3 Nozzles` | `Sets` | `0` | `4` |
