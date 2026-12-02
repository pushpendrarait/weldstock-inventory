# Work Package & Task Execution Matrix — WeldStock Inventory

| Metadata | Value |
| :--- | :--- |
| **Mission** | `001-weldstock-inventory-mvp` |
| **Project Manager** | `weldstock-pm` |
| **Business Analyst** | `weldstock-ba` |
| **Technical Lead** | `weldstock-tech-lead` |
| **Rule Coverage** | `WL-01` through `WL-08` |
| **Release Verdict** | **ALL WORK PACKAGES DONE — RELEASED (`v1.0.0-qa`)** |

---

## Summary Board (Mirrors `kanban.json`)

| WP ID | Work Package | Assigned Agent | Dependencies | Status |
| :--- | :--- | :--- | :--- | :--- |
| **WP01** | Project Governance & Hierarchical Multi-Agent Setup | `weldstock-pm` | — | Done |
| **WP02** | Business Analysis, BRD/PRD & Welding Inventory Rules | `weldstock-ba` | WP01 | Done |
| **WP03** | Neon Serverless PostgreSQL Schema & Seed Catalog | `weldstock-db` | WP02 | Done |
| **WP04** | Java 21 Spring Boot REST API, JWT & ACID Cart Engine | `weldstock-java` | WP02, WP03 | Done |
| **WP05** | BigBasket/Instamart Style Jetpack Compose Android App | `weldstock-android` | WP02, WP04 | Done |
| **WP06** | Free-Tier Cloud Deployment & QA Certification | `weldstock-deploy-qa` | WP03, WP04, WP05 | Done |
| **WP07** | Final PM Audit, Emulator Walkthrough & Release Sign-Off | `weldstock-pm` | WP06 | Done |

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
- [x] `T2.5` Author Technical & API Contract Specification (`docs/technical-spec.md`)
- [x] `T2.6` Author Work Package & Task Matrix (`tasks.md`) aligned with `kanban.json`

---

## WP03 — Neon Serverless PostgreSQL Schema & Seed Catalog (`weldstock-db`)
- [x] `T3.1` Author `backend/src/main/resources/db/schema.sql` with dual-compatible PostgreSQL + H2 `MODE=PostgreSQL` DDL (`BYTEA` images, `CHECK` constraints)
- [x] `T3.2` Define all 7 tables: `weld_users`, `weld_categories`, `weld_products`, `weld_product_images`, `weld_inventory_transactions`, `weld_inventory_transaction_items`, `weld_audit_logs`
- [x] `T3.3` Specify & verify startup `DataSeeder` accounts (`admin`, `operator1`, `storekeeper`) with BCrypt hashes (`WL-01`)
- [x] `T3.4` Specify 6 welding categories and 19 starter products including `Mangalam 6013` (`120 Boxes`) under `Welding Electrodes` (`WL-02`, `WL-03`)
- [x] `T3.5` Author `data-model.md` physical ERD and data dictionary

---

## WP04 — Java 21 Spring Boot REST API, JWT & ACID Cart Engine (`weldstock-java`)
- [x] `T4.1` Configure `backend/pom.xml` (Java 21, Spring Boot 3.2.3 Web/JPA/Security/Validation, PostgreSQL + H2, JJWT) and `application.properties`
- [x] `T4.2` Implement `NeonDataSourceConfig.java` parsing `DATABASE_URL` to HikariCP SSL JDBC pool (`maxPoolSize=5`) with H2 test fallback (`WL-08`)
- [x] `T4.3` Implement `GET /api/v1/health` with live `SELECT 1` DB check (`WL-08`)
- [x] `T4.4` Implement JWT auth (`POST /api/v1/auth/login`, `POST /api/v1/auth/register`, `GET /api/v1/auth/me`) + `SecurityConfig` (`WL-01`)
- [x] `T4.5` Implement Category & Product endpoints (`GET/POST /api/v1/categories`, `GET/POST /api/v1/products`) supporting inline category creation and opening stock ledger entry (`WL-02`, `WL-03`)
- [x] `T4.6` Implement Product Image upload/download (`POST/PUT/GET /api/v1/products/{id}/image`) backed by `weld_product_images` `BYTEA` (`2 MB` cap) (`WL-03`)
- [x] `T4.7` Implement `@Transactional` ACID Cart Commit (`POST /api/v1/transactions`) & Ledger (`GET /api/v1/transactions`) enforcing single `txnType`, mandatory `billNumber` & `challanNumber`, optional `comment`, deterministic `FOR UPDATE` locks, and HTTP `409` on insufficient stock (`WL-05`, `WL-06`, `WL-07`)
- [x] `T4.8` Write `backend/Dockerfile` and `render.yaml` (`WL-08`)
- [x] `T4.9` Pass 9/9 Maven JUnit tests (`mvn -B clean test package`)

