# Feature Specification: 001-weldstock-inventory-mvp

| Metadata | Value |
| :--- | :--- |
| **Mission / Feature ID** | `001-weldstock-inventory-mvp` |
| **Product** | WeldStock Inventory — Welding Electrode & Accessories Inventory Management Mobile App |
| **Author** | `weldstock-ba` (Business Analyst) |
| **Governance** | `weldstock-pm` (Project Manager) & `weldstock-tech-lead` |
| **Architecture** | Tier 1 Android Compose <-> Tier 2 Render Java 21 Spring Boot <-> Tier 3 Neon PostgreSQL (+ Firebase APK Portal) |

---

## 1. Requirement & Traceability Matrix (`WL-01` .. `WL-08`)

| Business Rule | Functional Req IDs | User Stories | Canonical API Endpoints | Persistence Entities |
| :--- | :--- | :--- | :--- | :--- |
| **WL-01 Authentication** | `FR-01`, `FR-02`, `FR-03` | `US-01`, `US-02` | `POST /api/v1/auth/login`<br/>`POST /api/v1/auth/register`<br/>`GET /api/v1/auth/me` | `users`, `audit_logs` |
| **WL-02 Category-First Landing** | `FR-04`, `FR-05` | `US-03` | `GET /api/v1/categories`<br/>`GET /api/v1/products?q=` | `categories`, `products` |
| **WL-03 Add New Product & Optional Image** | `FR-06`, `FR-07`, `FR-08` | `US-04`, `US-05` | `POST /api/v1/categories`<br/>`POST /api/v1/products`<br/>`POST /api/v1/products/{id}/image`<br/>`GET /api/v1/products/{id}/image` | `categories`, `products`, `product_images`, `inventory_transactions`, `audit_logs` |
| **WL-04 Dual Inventory Actions** | `FR-09`, `FR-10` | `US-06` | `GET /api/v1/products?categoryId=` | `products` |
| **WL-05 Single-Mode Cart Invariant** | `FR-11`, `FR-12`, `FR-13` | `US-07` | Client `CartStateManager` + `POST /api/v1/transactions` (`actionType`) | `inventory_transactions` (`CHECK (transaction_type IN ('ADD', 'SELL'))`) |
| **WL-06 Checkout Docs Before Finish** | `FR-14`, `FR-15` | `US-08` | `POST /api/v1/transactions` (`billNumber`, `challanNumber`, `comment`) | `inventory_transactions` |
| **WL-07 ACID Stock Update & Ledger** | `FR-16`, `FR-17`, `FR-18` | `US-09` | `POST /api/v1/transactions`<br/>`GET /api/v1/transactions` | `products`, `inventory_transactions`, `inventory_transaction_items`, `audit_logs` |
| **WL-08 3-Tier Free Cloud & Portal** | `FR-19`, `FR-20` | `US-10` | `GET /api/v1/health` | Neon DB `SELECT 1`, Render Docker, Firebase Hosting |

---

## 2. Canonical Functional Requirements (`FR-01` .. `FR-20`)

### Authentication (`WL-01`)
- **FR-01**: System MUST authenticate users via `POST /api/v1/auth/login` accepting `username` and `password`, verifying BCrypt password hashes, and returning a stateless HS256 JWT (`token`, `tokenType: "Bearer"`, `expiresInSeconds`, `user`).
- **FR-02**: System MUST support self-service operator registration via `POST /api/v1/auth/register` (`username`, `password`, `fullName`), assigning `OPERATOR` role, rejecting duplicate case-insensitive usernames with HTTP `409 Conflict`, and issuing a JWT immediately.
- **FR-03**: System MUST expose `GET /api/v1/auth/me` returning the authenticated user's profile and MUST enforce `Authorization: Bearer <jwt>` on all `/api/v1/**` routes except `/api/v1/health`, `/api/v1/auth/login`, and `/api/v1/auth/register`. Pre-seeded testing accounts (`admin`, `operator1`, `storekeeper`) MUST exist upon database initialization.

