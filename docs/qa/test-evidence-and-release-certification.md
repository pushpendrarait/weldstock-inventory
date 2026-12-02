# WeldStock Inventory — Test Evidence & Release Certification

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-QA-CERT-001` |
| **Release Version** | `1.0.0-qa` |
| **Certified By** | `weldstock-deploy-qa` (Cloud Release & QA Lead) |
| **Reporting To** | `weldstock-pm` (Project Manager) |
| **Certification Date** | 2026-12-02 |
| **Release Verdict** | **APPROVED — READY FOR QA & PILOT TESTING** |

---

## 1. Executive Release Summary

All components of **WeldStock Inventory** have been provisioned, deployed to live cloud infrastructure, compiled, end-to-end verified against live Render + Neon PostgreSQL, visually tested on the Android `medium_phone` emulator (API 36), and published via Firebase Hosting + GitHub Releases:

- **Live Cloud Backend**: `https://weldstock-backend.onrender.com` (Render Service `srv-dc7rc5m7bikc73epgv4g`, Deploy `dep-dc7rc667bikc73eph040`, Java 21 LTS + Spring Boot 3.2.3, Singapore Free Tier Docker)
- **Neon Serverless PostgreSQL**: Project `weldstock-db` (`icy-hill-15675118`, `aws-ap-southeast-1`, PostgreSQL 18, `sslmode=require`)
- **Firebase APK Download & Status Portal**: `https://weldstock-pushp.web.app`
- **Direct Testing APK Download URL**: `https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk` (HTTP 302 &rarr; `https://github.com/pushpendrarait/weldstock-inventory/releases/download/v1.0.0-qa/weldstock-inventory-testing.apk`)
- **GitHub Repository**: `https://github.com/pushpendrarait/weldstock-inventory` (`main` branch)
- **Local Built APK**: `android/app/build/outputs/apk/debug/app-debug.apk` & `hosting/downloads/weldstock-inventory-testing.apk` (`12,637,720` bytes / `12.05 MB`, SHA-256 `aaaece95a3c9dd69b53cca0267c9aad8f2219ee433c9a28460b49c78ba850f60`)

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
| `com.weldstock.WeldStockIntegrationTest` | 7 | 0 | 0 | 0 | **PASS** |
| **Total Backend** | **9** | **0** | **0** | **0** | **PASS (9/9)** |

### 3.2 Android Unit Test Suite (`.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`)
Executed after final UI and coroutine fixes (`WeldApiClient.kt` `READ_TIMEOUT_MS = 60_000`, `InventoryRepository.kt`, `MainAppContainer.kt`, `LedgerScreen.kt`):

| Test Suite | Passed | Failed | Errors | Skipped | Status |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.weldstock.inventory.network.WeldJsonAndClientTest` | 5 | 0 | 0 | 0 | **PASS** |
| `com.weldstock.inventory.state.CartStateManagerTest` | 5 | 0 | 0 | 0 | **PASS** |
| **Total Android Unit** | **10** | **0** | **0** | **0** | **PASS (10/10)** |

### 3.3 Live Cloud API E2E Verification (`node tests/live-e2e-verify.mjs https://weldstock-backend.onrender.com`)
Executed directly against live Render (`weldstock-backend.onrender.com`) + Neon (`icy-hill-15675118`):

| Check ID | Endpoint / Scenario | Observed Result |
| :--- | :--- | :--- |
| `TC-API-01` | `GET /api/v1/health` | **PASS** — HTTP 200, `database="Neon PostgreSQL"`, `dbConnected=true`, initial `categoriesCount=6`, `productsCount=19` |
| `TC-API-02` | `POST /api/v1/auth/login` (`operator1`) & `/auth/me` | **PASS** — HTTP 200 + Bearer JWT verified (`ROLE_OPERATOR`) |
| `TC-API-03` | `POST /api/v1/auth/register` (`qa_op_1796191984004`) | **PASS** — HTTP 201 + JWT |
| `TC-API-04` | `GET /api/v1/categories` | **PASS** — Found `Welding Electrodes` |
| `TC-API-05` | `GET /api/v1/products` | **PASS** — `Mangalam 6013` (`prod_elec_mangalam_6013`) initial stock = `120 Boxes` |
| `TC-API-06` | `POST /api/v1/products` (inline category + PNG) & `GET /image` | **PASS** — Created `QA Silver Brazing Rod 1796191984004` in `QA Brazing Rods 1796191984004`; `GET /image` returned HTTP 200 (`image/png`, `70` bytes, PNG magic verified) |
| `TC-API-07` | `POST /api/v1/transactions` `+ ADD` (`+10` on Mangalam 6013) | **PASS** — HTTP 201, `120 -> 130` persisted in Neon (`BILL-QA-ADD-1796191984004`) |
| `TC-API-08` | `POST /api/v1/transactions` `- SELL` (blank & explicit comment) | **PASS** — `130 -> 125` (blank comment) and `125 -> 120` (explicit comment), restoring `Mangalam 6013` cleanly to `120 Boxes` |
| `TC-API-09` | `POST /api/v1/transactions` oversized `- SELL` (`620` vs `120`) | **PASS** — HTTP `409 Conflict`, `code="INSUFFICIENT_STOCK"`, stock remained `120` |
| `TC-API-10` | `GET /api/v1/transactions` | **PASS** — Confirmed Bill Nos, Challan Nos, Comments (present & `null`), `stockBefore`, and `stockAfter` persisted |

