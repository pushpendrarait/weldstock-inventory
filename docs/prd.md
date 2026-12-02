# Product Requirements Document (PRD) — WeldStock Inventory

| Metadata | Value |
| :--- | :--- |
| **Document ID** | `WELD-PRD-001` |
| **Product Name** | **WeldStock Inventory** |
| **Platform** | Native Android (Kotlin + Jetpack Compose, Material 3) |
| **UX Design Paradigm** | BigBasket & Swiggy Instamart Ergonomics (High-Contrast Industrial Palette) |
| **Author** | `weldstock-ba` |
| **Reporting To** | `weldstock-pm` |
| **Version** | `1.0.0` |

---

## 1. Product Vision & UX Ergonomics

**WeldStock Inventory** brings the speed, visual clarity, and thumb-friendly ergonomics of **BigBasket** and **Swiggy Instamart** to welding consumables warehouses and hardware stockists. Instead of dense ERP tables, operators get:
- **Category-First Browsing** immediately after authentication (bold 2-column category tiles with SKU counts & low-stock pills).
- **One-Tap Dual Action Cards** (`+ Add to Inventory` in Emerald Green, `- Remove / Sell` in Burnt Amber/Crimson) with rapid `- 1 +` steppers and custom bulk quantity keypad.
- **Sticky Instamart-Style Bottom Cart Pill** showing item count, total units, and current batch mode (`ADD (+)` vs `SELL (-)`).
- **Unmistakable Single-Mode Safety** preventing mixed inward/outward transactions.
- **High-Contrast Industrial Theme**: Deep Slate Navy (`#0F172A`), Electric Welding Blue (`#1D4ED8`), Safety Amber (`#D97706`), Inward Stock Green (`#15803D`), Outward/Alert Red (`#DC2626`), Clean Off-White Surface (`#F8FAFC`).

---

## 2. Information Architecture & Screen Navigation Flow

```mermaid
flowchart TD
    Launch["App Launch / Splash<br/>(Pre-warm GET /api/v1/health)"] --> AuthCheck{"Valid JWT<br/>via GET /api/v1/auth/me?"}
    AuthCheck -- "No / 401" --> Login["Login & Register Screen<br/>(WL-01)"]
    Login -- "Login / Register OK" --> Home
    AuthCheck -- "Yes" --> Home

    Home["Category-First Home Screen<br/>Search Bar + '+ Add New Product' CTA + Category Grid<br/>(WL-02)"]
    Home -- "Tap '+ Add New Product'" --> AddProduct["Add New Product Sheet / Screen<br/>Existing or New Category + Optional JPEG Image<br/>(WL-03)"]
    Home -- "Tap Category Tile or Search" --> Catalog["Category Products & Search Screen<br/>Horizontal Category Chips + Dual '+/-' Product Cards<br/>(WL-04)"]
    AddProduct -- "Save Product" --> Catalog

    Catalog -- "Tap '+ Add' or '- Sell'" --> ModeCheck{"Matches Current<br/>Cart Mode?"}
    ModeCheck -- "Yes or Cart Empty" --> CartBar["Sticky Bottom Cart Pill Updated"]
    ModeCheck -- "Opposite Mode" --> SwitchModal["Confirm Switch Mode & Clear Cart?<br/>(WL-05)"]
    SwitchModal -- "Clear & Switch" --> CartBar
    SwitchModal -- "Keep Existing" --> Catalog

    CartBar -- "Tap 'View Cart'" --> Cart["Single-Mode Cart & Checkout Screen<br/>Mode Toggle (+/-) + Bill No. + Challan No. + Comment<br/>(WL-05, WL-06)"]
    Home -- "Bottom Nav: Cart" --> Cart
    Cart -- "Tap 'Finish / Submit'" --> SubmitAPI["POST /api/v1/transactions<br/>(ACID Row Lock - WL-07)"]
    SubmitAPI -- "201 Created" --> Receipt["Transaction Receipt Dialog & Ledger Refresh"]
    SubmitAPI -- "409 Insufficient Stock" --> StockErr["Inline Conflict Banner<br/>(Highlights Offending SKU & Available Qty)"]

    Home -- "Bottom Nav: Ledger" --> Ledger["Transaction Ledger Screen<br/>Search by Bill / Challan / TXN Code<br/>(WL-07)"]
    Home -- "Bottom Nav: Profile" --> Profile["Operator Profile & Server Health Screen<br/>Username, Role, API Status, Logout<br/>(WL-01)"]
```

