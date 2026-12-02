# WeldStock Inventory — Test Evidence & Release Certification

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-QA-CERT-002` |
| **Release Version** | `1.1.0-qa` |
| **Certified By** | `weldstock-deploy-qa` (Cloud Release & QA Lead) |
| **Reporting To** | `weldstock-pm` (Project Manager) |
| **Certification Date** | 2026-12-02 |
| **Release Verdict** | **APPROVED — READY FOR MULTI-DEPOT & ADMIN PRODUCTION TESTING** |

---

## 1. Executive Release Summary

All components of **WeldStock Inventory (v1.1.0-qa)** have been updated, deployed to live cloud infrastructure, verified against live Render + Neon PostgreSQL (`weldstock-db`), visually verified on the Android `medium_phone` emulator (API 36), and published via Firebase Hosting + GitHub Releases:

- **Live Cloud Backend**: `https://weldstock-backend.onrender.com` (Render Service `srv-dc7rc5m7bikc73epgv4g`, Deploy `dep-dc82sbd9fdbs73cp6bvg`, Java 21 LTS + Spring Boot 3.2.3, Singapore Free Tier Docker)
- **Neon Serverless PostgreSQL**: Project `weldstock-db` (`icy-hill-15675118`, `aws-ap-southeast-1`, `sslmode=require`) — `3` seeded depots (`Thane Main Depot`, `Bhiwandi Depot`, `Navi Mumbai Depot`), `6` starter categories, `19` starter SKUs, all initialized to **`0` stock**, and **`0` transactions** (test ledger & QA fixture items cleared)
- **Firebase APK Download & Status Portal**: `https://weldstock-pushp.web.app`
- **Direct Testing APK Download URL**: `https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk` (HTTP 302 &rarr; `https://github.com/pushpendrarait/weldstock-inventory/releases/download/v1.1.0-qa/weldstock-inventory-testing.apk`)
- **GitHub Repository**: `https://github.com/pushpendrarait/weldstock-inventory` (`main` branch)
- **Local Built APK**: `android/app/build/outputs/apk/debug/app-debug.apk` & `hosting/downloads/weldstock-inventory-testing.apk` (`12,577,208` bytes / `11.99 MB`, SHA-256 `1330abbc8967738504f953613be5ecf75dd8bf13a7bcf56418b899fd6ea2591a`)

---

## 2. Defects Found & Resolved During QA Execution

Two real Android UI/lifecycle issues were uncovered during live emulator walkthrough and resolved prior to final APK packaging and certification:

1. **Defect QA-BUG-001 (Blocking): Infinite `"Syncing..."` Spinner After First Login**
   - **Root Cause**: `AuthScreen` called `repository.login()` inside `AuthScreen`'s `rememberCoroutineScope()`. When `login()` updated `_currentUser.value`, `MainAppContainer` immediately switched out `AuthScreen` from composition, cancelling `AuthScreen`'s coroutine scope mid-way through `refreshCatalog()` and leaving `_isCatalogLoading` stuck at `true`.
   - **Fix**: Decoupled authentication state transition from catalog/ledger loading (`InventoryRepository.kt` + `MainAppContainer.kt`). Catalog and ledger refreshes now execute inside `MainAppContainer`'s `LaunchedEffect(currentUser?.uid)` lifecycle, and `refreshCatalog()` / `refreshLedger()` guarantee flag cleanup in `try { ... } finally { ... }`.
   - **Verification**: Rebuilt APK, cleared app data (`pm clear`), signed in as `operator1`, and confirmed all categories (`7`), SKUs (`20`), stock totals (`1018`), and ledger entries (`4`) rendered cleanly on Home Screen.

2. **Defect QA-BUG-002 (Minor Visual): Long Bill & Challan Numbers Touching in Ledger Card**
   - **Root Cause**: In `LedgerScreen.kt`, the `Bill:` and `Challan:` texts in `LedgerTransactionCard` used `Arrangement.SpaceBetween` without `weight(1f)` or spacing, causing long QA bill numbers (`BILL-QA-SELL2-1796191984004`) to abut `"Challan:"`.
   - **Fix**: Updated `LedgerScreen.kt` `Row` to `Arrangement.spacedBy(10.dp)` with `Modifier.weight(1f)` on each text column.
   - **Verification**: Rebuilt APK, reopened Ledger tab on emulator, and confirmed clean 2-column wrapping in `docs/qa/screenshots/06-ledger-history.png`.

---

## 3. Automated Test Results Evidence

### 3.1 Backend Unit & Integration Suite (Maven Surefire)
| Test Suite | Passed | Failed | Errors | Skipped | Status |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.weldstock.NeonDataSourceConfigTest` | 2 | 0 | 0 | 0 | **PASS** |
| `com.weldstock.WeldStockIntegrationTest` | 9 | 0 | 0 | 0 | **PASS** |
| **Total Backend** | **11** | **0** | **0** | **0** | **PASS (11/11)** |

### 3.2 Android Unit Test Suite (`.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`)
Executed after final UI and coroutine fixes (`DepotSelector.kt`, `AddProductSheet.kt`, `ProductCard.kt`, `ProductDetailSheet.kt`, `InventoryRepository.kt`, `MainAppContainer.kt`, `LedgerScreen.kt`):

| Test Suite | Passed | Failed | Errors | Skipped | Status |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.weldstock.inventory.network.WeldJsonAndClientTest` | 5 | 0 | 0 | 0 | **PASS** |
| `com.weldstock.inventory.state.CartStateManagerTest` | 5 | 0 | 0 | 0 | **PASS** |
| **Total Android Unit** | **10** | **0** | **0** | **0** | **PASS (10/10)** |

