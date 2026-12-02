# Work Package & Task Execution Matrix — WeldStock Inventory

| Metadata | Value |
| :--- | :--- |
| **Mission** | `001-weldstock-inventory-mvp` |
| **Project Manager** | `weldstock-pm` |
| **Business Analyst** | `weldstock-ba` |
| **Technical Lead** | `weldstock-tech-lead` |
| **Rule Coverage** | `WL-01` through `WL-08` |

---

## Summary Board (Mirrors `kanban.json`)

| WP ID | Work Package | Assigned Agent | Dependencies | Status |
| :--- | :--- | :--- | :--- | :--- |
| **WP01** | Project Governance & Hierarchical Multi-Agent Setup | `weldstock-pm` | — | Done |
| **WP02** | Business Analysis, BRD/PRD & Welding Inventory Rules | `weldstock-ba` | WP01 | Completed (Pending PM Review) |
| **WP03** | Neon Serverless PostgreSQL Schema & Seed Catalog | `weldstock-db` | WP02 | In Progress / Next |
| **WP04** | Java 21 Spring Boot REST API, JWT & ACID Cart Engine | `weldstock-java` | WP02, WP03 | In Progress |
| **WP05** | BigBasket/Instamart Style Jetpack Compose Android App | `weldstock-android` | WP02, WP04 | In Progress |
| **WP06** | Free-Tier Cloud Deployment & QA Certification | `weldstock-deploy-qa` | WP03, WP04, WP05 | In Progress |
| **WP07** | Final PM Audit, Emulator Walkthrough & Release Sign-Off | `weldstock-pm` | WP06 | Backlog |

---

## WP01 — Project Governance & Hierarchical Multi-Agent Setup (`weldstock-pm`)
- [x] `T1.1` Initialize workspace structure (`backend/`, `android/`, `hosting/`, `docs/`, `orchestrator/`)
- [x] `T1.2` Configure 7-agent hierarchy in `agents/agents.config.json` and `AGENTS.md`
- [x] `T1.3` Set up `kanban.json` and `orchestrator/orchestrator.js` verification CLI

---

## WP02 — Business Analysis, BRD/PRD & Welding Inventory Rules (`weldstock-ba`)
- [x] `T2.1` Author Business Requirements Document (`docs/brd.md`) covering personas, KPIs, and `WL-01`..`WL-08`
- [x] `T2.2` Author Product Requirements Document (`docs/prd.md`) detailing BigBasket/Instamart mobile UX screens & flows
- [x] `T2.3` Author Feature Specification (`spec.md`) with `FR-01`..`FR-20` traceability & Given-When-Then acceptance criteria (`AC-01`..`AC-08`)
- [x] `T2.4` Author Delivery & Architecture Plan (`plan.md`) with 3-Tier Free Cloud topology and ADRs
- [x] `T2.5` Author Technical & API Contract Specification (`docs/technical-spec.md`) with Neon/H2 DDL, `/api/v1` JSON contracts, and sequence diagrams
- [x] `T2.6` Author Work Package & Task Matrix (`tasks.md`) aligned with `kanban.json`

---

## WP03 — Neon Serverless PostgreSQL Schema & Seed Catalog (`weldstock-db`)
- [ ] `T3.1` Author `backend/src/main/resources/db/schema.sql` with dual-compatible PostgreSQL + H2 `MODE=PostgreSQL` DDL (`IDENTITY` PKs, `BYTEA` images, `CHECK` constraints)
- [ ] `T3.2` Define all 7 tables: `users`, `categories`, `products`, `product_images`, `inventory_transactions`, `inventory_transaction_items`, `audit_logs`
- [ ] `T3.3` Seed default operator/admin test accounts (`admin`, `operator1`, `storekeeper`) with valid BCrypt hashes (`WL-01`)
- [ ] `T3.4` Seed 6 welding categories and 14 welding consumables including `Mangalam 6013` under `Welding Electrodes` (`WL-02`, `WL-03`)
- [ ] `T3.5` Author `data-model.md` physical ERD and data dictionary
- **Verification**: Execute schema initialization cleanly on H2 (`MODE=PostgreSQL`) and live Neon Serverless PostgreSQL (`sslmode=require`).

---

