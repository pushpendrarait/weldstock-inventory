# Architecture & Delivery Plan — WeldStock Inventory

| Metadata | Value |
| :--- | :--- |
| **Mission** | `001-weldstock-inventory-mvp` |
| **Architecture Style** | 3-Tier Mobile-First Free-Cloud Architecture (+ Firebase APK Distribution Portal) |
| **Governance Model** | Apex-Pattern Hierarchical Multi-Agent Delivery (`weldstock-pm` -> `weldstock-ba`, `weldstock-tech-lead` -> `db`, `java`, `android`, `deploy-qa`) |
| **Author** | `weldstock-ba` (in alignment with `weldstock-tech-lead` & `weldstock-pm`) |

---

## 1. 3-Tier Free Cloud Architecture (`WL-08`)

```mermaid
flowchart LR
    subgraph T1["Tier 1: Mobile Client (Android)"]
        App["Native Android App<br/>Kotlin + Jetpack Compose<br/>(BigBasket / Instamart UI)"]
        CartState["CartStateManager<br/>(Single-Mode + / - Invariant)"]
        ImgComp["JPEG Compressor<br/>(<=1024px, <500KB)"]
        Net["WeldApiClient<br/>(OkHttp + Bearer JWT)"]
    end

    subgraph T2["Tier 2: Middleware (Render Free Tier)"]
        Docker["Docker (eclipse-temurin:21-jre-jammy)"]
        Spring["Java 21 + Spring Boot 3.2.3<br/>REST API (/api/v1/**)"]
        Sec["Stateless JWT Security + BCrypt"]
        TxEngine["@Transactional ACID Stock Engine<br/>(PESSIMISTIC_WRITE FOR UPDATE)"]
        Pool["HikariCP Pool (maxPoolSize=5)"]
    end

    subgraph T3["Tier 3: Persistence (Neon Free Tier)"]
        Neon[("Neon Serverless PostgreSQL<br/>TLS/SSL (sslmode=require)<br/>Tables: users, categories, products,<br/>product_images (BYTEA), transactions, audit_logs")]
    end

    subgraph Dist["Distribution Tier (Firebase Spark)"]
        Portal["Firebase Hosting Portal<br/>hosting/index.html + APK Download"]
    end

    App --> CartState
    App --> ImgComp
    CartState --> Net
    ImgComp --> Net
    Net -- "HTTPS JSON / Multipart + Bearer JWT" --> Spring
    Docker --> Spring
    Spring --> Sec
    Spring --> TxEngine
    TxEngine --> Pool
    Pool -- "TLS JDBC SSL" --> Neon
    Portal -. "Tester Downloads APK" .-> App
    Portal -. "Live GET /api/v1/health Check" .-> Spring
```

---

## 2. Repository & Module Topology

Aligned with `agents/agents.config.json` and `orchestrator/orchestrator.js`:

```text
weldstock-inventory/
├── docs/
│   ├── brd.md                              # Business Requirements & WL-01..WL-08 (weldstock-ba)
│   ├── prd.md                              # Product Requirements & Mobile UX Flows (weldstock-ba)
│   ├── technical-spec.md                   # Schema, REST Contracts & Sequences (weldstock-ba / tech-lead)
│   ├── deployment/deployment-guide.md      # Neon, Render & Firebase Runbook (weldstock-deploy-qa)
│   ├── qa/
│   │   ├── test-plan-and-cases.md          # Test Matrix & Cases (weldstock-deploy-qa)
│   │   └── test-evidence-and-release-certification.md
│   └── pm-status-report.md                 # Final PM Sign-off Report (weldstock-pm)
├── spec.md                                 # Canonical SDD Spec & Given-When-Then ACs
├── plan.md                                 # This Delivery & Architecture Plan
├── tasks.md                                # Granular WP01..WP07 Task Matrix
├── data-model.md                           # Physical ERD & Neon/H2 Data Dictionary (weldstock-db)
├── kanban.json                             # Live Work Package Lane Tracker
├── render.yaml                             # Render Free Docker Service Blueprint
├── firebase.json / .firebaserc             # Firebase Hosting Configuration
├── hosting/
│   ├── index.html                          # Testing APK Download & Health Portal
│   └── downloads/                          # Built APK binary artifact
├── backend/                                # Tier 2: Java 21 LTS + Spring Boot 3.2.3
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/main/
│       ├── resources/
│       │   ├── application.yml
│       │   └── db/schema.sql               # Idempotent PostgreSQL + H2 DDL & Seed Catalog
│       └── java/com/weldstock/
│           ├── WeldStockApplication.java
│           ├── config/NeonDataSourceConfig.java
│           ├── security/                   # JwtService, JwtAuthFilter, SecurityConfig
│           ├── entity/                     # User, Category, Product, ProductImage, Transaction...
│           ├── repository/                 # Spring Data JPA + LockModeType.PESSIMISTIC_WRITE
│           ├── service/                    # AuthService, CatalogService, TransactionService
│           ├── controller/                 # Health, Auth, Category, Product, Transaction APIs
│           └── exception/                  # GlobalExceptionHandler + ApiErrorResponse
└── android/                                # Tier 1: Kotlin + Jetpack Compose App
    ├── build.gradle.kts
    └── app/
        ├── build.gradle.kts
        └── src/main/kotlin/com/weldstock/inventory/
            ├── MainActivity.kt
            ├── network/WeldApiClient.kt
            ├── data/InventoryRepository.kt
            ├── state/CartStateManager.kt
            ├── util/ImageCompressor.kt
            └── ui/
                ├── theme/Theme.kt
                ├── components/             # CategoryTile, ProductCard, CartPill, ModeSwitchDialog
                └── screens/MainAppContainer.kt
```

---