---

## 3. Detailed Screen Specifications

### 3.1 Screen 1: Login & Registration (`WL-01`)
- **Purpose**: Authenticate operators and issue stateless Bearer JWTs.
- **UI Components**:
  - Brand Header: WeldStock emblem, tagline *"Welding Electrodes & Accessories Stock Control"*, live server status pill (`Warming API...` / `Cloud API Online`).
  - Segmented Mode Switch: **`Sign In`** | **`Create Account`**.
  - **Sign In Tab**:
    - `Username` text field (trimmed, lowercase/case-sensitive matched as entered; min 3 chars).
    - `Password` field with show/hide eye toggle.
    - Primary CTA: **`Sign In`**.
    - Testing Quick-Fill Helper Card (for QA / pilot evaluation): tap-to-fill demo credentials (`operator1` / `WeldStock@2026`, `admin` / `WeldAdmin@2026`).
  - **Create Account Tab**:
    - `Full Name` (required, e.g., *Vikram Sharma*).
    - `Username` (required, 3–50 alphanumeric/underscore chars).
    - `Password` (required, min 6 chars) + `Confirm Password`.
    - Primary CTA: **`Register & Continue`** -> calls `POST /api/v1/auth/register` and logs straight into the Category-First Home Screen.
- **Error Handling**:
  - `401 Unauthorized` -> `"Invalid username or password"`.
  - `409 Conflict` -> `"Username already taken. Please choose another."`.
  - Network/Cold-Start timeout -> Retry CTA with non-blocking message.

---

### 3.2 Screen 2: Category-First Home Screen (`WL-02`)
- **Purpose**: Immediate landing destination after login, modeled on BigBasket/Instamart category hubs.
- **Header & Top Actions**:
  - Top App Bar: Greeting (`"Hello, <FullName>"`), Role badge (`OPERATOR`/`ADMIN`), and Logout/Profile shortcut.
  - **Search Bar**: Sticky search input (`"Search Mangalam 6013, ESAB, Gloves, SKU..."`). Typing triggers instant search results list (local filter + `GET /api/v1/products?q=...`).
  - **Prominent `+ Add New Product` CTA**: High-visibility primary banner button right below the search bar so operators can onboard new SKUs in 1 tap.
- **KPI Summary Strip (Compact)**:
  - Total Categories | Total SKUs | Low-Stock Alerts badge (tapping filters low-stock items).
- **Product Category Grid (2 Columns)**:
  - Vibrant cards for each category (e.g., *Welding Electrodes*, *MIG & TIG Filler Wires*, *Welding Accessories & Cables*, *Safety Gear & PPE*, *Grinding & Cutting Discs*, *Gas Regulators & Nozzles*).
  - Each tile shows: Category Icon/Color accent, Category Name, SKU count (`"4 Products"`), and optional low-stock badge if any product in that category is `<= lowStockThreshold`.
  - Tapping a Category Tile navigates directly to **Category Products Screen** pre-filtered to that category.
- **Bottom Navigation Bar** (3 tabs + Cart Pill):
  - `Categories` (Home) | `Ledger` (Transactions) | `Account` (Profile & Health)
  - Floating **Sticky Cart Pill** anchored above Bottom Nav whenever `cart.items.isNotEmpty()`, showing mode color (Green for `ADD (+)`, Red/Amber for `SELL (-)`), item count, total quantity, and `View Cart ->`.

---

