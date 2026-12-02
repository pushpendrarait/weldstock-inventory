-- =============================================================================
-- WeldStock Inventory — Relational Database Schema (Neon Serverless PostgreSQL & H2)
-- Compatibility: PostgreSQL 15/16 (Neon) & H2 (MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE)
-- Conventions:
--   - All timestamps stored as BIGINT in UTC epoch milliseconds
--   - All product image binaries stored as BYTEA (no PostgreSQL OID/@Lob)
--   - All structured audit metadata serialized as JSON in TEXT columns
--   - 100% Idempotent DDL (CREATE TABLE IF NOT EXISTS / CREATE INDEX IF NOT EXISTS)
--   - Initial categories, products & BCrypt users are seeded idempotently by Java DataSeeder
-- =============================================================================

-- 1. weld_users (Inventory Operators & Administrators)
CREATE TABLE IF NOT EXISTS weld_users (
    uid VARCHAR(255) PRIMARY KEY,
    username VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    business_name VARCHAR(255),
    role VARCHAR(64) NOT NULL DEFAULT 'ROLE_OPERATOR',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT uq_weld_users_username UNIQUE (username)
);

CREATE INDEX IF NOT EXISTS idx_weld_users_role ON weld_users (role);
CREATE INDEX IF NOT EXISTS idx_weld_users_is_active ON weld_users (is_active);

-- 2. weld_categories (BigBasket/Instamart-style Category Rail)
CREATE TABLE IF NOT EXISTS weld_categories (
    category_id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    icon_key VARCHAR(64),
    accent_color_hex VARCHAR(16),
    display_order INTEGER NOT NULL DEFAULT 0,
    created_by VARCHAR(255),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT uq_weld_categories_name UNIQUE (name)
);

CREATE INDEX IF NOT EXISTS idx_weld_categories_display_order ON weld_categories (display_order);