## 3. Key Architectural Decision Records (ADRs)

| ADR ID | Decision | Alternatives Considered | Rationale & Trade-offs |
| :--- | :--- | :--- | :--- |
| **ADR-01** | **Store product images as `BYTEA` in Neon `product_images` table** | Local disk inside Render Docker container; external S3/Cloudinary bucket | Render Free Tier uses an **ephemeral filesystem** wiped on every redeploy/restart. Keeping images (`<= 500 KB` client-compressed JPEG, `<= 2 MB` server cap) in Neon `BYTEA` keeps the architecture strictly 3-tier with zero extra paid storage accounts. |
| **ADR-02** | **Dual-compatible SQL (`Neon PostgreSQL 15/16` + `H2 PostgreSQL mode`)** | PostgreSQL-only native SQL (`SERIAL`, `JSONB`) or Flyway migrations | `IDENTITY` PKs, `BYTEA`, `TEXT`, and standard `FOR UPDATE` locking work identically in Neon production and offline H2 JUnit tests (`spring.sql.init`), enabling fast deterministic builds without needing live DB access during Maven compilation/tests. |
| **ADR-03** | **Structural Single-Mode Cart (`actionType` at transaction header + Android `CartStateManager`)** | Per-item `actionType` inside `items[]` | Having a single top-level `actionType` (`ADD` \| `SELL`) on `POST /api/v1/transactions` + DB `CHECK` constraint makes mixed-mode transactions impossible across all 3 tiers (`WL-05`). |
| **ADR-04** | **Deadlock-free pessimistic locking (`ORDER BY product_id ASC` + `FOR UPDATE`)** | Optimistic locking (`@Version` retry loops) | In multi-item cart checkouts, sorting `productIds` deterministically before issuing `SELECT ... FOR UPDATE` prevents circular AB/BA lock deadlocks and ensures immediate HTTP `409 Conflict` when stock runs out (`WL-07`). |
| **ADR-05** | **Client-side Bitmap downscale + JPEG compression before upload** | Raw gallery file upload (`3–12 MB`) | Prevents mobile data waste, avoids Render Free Tier request memory spikes, and keeps Neon Free Tier 512 MB storage lean (`WL-03`). |
| **ADR-06** | **Render Free Tier cold-start pre-warm (`GET /api/v1/health`) + 60s OkHttp timeouts** | Default 10s OkHttp timeout | Render Free containers spin down after 15 min idle. Pre-warming `/health` on app launch + 60s connect/read timeouts prevents spurious login failures on first cold start (`WL-08`). |
| **ADR-07** | **Pure Kotlin `org.json` / OkHttp client (`WeldApiClient`) + Compose Material 3** | Heavy Retrofit/Moshi annotation processors | Keeps Android Gradle build fast, deterministic, and lightweight while keeping unit tests cleanly decoupled from Android framework dependencies. |

---

## 4. Work Package Delivery Sequence (`WP01` .. `WP07`)

| WP ID | Title | Owner Agent | Dependencies | Exit Criteria |
| :--- | :--- | :--- | :--- | :--- |
| **WP01** | Project Governance & Multi-Agent Setup | `weldstock-pm` | — | `agents.config.json`, `kanban.json`, `orchestrator.js` operational |
| **WP02** | Business Analysis, BRD/PRD & WL-01..WL-08 Specs | `weldstock-ba` | WP01 | `docs/brd.md`, `docs/prd.md`, `spec.md`, `plan.md`, `docs/technical-spec.md`, `tasks.md` approved |
| **WP03** | Neon PostgreSQL Schema & Seed Catalog | `weldstock-db` | WP02 | `schema.sql`, `data-model.md`, idempotent tables + seeded users & welding products verified |
| **WP04** | Java 21 Spring Boot API, JWT & ACID Engine | `weldstock-java` | WP02, WP03 | All `/api/v1` endpoints, JWT, multipart images, `@Transactional` lock + JUnit/MockMvc passing |
| **WP05** | BigBasket/Instamart Jetpack Compose Android App | `weldstock-android` | WP02, WP04 | All 6 screens, `CartStateManager`, JPEG picker, unit tests & verified debug APK built |
| **WP06** | Cloud Deployment (Neon, Render, Firebase) & QA | `weldstock-deploy-qa` | WP03, WP04, WP05 | Live Render `/health` 200, live Neon DB, Firebase APK portal live, E2E + emulator QA passed |
| **WP07** | Final PM Audit, Walkthrough & Release Sign-Off | `weldstock-pm` | WP06 | `npm run pipeline` 100% pass, `docs/pm-status-report.md` signed, GitHub synced |

---

## 5. Verification & Release Readiness Gates

1. **Automated Governance Check**: `npm run pipeline` passes all agent artifact & constraint audits.
2. **Backend Build & Test Gate**: `mvn test` in `backend/` passes 100% (Auth JWT, Category/Product creation, Image upload/download, Single-mode ADD/SELL, 409 Insufficient Stock atomic rollback, Concurrent sell thread safety).
3. **Android Build & Unit Test Gate**: `./gradlew testDebugUnitTest assembleDebug` in `android/` passes 100% (including `CartStateManager` single-mode invariant tests) and outputs installable debug APK.
4. **Live Cloud E2E Gate**: Live curl/integration verification against Render URL + Neon PostgreSQL (`health`, `login`, `categories`, `products` + `image`, `transactions` ADD/SELL/409).
5. **Emulator Visual Gate**: Fresh APK installed on Android Emulator showing Category-First Home, Add Product (`Mangalam 6013`), Cart mode switch modal, Bill/Challan checkout, and Ledger screen.
6. **GitHub Sync Gate**: All commits pushed to `https://github.com/pushpendrarait/weldstock-inventory` (`main`).