### Category-First Home & Catalog (`WL-02`, `WL-03`)
- **FR-04**: Immediately after login or valid token verification, the Android app MUST display the **Category-First Home Screen** showing product categories as a 2-column BigBasket/Instamart grid, a search bar, and a prominent `+ Add New Product` button.
- **FR-05**: `GET /api/v1/categories` MUST return all categories sorted by `displayOrder, name` with computed `productCount` and `lowStockCount`. `GET /api/v1/products` MUST support filtering by `categoryId`, `q` (case-insensitive substring across `name`, `brand`, `sizeSpec`, `sku`), and `lowStockOnly`.
- **FR-06**: Users MUST be able to create new products via `POST /api/v1/products` by supplying an existing `categoryId` OR a `newCategoryName` inline (creating the category if absent, or resolving an existing case-insensitive match). Mandatory product attribute is `name` (e.g., `Mangalam 6013`); optional attributes are `brand`, `sizeSpec`, `sku`, `unit` (default `"Box"`), `openingStock` (default `0`), and `lowStockThreshold` (default `10`).
- **FR-07**: When `openingStock > 0` on product creation, the backend MUST set `currentStock = openingStock` AND atomically create an opening `ADD` transaction (`billNumber = "OPENING-STOCK"`, `challanNumber = "INIT"`) in `inventory_transactions` and `audit_logs` so stock equals the ledger sum.
- **FR-08**: Users MAY optionally pick a product image from the Android device gallery; Android MUST compress the image to JPEG (`<= 1024px` max edge, quality `78%`) and upload via `POST /api/v1/products/{id}/image` (`multipart/form-data`, part `file`, max `2 MB`). Backend MUST persist bytes in Neon `product_images` (`BYTEA`) and serve them via `GET /api/v1/products/{id}/image`.

### Product Selection & Single-Mode Cart (`WL-04`, `WL-05`)
- **FR-09**: Inside any category or search list, every product card MUST present **`+ Add to Inventory`** (`ADD`) and **`- Remove / Sell from Inventory`** (`SELL`) actions.
- **FR-10**: Selecting either action MUST allow incremental `- 1 +` stepping as well as custom numeric quantity input (`1..99999`).
- **FR-11**: The Cart state MUST strictly uphold the **Single-Mode Cart Invariant**: all items in the active cart MUST share a single mode (`ADD` or `SELL`), never mixed.
- **FR-12**: Adding an item whose action opposes the active cart's mode MUST block immediate insertion and prompt the user with a confirmation dialog to **Clear Cart & Switch Mode** or **Keep Current Cart**.
- **FR-13**: The Cart screen MUST provide a cart-level **`Add to Inventory (+)`** vs **`Sell / Check Out (-)`** segmented mode selector that switches all cart items uniformly (checking stock bounds when switching to `SELL`).

### Checkout Documentation & ACID Ledger (`WL-06`, `WL-07`)
- **FR-14**: Before the final Submit/Finish button, the Cart Checkout screen MUST display two dedicated text inputs — **Bill Number** (required) and **Challan Number** (required) — plus an **Optional Comment** box.
- **FR-15**: Backend `POST /api/v1/transactions` MUST validate `actionType IN ('ADD', 'SELL')`, non-blank `billNumber` (max 64), non-blank `challanNumber` (max 64), optional `comment` (max 500), non-empty `items[]` with unique `productId` values and `quantity >= 1`. Violations return HTTP `400 Bad Request`.
- **FR-16**: `POST /api/v1/transactions` MUST execute inside `@Transactional` acquiring pessimistic write locks (`SELECT ... FOR UPDATE`) on target `products` rows ordered by `id ASC` to prevent deadlocks.
- **FR-17**: For `ADD`, `currentStock` increases by `quantity`. For `SELL`, if ANY item has `currentStock < quantity`, the entire transaction MUST roll back with zero stock modifications and return HTTP `409 Conflict` (`INSUFFICIENT_STOCK`) with product-level conflict metadata.
- **FR-18**: On commit, backend MUST insert `inventory_transactions`, `inventory_transaction_items` (capturing `stockBefore`, `stockAfter`, and product snapshots), and `audit_logs`, and expose chronological history via `GET /api/v1/transactions` (supporting `?type=`, `?q=` across bill/challan/code).

### 3-Tier Cloud & Distribution (`WL-08`)
- **FR-19**: `GET /api/v1/health` MUST run a lightweight DB liveness query (`SELECT 1`) and return HTTP `200` when both Java middleware and Neon PostgreSQL are healthy (or `503` if DB is unreachable).
- **FR-20**: A Firebase Hosting static portal (`hosting/index.html`) MUST host the signed/debug Android APK download link, test account details, and live health telemetry.

---

## 3. Acceptance Criteria (Given / When / Then)