Post-E2E live `/api/v1/health` snapshot:
```json
{
  "status": "UP",
  "service": "weldstock-backend",
  "hosting": "Render",
  "runtime": "Java 21 LTS + Spring Boot 3.2.3",
  "database": "Neon PostgreSQL",
  "dbConnected": true,
  "categoriesCount": 7,
  "productsCount": 20,
  "transactionsCount": 4
}
```
*(Counts reflect the 6 seeded categories + 1 QA inline category, 19 seeded products + 1 QA product with PNG image, and 4 QA transactions leaving `Mangalam 6013` cleanly at `120 Boxes`.)*

---

## 4. Android Emulator Visual Evidence (`medium_phone`, API 36)

All emulator screens were tested live against `https://weldstock-backend.onrender.com` and visually inspected. Zero crashes occurred in `com.weldstock.inventory` (`AndroidRuntime:E` verified clean on active app PIDs `9435` and `13672`):

| Screenshot | Screen & Verification |
| :--- | :--- |
| [01-login-screen.png](screenshots/01-login-screen.png) | Login screen showing green `Cloud API Online` indicator, demo credential chips, and `API Endpoint: https://weldstock-backend.onrender.com` |
| [01b-backend-settings.png](screenshots/01b-backend-settings.png) | Backend Server Settings dialog verifying `API Online • 10349ms` and `Service: weldstock-backend \| DB: Neon PostgreSQL` |
| [02-home-categories.png](screenshots/02-home-categories.png) | Category-First Home screen showing `7` Categories, `20` Total SKUs, `1018` Stock Units, and BigBasket/Instamart category tiles (`Welding Electrodes`, `MIG & TIG Filler Wires`, `Cutting & Grinding Wheels`, `Welding Safety Gear`) |
| [03-welding-electrodes-products.png](screenshots/03-welding-electrodes-products.png) | `Welding Electrodes` product cards (`Ador Kingbond`, `ESAB Ferrods E6013`, `Mangalam 6013`) with live stock counts and dual `+ ADD` / `- SELL` controls |
| [04-product-cart-bar.png](screenshots/04-product-cart-bar.png) | Inline stepper (`- +1 Boxes +`), green Sticky Cart Bar (`+ ADD TO INVENTORY`, `2 items • 2 units`), and bottom Cart badge (`+2`) |
| [05-cart-checkout.png](screenshots/05-cart-checkout.png) | Single-Mode Cart Checkout (`Add to Inventory (+)` mode, projected stock deltas, Bill Number, Challan Number, Optional Comment) |
| [05b-cart-sell-and-submit.png](screenshots/05b-cart-sell-and-submit.png) | Uniform cart mode switch to `Sell / Check Out (-)` showing projected deductions (`120 -> 119`, `95 -> 94`), `-2` red badge, Bill No `INV-2026-088`, and `Finish & Sell / Check Out (-)` CTA |
| [06-ledger-history.png](screenshots/06-ledger-history.png) | Inventory Ledger displaying persisted Neon transactions after `LedgerScreen.kt` column fix (clean `Bill:` / `Challan:` columns, `Note:`, `125 -> 120` & `130 -> 125` deltas) |
| [07-add-product-sheet.png](screenshots/07-add-product-sheet.png) | Add New Product modal (`Existing Category` / `+ New Category`, unit chips, opening stock, low stock alert, optional photo picker) |

---

## 5. Firebase Hosting Portal & APK Distribution Evidence

- **Firebase Hosting Portal (`https://weldstock-pushp.web.app/`)**: Verified `HTTP 200`, `16,021` bytes HTML.
- **APK Download Endpoint (`https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk`)**:
  - Redirects via HTTP `302` (configured in `firebase.json` due to Firebase Spark billing plan disallowing direct `.apk` static uploads) to GitHub Release asset `https://github.com/pushpendrarait/weldstock-inventory/releases/download/v1.0.0-qa/weldstock-inventory-testing.apk`.
  - Final HTTPS GET verified: **HTTP 200**, exact file size **`12,637,720` bytes** (`12.05 MB`), SHA-256 **`aaaece95a3c9dd69b53cca0267c9aad8f2219ee433c9a28460b49c78ba850f60`**.

---

## 6. Release Sign-Off

Based on 9/9 passing backend tests, 10/10 passing Android unit tests, 10/10 passing live Render+Neon API E2E checks, clean visual & logcat verification on Android emulator `medium_phone`, and verified HTTPS delivery of the testing portal and APK checksum, **WeldStock Inventory v1.0.0-qa is certified ready for release.**