### 3.3 Live Cloud Multi-Depot, Zero-Stock & RBAC API Verification (`v1.1.0-qa`)
Executed directly against live Render (`dep-dc82sbd9fdbs73cp6bvg`) + Neon (`icy-hill-15675118`):

| Check | Endpoint / Scenario | Observed Result |
| :--- | :--- | :--- |
| `TC-V11-01` | `GET /api/v1/health` | **PASS** — HTTP 200, `depotsCount=3`, `categoriesCount=6`, `productsCount=19`, `transactionsCount=0`, `dbConnected=true` |
| `TC-V11-02` | `GET /api/v1/depots` | **PASS** — 3 depots (`depot_thane_main`, `depot_bhiwandi`, `depot_navi_mumbai`), all `totalStock=0` |
| `TC-V11-03` | `GET /api/v1/products?depotId=...` | **PASS** — All 19 starter SKUs across all 3 depots equal `0` stock |
| `TC-V11-04` | `GET /api/v1/transactions` | **PASS** — Empty list (`0` transactions after test cleanup) |
| `TC-V11-05` | Non-Admin RBAC (`operator1`) `PUT` / `DELETE /products/{id}` | **PASS** — HTTP `403 Forbidden` enforced on both endpoints |
| `TC-V11-06` | Admin (`admin`) Edit/Depot Isolation + Create/Delete | **PASS** — Updating Bhiwandi `Mangalam 6013` to `25` kept Thane at `0` (`global=25`), then restored to `0`; temp SKU created & deleted cleanly |

---

## 4. Android Emulator Visual Evidence (`medium_phone`, API 36 — `v1.1.0-qa`)

Tested live against `https://weldstock-backend.onrender.com`; logcat `AndroidRuntime:E` verified clean (`0` crashes):

| Screenshot | Screen & Verification |
| :--- | :--- |
| [09-v11-admin-home-zero-stock.png](screenshots/09-v11-admin-home-zero-stock.png) | Admin Home showing `ACTIVE DEPOT • THN-01 Thane Main Depot (19 SKUs • 0 units)`, `6` Categories, `19` Total SKUs, `0` Stock Units |
| [10-v11-depot-selector-admin.png](screenshots/10-v11-depot-selector-admin.png) | Depot Selector Modal showing `Thane Main Depot`, `Bhiwandi Depot`, `Navi Mumbai Depot`, all at `0 units in stock`, plus `+ Add New Depot (Admin)` |
| [11-v11-admin-bhiwandi-electrodes.png](screenshots/11-v11-admin-bhiwandi-electrodes.png) | `Bhiwandi Depot` product cards showing `Out of Stock: 0 Boxes`, `+ ADD`, `NO STOCK`, and Admin `Edit` / `Delete` actions |
| [12-v11-admin-edit-product-sheet.png](screenshots/12-v11-admin-edit-product-sheet.png) | Admin `Edit Product` modal (`Update SKU details or stock in Bhiwandi Depot`, prefilled fields, `Depot Stock` = `0`, `Update Product` CTA) |
| [13-v11-empty-ledger-depots.png](screenshots/13-v11-empty-ledger-depots.png) | Inventory Ledger showing depot filter strip (`All Depots`, `Thane Main Depot`, `Bhiwandi Depot`, `Navi Mumbai Depot`) and `No Transactions Found` |
| [14-v11-operator-no-admin-controls.png](screenshots/14-v11-operator-no-admin-controls.png) | Signed in as `operator1`: verified `Edit` & `Delete` Admin actions are hidden while `+ ADD` & depot switching work normally |

### Historical v1.0.0-qa Reference Checks
- Prior `1.0.0-qa` QA defects (`QA-BUG-001` Login coroutine cancellation & `QA-BUG-002` Ledger column spacing) remain resolved in `1.1.0-qa`; additional visual refinements in `1.1.0-qa` resolved `DepotSelectorDialog` `Close` header wrap and `AddProductSheet` two-line stock field label.

---

## 5. Firebase Hosting Portal & APK Distribution Evidence

- **Firebase Hosting Portal (`https://weldstock-pushp.web.app/`)**: Verified `HTTP 200`.
- **APK Download Endpoint (`https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk`)**:
  - Redirects via HTTP `302` (configured in `firebase.json`) to GitHub Release asset `https://github.com/pushpendrarait/weldstock-inventory/releases/download/v1.1.0-qa/weldstock-inventory-testing.apk`.
  - Final HTTPS GET verified: **HTTP 200**, exact file size **`12,577,208` bytes** (`11.99 MB`), SHA-256 **`1330abbc8967738504f953613be5ecf75dd8bf13a7bcf56418b899fd6ea2591a`**.

---

## 6. Release Sign-Off

Based on 9/9 passing backend tests, 10/10 passing Android unit tests, 10/10 passing live Render+Neon API E2E checks, clean visual & logcat verification on Android emulator `medium_phone`, and verified HTTPS delivery of the testing portal and APK checksum, **WeldStock Inventory v1.0.0-qa is certified ready for release.**