### 3.3 Screen 3: Add New Product Modal / Screen (`WL-03`)
- **Purpose**: Fast shop-floor onboarding of new welding SKUs (canonical example: *Mangalam 6013* under *Welding Electrodes*).
- **Form Fields**:
  1. **Category Selection** *(Required)*:
     - Mode switch or radio chips: **`Select Existing`** (dropdown/chips of existing categories, e.g., `Welding Electrodes`) vs **`+ New Category`** (inline text input, e.g., `Brazing Rods`).
  2. **Product Name** *(Required)*:
     - Text field with placeholder `"e.g., Mangalam 6013"`.
  3. **Brand** *(Optional)*:
     - Text field, e.g., `"Mangalam"`, `"ESAB"`, `"Ador"`.
  4. **Size / Gauge Spec** *(Optional)*:
     - Text field, e.g., `"3.15mm x 350mm"`, `"0.8mm 15kg"`, `"600A"`.
  5. **SKU / Item Code** *(Optional)*:
     - Text field, e.g., `"ELC-MANG-6013-315"`.
  6. **Unit of Measure** *(Optional, defaults to `"Box"`)*:
     - Quick selectable chips (`Box`, `Packet`, `Kg`, `Piece`, `Spool`, `Pair`, `Meter`) + custom text option.
  7. **Opening Stock** *(Optional, integer `>= 0`, defaults to `0`)*:
     - Numeric keypad input. If `> 0`, automatically records an opening stock `ADD` transaction (`OPENING-STOCK` / `INIT`) so the ledger balances from day one.
  8. **Low Stock Alert Threshold** *(Optional, integer `>= 0`, defaults to `10`)*.
  9. **Product Image** *(Optional)*:
     - Tap **`Pick Image from Gallery`** (Android Photo Picker `PickVisualMedia`).
     - Displays local thumbnail preview, `"Remove Image"` button, and compressed file size badge (e.g., `"JPEG ~180 KB"`).
     - Client compresses bitmap to max `1024px` longest edge at `78%` JPEG quality (`<= 500 KB` target) before calling `POST /api/v1/products/{id}/image`.
- **Save Flow**:
  - Creates product (and inline category if selected) via `POST /api/v1/products`.
  - If an image was picked, uploads image via `POST /api/v1/products/{id}/image`.
  - If image upload fails transiently, product creation still succeeds with a snackbar warning allowing retry (no silent data loss).

---

### 3.4 Screen 4: Category Products & Dual Action Selection (`WL-04`)
- **Purpose**: Browse products within a category (or across search) and stage `+ Add` or `- Sell` quantities into the Cart.
- **Top Strip**:
  - Horizontal scrollable Category Chips (`All`, `Welding Electrodes`, `MIG & TIG Filler Wires`, ...) Instamart-style for single-tap category hopping, plus `+ Add Product` icon in top bar.
- **Product Card Anatomy**:
  - **Left**: `72dp` rounded product image loaded from `GET /api/v1/products/{id}/image` (with Bearer token), falling back cleanly to a category-tinted welding vector icon when `hasImage == false`.
  - **Center**:
    - Product Name (Bold, e.g., `Mangalam 6013`)
    - Spec Subtitle (`Mangalam • 3.15mm x 350mm • SKU: ELC-MANG-6013-315`)
    - **Stock Pill**:
      - Green: `In Stock: 45 Box`
      - Amber: `Low Stock: 6 Box` (`<= lowStockThreshold` and `> 0`)
      - Red: `Out of Stock: 0 Box`
  - **Bottom / Action Row (`WL-04` Dual Inventory Actions)**:
    - Two side-by-side explicit buttons:
      1. **`+ Add to Inventory`** (Green outline/fill)
      2. **`- Sell / Remove`** (Amber/Red outline/fill; disabled visually with tooltip if `currentStock == 0`)
    - Once a product is in the active cart, the card highlights the active cart quantity with an inline **`-  [Qty]  +`** stepper AND tapping `[Qty]` opens a **Custom Quantity Dialog** (`1..99999`) for instant bulk input (e.g., typing `50`).

---

### 3.5 Screen 5: Single-Mode Cart & Checkout (`WL-05`, `WL-06`)
- **Purpose**: Enforce Single-Mode Cart Invariant, capture mandatory Bill & Challan documentation, and execute ACID checkout.
- **Single-Mode Cart Invariant (`WL-05`)**:
  - **Cross-Mode Guard**: If Cart holds `ADD (+)` items and user taps `- Sell` on any product (or vice versa), an alert dialog blocks mixing:
    - Title: `"Switch Cart Mode?"`
    - Body: `"Your cart currently has 2 item(s) in Add to Inventory (+) mode. Mixed Add and Sell transactions are not allowed. Clear current cart and switch to Sell / Check Out (-)?"`
    - Actions: **`Keep Current Cart`** (Cancel) | **`Clear & Switch Mode`** (Destructive confirm).
  - **Cart-Level Mode Selector**: At the top of the Cart Screen, a prominent two-segment toggle displays:
    - **`+ Add to Inventory (Inward)`** | **`- Sell / Check Out (Outward)`**
    - Applies uniformly to **all** items in the cart.
    - If switching from `ADD (+)` to `SELL (-)` on the Cart screen:
      - Confirms uniform mode switch for all cart items.
      - Checks if any cart item exceeds `availableStock` (highlighting out-of-stock/excess items so operator can adjust before submitting).
