# WeldStock Inventory — QA Test Plan & Test Cases

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-QA-PLAN-001` |
| **Application** | WeldStock Inventory (`com.weldstock.inventory` v1.0.0 + `weldstock-backend` Java 21) |
| **Author** | `weldstock-deploy-qa` |
| **Scope** | Backend Unit/Integration Tests, Live Cloud API E2E Tests, Android Unit Tests, Android Emulator E2E Walkthrough, Portal Distribution |

---

## 1. Test Strategy & Coverage Matrix

| Layer | Suite / Harness | Execution Mode | Target Environment |
| :--- | :--- | :--- | :--- |
| **Backend Unit & Integration** | Maven Surefire (`NeonDataSourceConfigTest`, `WeldStockIntegrationTest`) | Automated JUnit 5 + Spring MockMvc | H2 PostgreSQL Compatibility Mode |
| **Android Unit Tests** | Gradle `testDebugUnitTest` (`WeldJsonAndClientTest`, `CartStateManagerTest`) | Automated JUnit 4 | Local JVM |
| **Live Cloud API E2E** | Node.js `tests/live-e2e-verify.mjs` | Automated HTTPS E2E | Live Render (`weldstock-backend.onrender.com`) + Neon PG 18 |
| **Android UI & Device Walkthrough** | Android Emulator `medium_phone` (API 36) + `android screen`/`adb` | Interactive Visual & Logcat QA | Live Render + Neon PG 18 |
| **Portal & Artifact Delivery** | PowerShell HTTP & SHA-256 Integrity Check | Automated Verification | Live Firebase (`weldstock-pushp.web.app`) + GitHub Releases |

---

## 2. Backend & Android Automated Unit/Integration Test Cases

### 2.1 Backend Tests (`backend/src/test/java/com/weldstock/`)
- **UT-BE-01 (`NeonDataSourceConfigTest.testNeonUrlParsingAndH2Fallback`)**: Validates parsing of `postgresql://`, `postgres://`, `jdbc:postgresql://`, URL-encoded credentials, automatic `sslmode=require` injection, and H2 fallback.
- **UT-BE-02 (`NeonDataSourceConfigTest.testHikariPoolAndSchemaInitializationOnH2Fallback`)**: Verifies HikariCP sizing (`max=5`, `min=1`) and idempotent creation of all 7 tables from `db/schema.sql`.
- **IT-BE-01 (`WeldStockIntegrationTest`)**: Verifies 7 end-to-end Spring Boot MockMvc flows covering `/api/v1/health`, JWT login/registration, category creation, product creation + multipart/JSON BYTEA image upload & retrieval, `+ ADD` / `- SELL` ACID transactions with Bill & Challan tracking, atomic `409 INSUFFICIENT_STOCK` rollback, and audit logs.

### 2.2 Android Unit Tests (`android/app/src/test/kotlin/com/weldstock/inventory/`)
- **UT-AND-01 (`WeldJsonAndClientTest.testNormalizeBaseUrlStripsSlashesAndApiV1`)**: Verifies base URL normalization strips trailing slashes and `/api/v1`.
- **UT-AND-02 (`WeldJsonAndClientTest.testParseHealthWrappedApiResponse`)**: Verifies wrapped `/api/v1/health` JSON parsing (`status`, `database`, `dbConnected`, counts).
- **UT-AND-03 (`WeldJsonAndClientTest.testParseAuthResponseAndClearAuth`)**: Verifies JWT extraction, user profile mapping, and auth state cleanup.
- **UT-AND-04 (`WeldJsonAndClientTest.testParseCategoryAndProductPayloads`)**: Verifies category tile and product SKU DTO parsing.
- **UT-AND-05 (`WeldJsonAndClientTest.testParseTransactionRecordAndInsufficientStockError`)**: Verifies ledger record + line-item parsing and `409 INSUFFICIENT_STOCK` error extraction.
- **UT-AND-06 (`CartStateManagerTest.testAddAndIncrementMaintainsSingleMode`)**: Verifies `+ ADD` cart staging and quantity accumulation.
- **UT-AND-07 (`CartStateManagerTest.testCrossModeAttemptTriggersConflictAndProtectsExistingCart`)**: Verifies cross-mode (`+ ADD` vs `- SELL`) conflict guard prevents mixed carts.
- **UT-AND-08 (`CartStateManagerTest.testUniformCartModeSwitchDetectsStockViolations`)**: Verifies cart-level uniform mode toggle validates available stock on switch to `SELL`.
- **UT-AND-09 (`CartStateManagerTest.testRefreshProductsUpdatesStockSnapshotInCart`)**: Verifies live catalog refreshes update staged product stock snapshots.
- **UT-AND-10 (`CartStateManagerTest.testRemovingAllItemsResetsModeToNull`)**: Verifies clearing all items resets cart mode.

---

## 3. Live Cloud API E2E Test Cases (`tests/live-e2e-verify.mjs`)

