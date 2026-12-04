# WeldStock Inventory — Native iOS Client (iOS 16+ / SwiftUI)

Native Swift 5.9+ / SwiftUI iOS client for **WeldStock Inventory**, built with zero third-party dependencies and configured with **XcodeGen** (`project.yml`). Connects directly to the live Java 21 Spring Boot backend on Render (`https://weldstock-backend.onrender.com`) or a local Spring Boot server (`http://localhost:8080`).

## Architecture Overview

- **Target Deployment**: iOS 16.0+, Swift 5.9+
- **Bundle Identifier**: `com.weldstock.inventory`
- **Dependencies**: Zero external packages (pure `SwiftUI`, `Foundation`, `PhotosUI`, `UIKit`, `XCTest`)
- **Timeout Handling**: `URLSession` configured with `timeoutIntervalForRequest = 60s` and `timeoutIntervalForResource = 90s` for Render Free Tier cold starts.

### Key Features (100% Parity with Android)
- **Authentication & Server Settings**: Login/Register (`/api/v1/auth/login`, `/register`, `/me`), quick-fill demo chips (`operator1` / `WeldStock@2026`, `admin` / `WeldAdmin@2026`), and live `/api/v1/health` latency + Neon count inspection.
- **Multi-Depot Switching**: Active Depot header strip, Depot Selector modal with SKU/stock stats, Admin-only `+ Add New Depot`, and non-empty cart switch protection.
- **Category-First Catalog**: 2-column BigBasket/Instamart category grid, 4 live KPI tiles (`Categories`, `Total SKUs`, `Stock Units`, `Low Stock`), global & category-scoped search, `+ ADD` / `- SELL` (disabled when depot stock `<= 0`), inline steppers, tap-to-enter exact quantity sheet, and Admin-only Edit/Delete.
- **Add / Edit Product**: Existing vs `+ New Category`, unit pills, depot opening/current stock, low-stock threshold, and `PhotosPicker` JPEG compression (`maxEdge: 800`, quality `0.78`) + `removeImage` toggle.
- **Single-Mode Cart & Checkout**: Strict `ADD` or `SELL` mode invariant with conflict prompt, uniform cart mode toggle, mandatory Bill Number & Challan Number, `409 INSUFFICIENT_STOCK` handling with auto-refresh, and Transaction Receipt sheet.
- **Inventory Ledger**: Search across Bill/Challan/Product/Depot, Type filters (`All`, `+ Added`, `- Sold`), Depot filter chips, and per-line `before -> after` stock snapshots.

---

## Option 1: Build & Run Locally on macOS (Xcode)

> **Note**: Apple iOS `.app` / `.ipa` compilation requires macOS + Xcode (cannot compile natively on Windows).

1. Install **Xcode 15+** (or Xcode 16+) and **XcodeGen**:
   ```bash
   brew install xcodegen
   ```
2. Generate the Xcode project from `ios/project.yml`:
   ```bash
   cd ios
   xcodegen generate
   ```
3. Run unit tests from CLI or Xcode (`Cmd + U`):
   ```bash
   xcodebuild test \
     -project WeldStockInventory.xcodeproj \
     -scheme WeldStockInventory \
     -destination 'platform=iOS Simulator,name=iPhone 16'
   ```
4. Open `WeldStockInventory.xcodeproj` in Xcode:
   - Select **WeldStockInventory** target -> **Signing & Capabilities**.
   - Choose your **Apple Developer Team** (free Personal Team works for USB device testing; paid Apple Developer Program for TestFlight / Ad-Hoc distribution).
   - Connect your iPhone via USB (or pick an iPhone Simulator) and press **Run (`Cmd + R`)**.

---

## Option 2: Download & Sideload Unsigned `.ipa` from GitHub Actions (`macos-15`)

Every push touching `ios/**` (or manual **Run workflow** dispatch) triggers `.github/workflows/ios-build.yml` on `macos-15`, which generates the Xcode project, runs `WeldStockInventoryTests`, archives a Release build, and uploads `weldstock-inventory-unsigned-ipa` (`weldstock-inventory-unsigned.ipa`).

### Sideloading onto an iPhone
1. Open the repository on GitHub -> **Actions** -> **iOS Build & Test** -> open the latest green run -> download the **`weldstock-inventory-unsigned-ipa`** artifact zip and extract `weldstock-inventory-unsigned.ipa`.
2. Sign & install onto your iPhone using one of the following tools:
   - **Sideloadly (Windows or macOS)**:
     1. Connect your iPhone to your PC/Mac via USB and trust the computer.
     2. Drag `weldstock-inventory-unsigned.ipa` into Sideloadly, enter your Apple ID, and click **Start**.
   - **AltStore / AltServer (Windows or macOS)**:
     1. Install AltServer on your computer and AltStore on your iPhone.
     2. Transfer `weldstock-inventory-unsigned.ipa` to your iPhone and open it in **AltStore** to sign and install.
   - **Apple Developer Enterprise / Ad-Hoc Re-Signing (macOS)**:
     Re-sign `Payload/WeldStockInventory.app` with your provisioning profile and `codesign` before installing via Xcode **Devices & Simulators** (`Cmd + Shift + 2`) or Apple Configurator.
3. On your iPhone, go to **Settings -> General -> VPN & Device Management**, select your Apple ID developer certificate, and tap **Trust**.
4. Launch **WeldStock** from your home screen!