- **Cart Items List**:
  - Each line item shows Product Name, Size/Unit, Current Stock, Quantity stepper + tap-to-edit custom qty, and Remove (`X`) button.
  - Summary badge: `"Mode: ADD (+)"` or `"Mode: SELL (-)"` • `"X Products • Y Total Units"`.
- **Checkout Documentation Section (`WL-06`) — Directly Above Finish Button**:
  - **Bill Number** *(Required)*: Outlined text field (`"Enter Bill / Invoice No. (e.g., BILL-2026-0412)"`). Inline validation error if blank on submit attempt.
  - **Challan Number** *(Required)*: Outlined text field (`"Enter Challan / Delivery Note No. (e.g., CH-2026-0198)"`). Inline validation error if blank on submit attempt.
  - **Comment** *(Optional)*: Multi-line text box (`"Optional remarks, party name, or vehicle no."`, max 500 chars).
- **Primary Finish CTA**:
  - Green button **`Finish & Add Stock (+)`** (in `ADD` mode) or Red/Amber button **`Finish & Sell Stock (-)`** (in `SELL` mode).
  - Shows loading spinner during `POST /api/v1/transactions` to prevent duplicate taps.
  - On HTTP `201`: Clears cart, displays **Transaction Confirmation Sheet** with generated `transactionCode` (e.g., `TXN-20261202-0004`), Bill/Challan summary, and updated stock balances.
  - On HTTP `409 Conflict` (`INSUFFICIENT_STOCK`): Displays prominent red error banner identifying the exact product, requested quantity, and latest server available quantity, and refreshes catalog stock automatically.

---

### 3.6 Screen 6: Transaction Ledger & Audit Screen (`WL-07`)
- **Purpose**: Provide transparent historical visibility of every inward and outward stock movement.
- **Controls**:
  - Search bar (`Bill Number`, `Challan Number`, or `Transaction Code`).
  - Filter chips: `All`, `Added (+)`, `Sold (-)`.
- **Ledger Card**:
  - Header: `TXN-20261202-0004` | Badge: `+ ADD` (Green) or `- SELL` (Red) | Formatted IST timestamp.
  - Doc row: `Bill: BILL-2026-0412` | `Challan: CH-2026-0198`.
  - Comment (if provided) & Operator Username (`by operator1`).
  - Expandable Line Items: e.g., `Mangalam 6013 (3.15mm) × 20 Box — Stock: 45 → 65`.

---

### 3.7 Tier Distribution: Firebase Hosting APK Download Portal (`WL-08`)
- **Purpose**: Publicly accessible static web portal hosted on Firebase Spark Free Tier (`hosting/index.html`) allowing testers, warehouse managers, and QA reviewers to:
  - Download the latest verified Android debug APK (`hosting/downloads/weldstock-inventory-debug.apk`).
  - View version number, build timestamp, checksum/size, seeded test credentials (`operator1` / `WeldStock@2026`, `admin` / `WeldAdmin@2026`), and live Render API health check status badge (`GET /api/v1/health`).

---

## 4. Non-Functional Requirements

| Category | Requirement | Target / Constraint |
| :--- | :--- | :--- |
| **Performance** | Warm API response time (categories, products, login) | `< 500 ms` p95 |
| **Cold-Start Tolerance** | Render Free Tier spin-up after idle | Android HTTP timeout `60s`, auto `/health` pre-warm on launch |
| **Media Efficiency** | Uploaded product image footprint | Client compressed JPEG `<= 1024px`, `< 500 KB`; server max `2 MB` |
| **Concurrency & ACID** | Simultaneous stock deductions on same product | Zero negative stock; strict `FOR UPDATE` lock + HTTP `409` |
| **Security** | Transport & Credential storage | HTTPS only in cloud, BCrypt passwords, HS256 JWT (`24h` expiry), no secrets in client APK |
| **Compatibility** | Android OS Support | `minSdk 26` (Android 8.0) through `targetSdk 35` |
| **Cost Constraint** | Monthly cloud billing | `$0.00 / month` (Render Free Docker, Neon Free PostgreSQL, Firebase Spark) |