| Test ID | Scenario | Expected Result |
| :--- | :--- | :--- |
| **TC-API-01** | `GET /api/v1/health` against live Render URL | HTTP 200, `status="UP"`, `database="Neon PostgreSQL"`, `dbConnected=true`, `categoriesCount >= 6`, `productsCount >= 19` |
| **TC-API-02** | `POST /api/v1/auth/login` (`operator1`) + `GET /api/v1/auth/me` | HTTP 200, valid JWT returned, `/auth/me` resolves `operator1` (`ROLE_OPERATOR`) |
| **TC-API-03** | `POST /api/v1/auth/register` with unique QA username | HTTP 201 Created, JWT issued and persisted in Neon `weld_users` |
| **TC-API-04** | `GET /api/v1/categories` | HTTP 200, includes `Welding Electrodes` |
| **TC-API-05** | `GET /api/v1/products` | HTTP 200, finds `Mangalam 6013` (`prod_elec_mangalam_6013`) with integer initial stock (`120 Boxes`) |
| **TC-API-06** | `POST /api/v1/products` with inline `newCategoryName` + base64 PNG, followed by `GET /api/v1/products/{id}/image` | HTTP 201 on product create (`hasImage=true`), HTTP 200 on image GET with `image/png` content type & valid PNG magic header (`0x89 0x50 0x4E 0x47`) |
| **TC-API-07** | `POST /api/v1/transactions` (`+ ADD` 10 on `Mangalam 6013`, Bill No + Challan No + Comment) | HTTP 201, `stockBefore=120`, `stockAfter=130`, confirmed via `GET /api/v1/products/{id}` |
| **TC-API-08** | `POST /api/v1/transactions` (`- SELL` 5 with blank comment + `- SELL` 5 with explicit comment) | Both HTTP 201, restores `Mangalam 6013` stock cleanly to `120`; blank comment normalizes to `null` |
| **TC-API-09** | `POST /api/v1/transactions` oversized `- SELL` (`available + 500`) | HTTP `409 Conflict` with `code="INSUFFICIENT_STOCK"`; zero partial DB stock mutation (`120` unchanged) |
| **TC-API-10** | `GET /api/v1/transactions?limit=25` | HTTP 200, returns committed ledger records with Bill No, Challan No, Comment (present & null), `stockBefore`, and `stockAfter` |

---

## 4. Android Emulator Interactive Walkthrough Test Cases

| Test ID | Screen / Flow | Acceptance Criteria |
| :--- | :--- | :--- |
| **TC-UI-01** | Auth Screen & Server Settings | Displays `API Endpoint: https://weldstock-backend.onrender.com`; Backend Settings pings `/api/v1/health` and shows `API Online`, `Service: weldstock-backend \| DB: Neon PostgreSQL`. |
| **TC-UI-02** | Demo Operator Login | Tapping `Fill Operator (operator1)` &rarr; `Sign In` authenticates against Render+Neon and loads Home Categories without coroutine cancellation stalls. |
| **TC-UI-03** | Category-First Home | Displays BigBasket/Instamart-style 2-column category tiles (`Welding Electrodes`, `MIG & TIG Filler Wires`, etc.), KPI strip, Search bar, and `+ Add New` banner. |
| **TC-UI-04** | Welding Electrodes Product List | Tapping `Welding Electrodes` shows `Ador Kingbond`, `ESAB Ferrods E6013`, `Mangalam 6013` with live stock counts and dual `+ ADD` / `- SELL` controls. |
| **TC-UI-05** | Cart Staging & Sticky Cart Bar | Tapping `+ ADD` on `Mangalam 6013` and `ESAB Ferrods E6013` updates inline stepper (`- +1 Boxes +`), bottom badge (`+2`), and green Sticky Cart Bar. |
| **TC-UI-06** | Cart Checkout & Uniform Mode Toggle | Cart shows Bill Number *, Challan Number *, Optional Comment, and toggling `Sell / Check Out (-)` uniformly switches all line items (`120 -> 119`, `95 -> 94`), badge (`-2`), and red CTA. |
| **TC-UI-07** | Inventory Ledger | Ledger tab displays persisted Neon transactions with non-overlapping Bill No & Challan No columns, optional Notes, and `stockBefore -> stockAfter` deltas. |
| **TC-UI-08** | Add New Product Sheet | `+ Add Product` opens modal with `Existing Category` / `+ New Category`, unit chips, opening stock, low-stock threshold, and optional photo picker. |
| **TC-UI-09** | Stability / Logcat | Zero uncaught exceptions (`AndroidRuntime:E` / `FATAL EXCEPTION`) in `com.weldstock.inventory` process throughout walkthrough. |

---

## 5. Firebase Hosting Portal & APK Distribution Test Cases

| Test ID | Target | Acceptance Criteria |
| :--- | :--- | :--- |
| **TC-DIST-01** | `https://weldstock-pushp.web.app/` | Returns HTTP 200 with Download APK CTA, SHA-256 checksum, live Render health widget, and demo credentials. |
| **TC-DIST-02** | `https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk` | Follows official redirect to GitHub Release `v1.0.0-qa`, returns final HTTP 200, byte length `12,637,720`, and exact SHA-256 `aaaece95a3c9dd69b53cca0267c9aad8f2219ee433c9a28460b49c78ba850f60`. |
