# WeldStock Inventory — Cloud & Mobile Deployment Guide

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-DEPLOY-001` |
| **System** | WeldStock Inventory (Welding Consumables Depot) |
| **Author** | `weldstock-deploy-qa` (Cloud Release & QA Lead) |
| **Last Verified** | 2026-12-02 |

---

## 1. Live Production & QA Infrastructure Inventory

| Component | Provider / Platform | Identifier / Endpoint | Region / Plan |
| :--- | :--- | :--- | :--- |
| **Database** | Neon Serverless PostgreSQL (PG 18) | Project `weldstock-db` (`icy-hill-15675118`) | `aws-ap-southeast-1` (Free Tier, `sslmode=require`, `0.25 CU`) |
| **DB Pooler Host** | Neon PgBouncer Pooler | `ep-empty-waterfall-bixl80pf-pooler.c-5.ap-southeast-1.aws.neon.tech` | Pooled TLS port `5432`, DB `neondb` |
| **Backend API** | Render Docker Web Service | `https://weldstock-backend.onrender.com` (`srv-dc7rc5m7bikc73epgv4g`) | `singapore` (`free` plan, `docker`, rootDir `backend`) |
| **Source Repository** | GitHub | `https://github.com/pushpendrarait/weldstock-inventory` (`main`) | Public Repository |
| **APK Portal** | Firebase Hosting (`weldstock-pushp`) | `https://weldstock-pushp.web.app` | Spark Plan (`hosting` public dir `hosting/`) |
| **APK Artifact CDN** | GitHub Releases (`v1.0.0-qa`) | `https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk` (302 &rarr; GitHub Release asset) | `12,637,720` bytes (`12.05 MB`) |

> **Security Rule**: Raw Neon credentials (`DATABASE_URL` containing database password) and `JWT_SECRET` are injected strictly as Render environment variables and are **never** stored in tracked repository files, Android APK resources, or documentation.

---

## 2. Stage 1 — Neon Serverless PostgreSQL Provisioning

1. **Create Neon Project (`aws-ap-southeast-1`)**:
   ```powershell
   $env:npm_config_yes="true"
   npx neonctl projects create --name weldstock-db --region-id aws-ap-southeast-1 --org-id org-blue-darkness-00540824 --output json
   ```
   - Provisioned Project ID: `icy-hill-15675118` (PostgreSQL 18).
2. **Retrieve Pooled Connection String On-Demand** (do not commit output):
   ```powershell
   npx neonctl connection-string --project-id icy-hill-15675118 --pooled
   ```
3. **Schema Initialization & Idempotent Seeding**:
   - `NeonDataSourceConfig.java` parses `postgresql://` / `postgres://` URIs, enforces `sslmode=require`, configures `HikariDataSource` (`maximumPoolSize=5`, `minimumIdle=1`), and runs `classpath:db/schema.sql` (`CREATE TABLE IF NOT EXISTS` across all 7 tables: `weld_users`, `weld_categories`, `weld_products`, `weld_product_images`, `weld_inventory_transactions`, `weld_inventory_transaction_items`, `weld_audit_logs`).
   - `DataSeeder.java` idempotently seeds 3 BCrypt accounts (`admin`, `operator1`, `storekeeper`), 6 welding categories, and 19 starter consumables.

---

## 3. Stage 2 — GitHub Repository Setup & Sync

1. Ensure `.gitignore` excludes `backend/target/`, `android/.gradle/`, `android/app/build/`, `android/local.properties`, `.firebase/`, and `.env*`.
2. Initialize/push `main` branch to `https://github.com/pushpendrarait/weldstock-inventory.git` using OpenSSL backend over HTTPS:
   ```powershell
   git -c http.sslBackend=openssl push -u origin main
   ```

---

## 4. Stage 3 — Render Docker Web Service (`weldstock-backend`)