---

## WP05 — BigBasket/Instamart Style Jetpack Compose Android App (`weldstock-android`)
- [x] `T5.1` Configure `android/build.gradle.kts`, `android/app/build.gradle.kts`, `AndroidManifest.xml`, and BigBasket/Instamart theme
- [x] `T5.2` Implement `WeldApiClient.kt` (`HttpURLConnection`, Bearer JWT, 60s Render cold-start timeouts) and `InventoryRepository.kt`
- [x] `T5.3` Implement pure Kotlin `CartStateManager.kt` enforcing Single-Mode Cart Invariant (`ADD` vs `SELL`, cross-mode switch prompt, cart-level uniform mode toggle) (`WL-05`)
- [x] `T5.4` Implement `ImageCompressor.kt` (client-side Bitmap resize + JPEG compression) (`WL-03`)
- [x] `T5.5` Build Login & Registration screen with `/health` indicator and demo credential quick-fill (`WL-01`)
- [x] `T5.6` Build Category-First Home Screen (2-column BigBasket/Instamart grid, search bar, `+ Add Product` CTA, sticky bottom cart bar) (`WL-02`)
- [x] `T5.7` Build Add New Product modal/sheet (existing or inline new category, optional device photo picker) (`WL-03`)
- [x] `T5.8` Build Category Products screen with category chips, product images, live stock badges, `+ ADD` / `- SELL` controls, stepper & numeric input (`WL-04`)
- [x] `T5.9` Build Cart & Checkout screen with uniform `+ Add` / `- Sell` toggle, cross-mode dialog, **Bill Number**, **Challan Number**, **Optional Comment**, and HTTP `409` handling (`WL-05`, `WL-06`)
- [x] `T5.10` Build Transaction Ledger screen (`WL-07`)
- [x] `T5.11` Pass 10/10 Gradle JVM unit tests and assemble signed debug APK (`testDebugUnitTest assembleDebug`)

---

## WP06 — Free-Tier Cloud Deployment (Neon, Render, Firebase) & QA (`weldstock-deploy-qa`)
- [x] `T6.1` Provision Neon Serverless PostgreSQL (`weldstock-db` / `icy-hill-15675118`) and initialize schema + seed data (`WL-08`)
- [x] `T6.2` Deploy Java 21 Docker service to Render Free Tier (`https://weldstock-backend.onrender.com`) wired to Neon `DATABASE_URL` (`WL-08`)
- [x] `T6.3` Wire live Render URL into Android APK, resolve emulator QA bugs (`QA-BUG-001`, `QA-BUG-002`), and rebuild testing APK
- [x] `T6.4` Deploy Firebase Hosting APK Download & Status Portal (`https://weldstock-pushp.web.app`) + GitHub Release `v1.0.0-qa` APK asset (`WL-08`)
- [x] `T6.5` Author `docs/deployment/deployment-guide.md` and `docs/qa/test-plan-and-cases.md`
- [x] `T6.6` Execute 10/10 live Render+Neon E2E checks & Android Emulator visual walkthrough (`docs/qa/test-evidence-and-release-certification.md`)

---

## WP07 — Final PM Audit, Emulator Walkthrough & Release Sign-Off (`weldstock-pm`)
- [x] `T7.1` Run `node orchestrator/orchestrator.js pipeline` & `verify` (7/7 checks pass)
- [x] `T7.2` Update `kanban.json`, `tasks.md`, and author `docs/pm-status-report.md`
- [x] `T7.3` Verify final GitHub synchronization (`https://github.com/pushpendrarait/weldstock-inventory`)