## WP04 — Java 21 Spring Boot REST API, JWT & ACID Cart Engine (`weldstock-java`)
- [ ] `T4.1` Configure `backend/pom.xml` (Java 21, Spring Boot 3.2.3 Web/JPA/Security/Validation, PostgreSQL + H2, JJWT) and `application.yml`
- [ ] `T4.2` Implement `NeonDataSourceConfig.java` parsing `DATABASE_URL` (`postgresql://...`) to HikariCP SSL JDBC pool (`maxPoolSize=5`) with H2 test fallback (`WL-08`)
- [ ] `T4.3` Implement `GET /api/v1/health` with live `SELECT 1` DB check (`WL-08`)
- [ ] `T4.4` Implement JWT auth (`POST /api/v1/auth/login`, `POST /api/v1/auth/register`, `GET /api/v1/auth/me`) + `SecurityConfig` (`WL-01`)
- [ ] `T4.5` Implement Category & Product endpoints (`GET/POST /api/v1/categories`, `GET/POST /api/v1/products`) supporting inline category creation and opening stock ledger entry (`WL-02`, `WL-03`)
- [ ] `T4.6` Implement Product Image upload/download (`POST /api/v1/products/{id}/image`, `GET /api/v1/products/{id}/image`) backed by `product_images` `BYTEA` with `2 MB` size limit (`WL-03`)
- [ ] `T4.7` Implement `@Transactional` ACID Cart Commit (`POST /api/v1/transactions`) & Ledger (`GET /api/v1/transactions`) enforcing single `actionType`, non-blank `billNumber` & `challanNumber`, optional `comment`, deterministic `PESSIMISTIC_WRITE` locks, and HTTP `409` on insufficient stock (`WL-05`, `WL-06`, `WL-07`)
- [ ] `T4.8` Write `backend/Dockerfile` (`eclipse-temurin:21-jre-jammy`) and `render.yaml` (`WL-08`)
- [ ] `T4.9` Implement JUnit + MockMvc integration tests covering auth, product creation, image upload, single-mode commit, 409 rollback, and concurrent sell safety
- **Verification**: `cd backend && mvn test` passes 100%.

---

## WP05 — BigBasket/Instamart Style Jetpack Compose Android App (`weldstock-android`)
- [ ] `T5.1` Configure `android/build.gradle.kts`, `android/app/build.gradle.kts`, AndroidManifest (Internet + Photo Picker permissions), and industrial Material 3 theme
- [ ] `T5.2` Implement `WeldApiClient.kt` (OkHttp, Bearer JWT interceptor, 60s Render cold-start timeouts) and `InventoryRepository.kt`
- [ ] `T5.3` Implement pure Kotlin `CartStateManager.kt` enforcing Single-Mode Cart Invariant (`ADD` vs `SELL`, cross-mode switch prompt, cart-level uniform mode toggle) (`WL-05`)
- [ ] `T5.4` Implement `ImageCompressor.kt` (client-side Bitmap resize `<= 1024px` + JPEG 78% compression) (`WL-03`)
- [ ] `T5.5` Build Login & Registration screen with `/health` warm-up indicator and demo credential quick-fill (`WL-01`)
- [ ] `T5.6` Build Category-First Home Screen (2-column BigBasket/Instamart grid, search bar, prominent `+ Add New Product` CTA, sticky bottom cart pill) (`WL-02`)
- [ ] `T5.7` Build Add New Product modal/screen (existing or inline new category, `Mangalam 6013` workflow, optional gallery image picker) (`WL-03`)
- [ ] `T5.8` Build Category Products screen with horizontal category chips, authenticated product images, live stock pills, `+ Add` / `- Sell` buttons, stepper & custom quantity input (`WL-04`)
- [ ] `T5.9` Build Cart & Checkout screen with Cart-level `+ Add` / `- Sell` toggle, cross-mode confirmation dialog, mandatory **Bill Number**, mandatory **Challan Number**, **Optional Comment**, and HTTP `409` stock conflict alert (`WL-05`, `WL-06`)
- [ ] `T5.10` Build Transaction Ledger & Profile/Health screens (`WL-07`)
- [ ] `T5.11` Write Kotlin JVM unit tests (`CartStateManagerTest`, JSON/DTO contract tests) and build verified debug APK
- **Verification**: `./gradlew testDebugUnitTest assembleDebug` succeeds cleanly and outputs APK.

---

## WP06 — Free-Tier Cloud Deployment (Neon, Render, Firebase) & QA (`weldstock-deploy-qa`)
- [ ] `T6.1` Provision Neon Serverless PostgreSQL database and initialize schema & seed data (`WL-08`)
- [ ] `T6.2` Deploy Java 21 Docker service to Render Free Tier (`render.yaml` / Docker) wired to Neon `DATABASE_URL` (`WL-08`)
- [ ] `T6.3` Build Android debug APK pointing to live Render HTTPS API URL and place in `hosting/downloads/`
- [ ] `T6.4` Build & deploy Firebase Hosting APK Download Portal (`firebase.json`, `.firebaserc`, `hosting/index.html`) (`WL-08`)
- [ ] `T6.5` Author `docs/deployment/deployment-guide.md` and `docs/qa/test-plan-and-cases.md`
- [ ] `T6.6` Execute live Render+Neon E2E API verification & Android Emulator UI walkthrough, recording evidence in `docs/qa/test-evidence-and-release-certification.md`

---

## WP07 — Final PM Audit, Emulator Walkthrough & Release Sign-Off (`weldstock-pm`)
- [ ] `T7.1` Run `npm run pipeline` and confirm 100% pass across all 7 agents and architectural audits
- [ ] `T7.2` Update `kanban.json` (`WP02`..`WP07` moved to `done`) and author `docs/pm-status-report.md`
- [ ] `T7.3` Verify automatic GitHub synchronization (`https://github.com/pushpendrarait/weldstock-inventory`)