1. **Dockerfile (`backend/Dockerfile`)**:
   - Multi-stage build: `maven:3.9.6-eclipse-temurin-21` compiles `weldstock-backend-1.0.0.jar`; runtime image `eclipse-temurin:21-jre-jammy` runs as non-root `appuser` with container-aware JVM flags (`-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Dserver.port=${PORT:-8080}`).
2. **Create Service via Render CLI**:
   ```powershell
   $dbUrl = (npx neonctl connection-string --project-id icy-hill-15675118 --pooled).Trim()
   # Generate random 64-char hex JWT_SECRET in memory
   render services create `
     --name weldstock-backend `
     --type web_service `
     --runtime docker `
     --plan free `
     --region singapore `
     --repo https://github.com/pushpendrarait/weldstock-inventory `
     --branch main `
     --root-directory backend `
     --health-check-path /api/v1/health `
     --env-var "DATABASE_URL=$dbUrl" `
     --env-var "JWT_SECRET=$jwtSecret" `
     --confirm `
     --output json
   ```
   - Assigned Service ID: `srv-dc7rc5m7bikc73epgv4g`
   - Initial Live Deploy ID: `dep-dc7rc667bikc73eph040`
3. **Health Check Verification**:
   ```powershell
   Invoke-RestMethod -Uri "https://weldstock-backend.onrender.com/api/v1/health" -TimeoutSec 60
   ```
   - Returns HTTP 200 with `"status": "UP"`, `"database": "Neon PostgreSQL"`, and `"dbConnected": true`.
   - **Cold-Start Note**: Render Free Tier containers spin down after 15 minutes of inactivity; the first request after sleep takes ~25–50 seconds. The Android client configures `CONNECT_TIMEOUT_MS = 20_000` and `READ_TIMEOUT_MS = 60_000` in `WeldApiClient.kt`.

---

## 5. Stage 4 — Android Build & APK Wiring

1. `WeldApiClient.kt` targets:
   - `RENDER_PROD_URL = "https://weldstock-backend.onrender.com"`
   - `READ_TIMEOUT_MS = 60_000`
2. Build and run unit tests:
   ```powershell
   cd C:\Users\pushp\googlews\weldstock-inventory\android
   .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
   ```
3. Output APK:
   - `android/app/build/outputs/apk/debug/app-debug.apk`
   - Copied to `hosting/downloads/weldstock-inventory-testing.apk` (`12,637,720` bytes, SHA-256 `aaaece95a3c9dd69b53cca0267c9aad8f2219ee433c9a28460b49c78ba850f60`).

---

## 6. Stage 5 — Firebase Hosting Portal & APK Distribution

1. Firebase Project: `weldstock-pushp` (`.firebaserc`).
2. **Firebase Spark Plan Constraint & Architecture**:
   - Direct upload of `.apk` executables to Firebase Hosting on the free Spark billing plan is rejected by Firebase (`HTTP 400: Executable files are forbidden on the Spark billing plan`).
   - To preserve free-tier hosting while providing a seamless one-click `/downloads/weldstock-inventory-testing.apk` URL:
     - `hosting/index.html` is deployed to Firebase Hosting (`https://weldstock-pushp.web.app`).
     - The signed debug APK is published as an official GitHub Release asset (`v1.0.0-qa`) at `https://github.com/pushpendrarait/weldstock-inventory/releases/download/v1.0.0-qa/weldstock-inventory-testing.apk`.
     - `firebase.json` excludes `**/*.apk` from Firebase static uploads and defines an HTTP `302` redirect from `/downloads/weldstock-inventory-testing.apk` to the GitHub Release asset.
3. Deploy portal:
   ```powershell
   firebase deploy --only hosting
   ```
4. Verify live endpoints:
   - Portal: `https://weldstock-pushp.web.app/` &rarr; HTTP 200 (`16,021` bytes HTML)
   - APK Download: `https://weldstock-pushp.web.app/downloads/weldstock-inventory-testing.apk` &rarr; HTTP 302 &rarr; HTTP 200 (`12,637,720` bytes, SHA-256 `aaaece95a3c9dd69b53cca0267c9aad8f2219ee433c9a28460b49c78ba850f60`).
