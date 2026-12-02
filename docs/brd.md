# Business Requirements Document (BRD) — WeldStock Inventory

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-BRD-001` |
| **Project Name** | **WeldStock Inventory** (Welding Electrode & Accessories Inventory Management Mobile App) |
| **Version** | `1.0.0` |
| **Status** | Approved for Implementation |
| **Author** | `weldstock-ba` (Business Analyst) |
| **Approver** | `weldstock-pm` (Project Manager) |
| **Timezone Standard** | `Asia/Kolkata` (IST, UTC+05:30) |

---

## 1. Executive Summary & Business Context

Welding consumables distributors, industrial fabrication workshops, and hardware stockists manage high-velocity, multi-specification inventory across welding electrodes (e.g., *Mangalam 6013*, *ESAB Ferrospeed Plus*, *Ador Supercito 7018*), MIG/TIG filler wires, welding cables, safety gear, and cutting/grinding abrasives.

Current manual registers and spreadsheet-based stock tracking suffer from three critical operational failures:
1. **Unrecorded Stock Movements**: Counter sales and inward supplier deliveries occur without standardized **Bill Number** and **Challan Number** linkage, causing reconciliation disputes and audit blind spots.
2. **Negative / Phantom Stock Errors**: Multiple warehouse operators simultaneously issuing stock can oversell available electrode boxes or mix inward receipts with outward dispatches in a single batch entry.
3. **Slow Shop-Floor Lookup**: Storekeepers on the warehouse floor cannot browse categories visually on mobile devices, search by electrode grade/size, or upload real product photos to verify packaging at a glance.

**WeldStock Inventory** solves these problems with a fast, consumer-grade (**BigBasket / Swiggy Instamart-inspired**) native Android mobile application backed by a containerized Java 21 Spring Boot REST middleware on Render and an ACID-compliant Neon Serverless PostgreSQL ledger.

---

## 2. Business Objectives & Success Metrics (KPIs)

| Objective ID | Business Objective | Measurable Success Criterion (KPI) |
| :--- | :--- | :--- |
| **BO-01** | Eliminate untracked inward/outward stock adjustments | **100%** of inventory mutations captured with `Bill Number`, `Challan Number`, actor username, timestamp, and `stock_before` / `stock_after` snapshot. |
| **BO-02** | Prevent accidental negative inventory & mixed-direction batch errors | **0** negative-stock records and **0** mixed Add/Sell transactions; strict server-side HTTP `409 Conflict` enforcement on oversell attempts. |
| **BO-03** | Accelerate shop-floor product lookup and catalog onboarding | Category-first grid loads in `< 1.5s` (warm API); new product creation (with inline category & optional photo) completed in `< 30s`. |
| **BO-04** | Deliver zero-cost scalable cloud deployment for pilot & testing | All 3 cloud tiers + APK download portal operate entirely on **Free Tiers** (Render Docker, Neon PostgreSQL, Firebase Hosting Spark). |

---

## 3. Target User Personas

### Persona 1: Warehouse Operator / Storekeeper (`OPERATOR`)
- **Profile**: Works on the godown/shop floor receiving distributor shipments and issuing welding electrode boxes/packets to fabrication crews or walk-in buyers.
- **Pain Points**: Needs large tap targets, instant category tiles (BigBasket/Instamart feel), ability to add a new electrode grade (e.g., *Mangalam 6013 3.15mm*) directly from the phone with a photo, and quick `+`/`-` or exact bulk quantity entry (e.g., 50 boxes).
- **Primary Workflows**: Login, Browse Categories, Add Product (+ optional photo), Add to Inventory (`+`), Sell/Dispatch (`-`), enter Bill & Challan Numbers, view recent transactions.

### Persona 2: Counter Sales Executive (`OPERATOR`)
- **Profile**: Prepares dispatch carts for customers at the billing counter, verifying live remaining stock before committing a sale.
- **Pain Points**: Cannot afford to promise 30 boxes of *Mangalam 6013* if only 18 remain in stock; needs immediate stock validation and clean invoice/challan tagging.
- **Primary Workflows**: Category Search, `- Remove / Sell from Inventory`, Single-Mode Cart review, Bill/Challan documentation, HTTP 409 conflict resolution if stock changed concurrently.

### Persona 3: Inventory Supervisor / Business Owner (`ADMIN`)
- **Profile**: Oversees multi-operator stock integrity, audits Bills/Challans against physical counts, and tests/onboards staff via the APK distribution portal.
- **Pain Points**: Needs an immutable, searchable transaction & audit log showing exactly *who* added or sold *which* product, *when*, and against *what* Bill & Challan reference.
- **Primary Workflows**: Full operational workflows plus Audit/Transaction Ledger review and operator account verification.

---

## 4. Scope Boundaries

### 4.1 In Scope (MVP Release `v1.0.0`)
- Stateless JWT username/password login, self-service operator registration, and pre-seeded test operator/admin accounts (`WL-01`).
- Category-first mobile home screen immediately post-login with search bar and prominent `+ Add New Product` CTA (`WL-02`).
- New product creation with existing category selection or inline new category creation, optional Brand/Size/SKU/Unit/Opening Stock/Low-Stock Threshold, and optional gallery JPEG-compressed image upload (`WL-03`).
- Product cards displaying live stock and dual `+ Add to Inventory` / `- Remove / Sell from Inventory` actions with quick stepper and custom quantity input (`WL-04`).
- Strict Single-Mode Cart Invariant (all `+` ADD or all `-` SELL, never mixed) with cross-mode switch confirmation and cart-level mode toggle (`WL-05`).
- Dedicated Checkout inputs for **Bill Number**, **Challan Number**, and **Optional Comment** prior to final submission (`WL-06`).
- ACID `@Transactional` pessimistic row-locked stock updates in Neon PostgreSQL, stock validation (`409 Conflict` on insufficient stock), immutable `inventory_transactions`, `inventory_transaction_items`, and `audit_logs` (`WL-07`).
- 3-Tier Free Cloud stack + Firebase Hosting APK Download Portal (`WL-08`).

### 4.2 Out of Scope (Post-MVP Roadmap)
- GST tax invoice PDF generation, customer GSTIN ledgers, and accounting ERP export (Tally/Zoho Books).
- Multi-warehouse / multi-branch stock transfers.
- Barcode/QR hardware scanner integration and offline-first conflict-resolution sync queues.
- Automated purchase order email notifications to distributors.

---

## 5. Mandatory Business Rules (`WL-01` .. `WL-08`)

| Rule ID | Rule Name | Formal Business Rule Definition | Rationale & Compliance Impact |
| :--- | :--- | :--- | :--- |
| **WL-01** | **Authentication & JWT Session** | All inventory, catalog, image, and ledger operations MUST require a valid stateless Bearer JWT issued upon successful Username & Password login (`POST /api/v1/auth/login`) or account registration (`POST /api/v1/auth/register`). Passwords MUST be BCrypt-hashed. Seeded test operator accounts MUST exist in the database for immediate QA verification. | Ensures accountability for every stock mutation and isolates public endpoints strictly to `/health`, `/auth/login`, and `/auth/register`. |
| **WL-02** | **Category-First Landing** | Immediately after successful login, the mobile client MUST land on a **Category-First Home Screen** displaying product categories as BigBasket/Instamart-style visual tiles/grid, accompanied by a unified search bar and a prominent **`+ Add New Product`** CTA. | Matches operator mental model (browse by product family: Electrodes, MIG Wires, Cables, PPE) and minimizes taps to reach any SKU. |
| **WL-03** | **Add New Product & Optional Image** | Users MUST be able to add a new product by selecting an existing Category or entering a new Category inline, specifying a mandatory Product Name (e.g., *Mangalam 6013* under *Welding Electrodes*), optional Brand/Size/SKU/Unit/Opening Stock, and an optional Product Image picked from the device gallery, JPEG-compressed client-side, and uploaded to the Java backend (persisted in PostgreSQL `BYTEA`). | Enables real-time catalog growth on the warehouse floor while preventing ephemeral container disk loss on Render Free Tier. |
| **WL-04** | **Product Selection & Dual Actions** | Within any category or search result, selecting a product MUST expose both **`+ Add to Inventory`** (`+`) and **`- Remove / Sell from Inventory`** (`-`) actions, supported by a quick `- 1 +` stepper and custom numeric quantity entry for bulk stock counts. | Eliminates ambiguity between inward purchase receipts and outward customer dispatches on the same screen. |
| **WL-05** | **Single-Mode Cart Invariant** | The active Cart MUST strictly contain **EITHER** all `(+)` `ADD` items **OR** all `(-)` `SELL` items — **NEVER mixed**. Attempting to add an item with the opposite action MUST trigger an explicit confirmation prompt to clear and switch cart mode (or cancel to keep current cart). The Cart screen MUST also present a cart-level **`Add to Inventory (+)`** vs **`Sell / Check Out (-)`** selector applying uniformly to all cart items. The REST payload enforces a single top-level `actionType`. | Prevents catastrophic accounting errors where incoming stock and outgoing sales share one Bill/Challan transaction. |
| **WL-06** | **Checkout Documentation Before Finish** | Before the final **Submit / Finish** action can execute, the Cart Checkout UI MUST present dedicated inputs for **Bill Number** (mandatory), **Challan Number** (mandatory), and an **Optional Comment** box. The backend MUST validate non-blank `billNumber` and `challanNumber` and persist them in dedicated searchable columns. | Guarantees every stock movement ties back to physical supplier invoices or dispatch challans for GST/audit reconciliation. |
| **WL-07** | **ACID Stock Update & Validation** | Submitting the Cart MUST invoke an atomic `@Transactional` operation in Spring Boot backed by pessimistic row locks (`SELECT ... FOR UPDATE`) in Neon PostgreSQL. For `ADD`, stock increases by `qty`. For `SELL`, the backend MUST verify `current_stock >= qty` for every line item; if any line fails, the entire transaction rolls back with zero partial updates and returns **HTTP `409 Conflict`**. Every successful commit persists `inventory_transactions`, `inventory_transaction_items` (`stock_before`, `stock_after`), and `audit_logs`. | Eliminates race-condition overselling under concurrent users and provides a tamper-evident stock ledger. |
| **WL-08** | **3-Tier Free Cloud Architecture** | Tier 1 (Native Kotlin + Jetpack Compose Android App) communicates strictly via HTTPS JSON + JWT with Tier 2 (Render Free Tier Docker Java 21 LTS + Spring Boot 3.2.3), which connects via TLS/SSL HikariCP JDBC (`sslmode=require`) to Tier 3 (Neon Serverless PostgreSQL). Testing builds are distributed via a Firebase Hosting Spark Free Tier APK Download Portal. | Zero infrastructure licensing cost while preserving enterprise 3-tier security isolation (mobile client never accesses DB directly). |

---

## 6. Risk Register & Mitigations

| Risk ID | Risk Description | Likelihood | Impact | Mitigation Strategy |
| :--- | :--- | :--- | :--- | :--- |
| **BR-01** | Render Free Tier cold start (30–50s spin-up after 15m idle) delays first login | High | Medium | Android client pre-warms `GET /api/v1/health` on launch, uses generous HTTP connect/read timeouts (60s), and displays an informative *"Connecting to cloud server..."* state. |
| **BR-02** | Render container restarts wipe local filesystem uploaded product images | High | High | Persist uploaded JPEG images in Neon PostgreSQL `product_images` (`BYTEA`) table rather than local container disk (`WL-03`, `WL-08`). |
| **BR-03** | Concurrent counter operators sell the last boxes of *Mangalam 6013* simultaneously | Medium | High | Deterministic ascending `product_id` ordering + `PESSIMISTIC_WRITE` (`FOR UPDATE`) lock inside `@Transactional` returns clean HTTP `409 Conflict` to the second caller (`WL-07`). |
| **BR-04** | Mobile device uploads huge 10 MB camera photos exhausting free DB/bandwidth | Medium | Medium | Client-side JPEG compression (`<= 1024px`, 78% quality, target `< 500 KB`) + server Spring Multipart limit (`2 MB` max) (`WL-03`). |
| **BR-05** | Operator accidentally mixes `+` and `-` items in one checkout | High | High | Structural single-mode Cart state machine in Android + single `actionType` REST contract + DB `CHECK` constraint (`WL-05`). |