-- 3. weld_products (Welding Electrodes, Filler Wires, Wheels, Safety & Spares)
CREATE TABLE IF NOT EXISTS weld_products (
    product_id VARCHAR(255) PRIMARY KEY,
    category_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    sku VARCHAR(255),
    brand VARCHAR(255),
    size_spec VARCHAR(255),
    unit VARCHAR(64) NOT NULL DEFAULT 'Boxes',
    stock_quantity INTEGER NOT NULL DEFAULT 0,
    min_stock_alert INTEGER NOT NULL DEFAULT 10,
    has_image BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(255),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_weld_products_category FOREIGN KEY (category_id)
        REFERENCES weld_categories (category_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_weld_products_stock_nonneg CHECK (stock_quantity >= 0),
    CONSTRAINT chk_weld_products_min_alert_nonneg CHECK (min_stock_alert >= 0)
);

CREATE INDEX IF NOT EXISTS idx_weld_products_category_id ON weld_products (category_id);
CREATE INDEX IF NOT EXISTS idx_weld_products_name ON weld_products (name);
CREATE INDEX IF NOT EXISTS idx_weld_products_sku ON weld_products (sku);
CREATE INDEX IF NOT EXISTS idx_weld_products_active_cat ON weld_products (is_active, category_id);

-- 4. weld_product_images (Optional Uploaded Product Photos Stored as BYTEA)
CREATE TABLE IF NOT EXISTS weld_product_images (
    product_id VARCHAR(255) PRIMARY KEY,
    content_type VARCHAR(64) NOT NULL DEFAULT 'image/jpeg',
    image_data BYTEA NOT NULL,
    size_bytes INTEGER NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_weld_product_images_product FOREIGN KEY (product_id)
        REFERENCES weld_products (product_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT chk_weld_product_images_size_nonneg CHECK (size_bytes >= 0)
);

-- 5. weld_inventory_transactions (ACID Single-Mode + ADD / - SELL Checkout Header)
CREATE TABLE IF NOT EXISTS weld_inventory_transactions (
    txn_id VARCHAR(255) PRIMARY KEY,
    txn_type VARCHAR(16) NOT NULL,
    bill_number VARCHAR(128) NOT NULL,
    challan_number VARCHAR(128) NOT NULL,
    comment_text TEXT,
    total_items INTEGER NOT NULL,
    total_units INTEGER NOT NULL,
    created_by_uid VARCHAR(255) NOT NULL,
    created_by_username VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    CONSTRAINT chk_weld_txns_total_items_pos CHECK (total_items > 0),
    CONSTRAINT chk_weld_txns_total_units_pos CHECK (total_units > 0)
);

CREATE INDEX IF NOT EXISTS idx_weld_txns_created_at ON weld_inventory_transactions (created_at);
CREATE INDEX IF NOT EXISTS idx_weld_txns_txn_type ON weld_inventory_transactions (txn_type);
CREATE INDEX IF NOT EXISTS idx_weld_txns_bill_number ON weld_inventory_transactions (bill_number);
CREATE INDEX IF NOT EXISTS idx_weld_txns_challan_number ON weld_inventory_transactions (challan_number);
CREATE INDEX IF NOT EXISTS idx_weld_txns_created_by_uid ON weld_inventory_transactions (created_by_uid);
CREATE INDEX IF NOT EXISTS idx_weld_txns_type_created_at ON weld_inventory_transactions (txn_type, created_at);

-- 6. weld_inventory_transaction_items (Immutable Line-Item Stock Ledger)
CREATE TABLE IF NOT EXISTS weld_inventory_transaction_items (
    item_id VARCHAR(255) PRIMARY KEY,
    txn_id VARCHAR(255) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    category_name VARCHAR(255),
    unit VARCHAR(64),
    quantity INTEGER NOT NULL,
    stock_before INTEGER NOT NULL,
    stock_after INTEGER NOT NULL,
    created_at BIGINT NOT NULL,
    CONSTRAINT fk_weld_txn_items_txn FOREIGN KEY (txn_id)
        REFERENCES weld_inventory_transactions (txn_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_weld_txn_items_product FOREIGN KEY (product_id)
        REFERENCES weld_products (product_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_weld_txn_items_qty_pos CHECK (quantity > 0),
    CONSTRAINT chk_weld_txn_items_stock_before_nonneg CHECK (stock_before >= 0),
    CONSTRAINT chk_weld_txn_items_stock_after_nonneg CHECK (stock_after >= 0)
);

CREATE INDEX IF NOT EXISTS idx_weld_txn_items_txn_id ON weld_inventory_transaction_items (txn_id);
CREATE INDEX IF NOT EXISTS idx_weld_txn_items_product_id ON weld_inventory_transaction_items (product_id);
CREATE INDEX IF NOT EXISTS idx_weld_txn_items_created_at ON weld_inventory_transaction_items (created_at);

-- 7. weld_audit_logs (Append-Only Security & Inventory State Audit Trail)
CREATE TABLE IF NOT EXISTS weld_audit_logs (
    log_id VARCHAR(255) PRIMARY KEY,
    action VARCHAR(64) NOT NULL,
    actor_uid VARCHAR(255),
    actor_username VARCHAR(255),
    entity_type VARCHAR(64),
    entity_id VARCHAR(255),
    details_json TEXT,
    created_at BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_weld_audit_logs_action ON weld_audit_logs (action);
CREATE INDEX IF NOT EXISTS idx_weld_audit_logs_actor_uid ON weld_audit_logs (actor_uid);
CREATE INDEX IF NOT EXISTS idx_weld_audit_logs_entity ON weld_audit_logs (entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_weld_audit_logs_created_at ON weld_audit_logs (created_at);

-- 8. weld_depots (Multi-Depot / Warehouse Locations)
CREATE TABLE IF NOT EXISTS weld_depots (
    depot_id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    code VARCHAR(64),
    location VARCHAR(255),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INTEGER NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(255),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT uq_weld_depots_name UNIQUE (name)
);

CREATE INDEX IF NOT EXISTS idx_weld_depots_display_order ON weld_depots (display_order);

-- 9. weld_depot_inventory (Per-Depot Independent Product Stock Levels)
CREATE TABLE IF NOT EXISTS weld_depot_inventory (
    inventory_id VARCHAR(255) PRIMARY KEY,
    depot_id VARCHAR(255) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    stock_quantity INTEGER NOT NULL DEFAULT 0,
    min_stock_alert INTEGER NOT NULL DEFAULT 10,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_weld_depot_inv_depot FOREIGN KEY (depot_id)
        REFERENCES weld_depots (depot_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_weld_depot_inv_product FOREIGN KEY (product_id)
        REFERENCES weld_products (product_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT uq_weld_depot_product UNIQUE (depot_id, product_id),
    CONSTRAINT chk_weld_depot_inv_stock_nonneg CHECK (stock_quantity >= 0),
    CONSTRAINT chk_weld_depot_inv_min_alert_nonneg CHECK (min_stock_alert >= 0)
);

CREATE INDEX IF NOT EXISTS idx_weld_depot_inv_depot_id ON weld_depot_inventory (depot_id);
CREATE INDEX IF NOT EXISTS idx_weld_depot_inv_product_id ON weld_depot_inventory (product_id);

-- 10. Idempotent depot tracking columns on weld_inventory_transactions
ALTER TABLE weld_inventory_transactions ADD COLUMN IF NOT EXISTS depot_id VARCHAR(255);
ALTER TABLE weld_inventory_transactions ADD COLUMN IF NOT EXISTS depot_name VARCHAR(255);
CREATE INDEX IF NOT EXISTS idx_weld_txns_depot_id ON weld_inventory_transactions (depot_id);