### AC-01: Username & Password Login + JWT (`WL-01`)
- **AC-01.1 (Valid Login)**:
  - **Given** seeded operator `operator1` exists with BCrypt-hashed password `WeldStock@2026`,
  - **When** the user enters `operator1` and `WeldStock@2026` and taps **Sign In** (`POST /api/v1/auth/login`),
  - **Then** the backend returns HTTP `200` with a valid Bearer JWT and user profile, Android stores the token securely, and navigates immediately to the **Category-First Home Screen**.
- **AC-01.2 (Invalid Password)**:
  - **Given** user `operator1` exists,
  - **When** login is submitted with wrong password `WrongPass`,
  - **Then** the backend returns HTTP `401 Unauthorized` with `code: "INVALID_CREDENTIALS"`, and Android displays `"Invalid username or password"` without navigating.
- **AC-01.3 (Register New Account & Duplicate Guard)**:
  - **Given** username `welder_amit` does not exist,
  - **When** the user submits registration with `username: "welder_amit"`, `password: "Weld@1234"`, `fullName: "Amit Verma"`,
  - **Then** the backend returns HTTP `201 Created` with a JWT and `role: "OPERATOR"`, and a subsequent registration with `"Welder_Amit"` returns HTTP `409 Conflict` (`DUPLICATE_USERNAME`).
- **AC-01.4 (Protected Route Without JWT)**:
  - **Given** an unauthenticated request without `Authorization: Bearer ...` header,
  - **When** `GET /api/v1/categories` or `GET /api/v1/auth/me` is called,
  - **Then** the backend returns HTTP `401 Unauthorized`.

### AC-02: Category-First Home Screen (`WL-02`)
- **AC-02.1 (Immediate Category Grid)**:
  - **Given** an authenticated operator logs in,
  - **When** the Home Screen finishes loading `GET /api/v1/categories`,
  - **Then** the first screen visible displays the 2-column grid of welding product categories (including *Welding Electrodes*), the search bar, and a prominent **`+ Add New Product`** CTA button.
- **AC-02.2 (Instant Product Search)**:
  - **Given** product `Mangalam 6013` exists in *Welding Electrodes*,
  - **When** the operator types `"Mangalam"` into the Home search bar,
  - **Then** matching products appear with their category badge, current stock, and `+ Add` / `- Sell` actions.

### AC-03: Add New Product & Optional Image (`WL-03`)
- **AC-03.1 (Add Product Under Existing Category Without Image)**:
  - **Given** category `Welding Electrodes` (`id=1`) exists,
  - **When** the operator selects `Welding Electrodes`, enters Product Name `"Mangalam 6013 (4.00mm)"`, Brand `"Mangalam"`, Size `"4.00mm x 450mm"`, Unit `"Box"`, Opening Stock `25`, leaves Image empty, and saves,
  - **Then** `POST /api/v1/products` returns HTTP `201 Created` with `currentStock: 25`, `hasImage: false`, an opening-stock ledger record is created, and the product appears inside `Welding Electrodes`.
- **AC-03.2 (Add Product With Inline New Category & Gallery Image)**:
  - **Given** category `"Cutting Torches"` does not yet exist,
  - **When** the operator chooses `+ New Category`, types `"Cutting Torches"`, enters Product Name `"Heavy Duty Gas Cutter"`, picks a gallery photo, and saves,
  - **Then** Android compresses the photo to JPEG (`<= 1024px`), `POST /api/v1/products` creates both the new category and product (`201`), `POST /api/v1/products/{id}/image` returns `200`/`201`, and `GET /api/v1/products/{id}/image` streams the saved JPEG bytes (`hasImage: true`).
- **AC-03.3 (Image Size Limit Enforcement)**:
  - **Given** an authenticated client uploads a file > `2 MB` to `POST /api/v1/products/{id}/image`,
  - **Then** the backend rejects the upload with HTTP `413 Payload Too Large` (`IMAGE_TOO_LARGE`).

### AC-04: Dual Inventory Actions & Custom Quantity (`WL-04`)
- **AC-04.1 (Add vs Sell & Custom Bulk Quantity)**:
  - **Given** the operator opens `Welding Electrodes` and sees `Mangalam 6013` with `currentStock: 40 Box`,
  - **When** the operator taps **`+ Add to Inventory`**, taps the quantity badge, enters `25`, and confirms,
  - **Then** `Mangalam 6013` is staged in Cart with mode `ADD (+)` and `quantity = 25`, and the sticky bottom Cart pill displays `"ADD (+) • 1 Item • 25 Units"`.

### AC-05: Single-Mode Cart Invariant (`WL-05`)
- **AC-05.1 (Cross-Mode Attempt Triggers Confirmation)**:
  - **Given** the Cart currently contains `Mangalam 6013 (Qty: 10)` in `ADD (+)` mode,
  - **When** the operator taps **`- Sell / Remove`** on `ESAB Ferrospeed Plus 6013`,
  - **Then** the app DOES NOT mix the items; instead it shows `"Switch Cart Mode? Clear current ADD (+) cart and switch to SELL (-)?"`.
  - **When** the operator taps **Keep Current Cart**,
  - **Then** the Cart still holds only `Mangalam 6013 (Qty: 10)` in `ADD (+)` mode.
  - **When** the operator repeats and taps **Clear & Switch Mode**,
  - **Then** the previous item is cleared and the Cart now contains only `ESAB Ferrospeed Plus 6013` in `SELL (-)` mode.
- **AC-05.2 (Cart-Level Mode Switch)**:
  - **Given** the Cart screen displays two items in `ADD (+)` mode,
  - **When** the operator taps the Cart-level **`Sell / Check Out (-)`** toggle and confirms,
  - **Then** all items in the Cart switch uniformly to `SELL (-)` mode (and any item exceeding `currentStock` is flagged for adjustment before submit).

### AC-06: Checkout Documentation Before Finish (`WL-06`)
- **AC-06.1 (Missing Bill or Challan Blocked)**:
  - **Given** the Cart has 1 item in `SELL (-)` mode and `Bill Number` or `Challan Number` is blank,
  - **When** the operator taps **Finish & Sell Stock (-)**,
  - **Then** client validation prevents submission and highlights the missing required field(s); if invoked directly against `POST /api/v1/transactions` with blank `billNumber` or `challanNumber`, the backend returns HTTP `400 Bad Request` (`VALIDATION_ERROR`).
- **AC-06.2 (Valid Bill + Challan + Empty Comment Succeeds)**:
  - **Given** the Cart has `Mangalam 6013` (`Qty: 5`, `ADD`), `billNumber: "BILL-8841"`, `challanNumber: "CH-3310"`, and `comment: ""`,
  - **When** the operator taps **Finish & Add Stock (+)**,
  - **Then** `POST /api/v1/transactions` succeeds with HTTP `201 Created`, persisting `billNumber`, `challanNumber`, and `null`/empty `comment`.

### AC-07: ACID Stock Update, Oversell Protection & Concurrency (`WL-07`)
- **AC-07.1 (Multi-Item Atomic Rollback on Insufficient Stock)**:
  - **Given** Product A has `currentStock = 20` and Product B has `currentStock = 3`,
  - **When** `POST /api/v1/transactions` submits `actionType: "SELL"` with `items: [{productId: A, quantity: 5}, {productId: B, quantity: 4}]`,
  - **Then** the backend returns HTTP `409 Conflict` (`INSUFFICIENT_STOCK`) identifying Product B (`requestedQty: 4, availableQty: 3`), AND Product A's `currentStock` remains `20` (no partial deduction), AND no transaction row is committed.
- **AC-07.2 (Concurrent Sell Race Condition)**:
  - **Given** `Mangalam 6013` has `currentStock = 5`,
  - **When** two concurrent `POST /api/v1/transactions` requests each try to `SELL` `quantity = 4`,
  - **Then** pessimistic row locking (`FOR UPDATE`) serializes the locks: exactly ONE request returns HTTP `201 Created` (stock becomes `1`) and the second request returns HTTP `409 Conflict` (`availableQty: 1`), never allowing negative stock.
- **AC-07.3 (Ledger & Audit Trail Integrity)**:
  - **Given** a successful `ADD` or `SELL` transaction commits,
  - **When** `GET /api/v1/transactions?q=BILL-8841` is called,
  - **Then** the transaction appears with exact `billNumber`, `challanNumber`, `comment`, `createdByUsername`, `stockBefore`, and `stockAfter` on every line item, and an `audit_logs` record exists.

### AC-08: 3-Tier Free Cloud & Health Check (`WL-08`)
- **AC-08.1 (Health Endpoint)**:
  - **When** `GET /api/v1/health` is invoked against the Render deployment connected to Neon PostgreSQL,
  - **Then** it returns HTTP `200 OK` with `status: "UP"` and `database: "UP"`.
- **AC-08.2 (Firebase APK Portal)**:
  - **When** a tester opens the Firebase Hosting portal URL,
  - **Then** the page renders the WeldStock download card and clicking **Download Testing APK** serves a valid `.apk` artifact.
