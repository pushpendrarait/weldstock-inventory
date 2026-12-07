import XCTest
@testable import WeldStockInventory

final class WeldStockTests: XCTestCase {

    private func sampleProduct(
        id: String = "prod_elec_mangalam_6013",
        name: String = "Mangalam 6013",
        stock: Double = 120.0
    ) -> Product {
        Product(
            productId: id,
            categoryId: "cat_electrodes",
            categoryName: "Welding Electrodes",
            name: name,
            sku: "MNG-6013-315",
            brand: "Mangalam",
            sizeSpec: "3.15mm x 350mm",
            unit: "Boxes",
            stockQuantity: stock,
            minStockAlert: 20
        )
    }

    // MARK: - WeldApiClient URL Normalization & JSON Decoding

    func testNormalizeBaseUrlStripsSlashesAndApiV1() {
        XCTAssertEqual(
            WeldApiClient.normalizeBaseUrl("https://weldstock-backend.onrender.com/"),
            "https://weldstock-backend.onrender.com"
        )
        XCTAssertEqual(
            WeldApiClient.normalizeBaseUrl("  https://weldstock-backend.onrender.com/api/v1/  "),
            "https://weldstock-backend.onrender.com"
        )
        XCTAssertEqual(
            WeldApiClient.normalizeBaseUrl("http://localhost:8080/API/V1"),
            "http://localhost:8080"
        )
        XCTAssertEqual(WeldApiClient.normalizeBaseUrl("   "), "")
        XCTAssertEqual(WeldApiClient.normalizeBaseUrl(nil), "")
    }

    func testDecodeHealthWrappedApiResponse() throws {
        let json = """
        {
          "success": true,
          "message": "WeldStock Backend is healthy and operational",
          "data": {
            "status": "UP",
            "service": "weldstock-backend",
            "hosting": "Render",
            "runtime": "Java 21 LTS + Spring Boot 3.2.3",
            "database": "Neon PostgreSQL",
            "dbConnected": true,
            "depotsCount": 3,
            "categoriesCount": 6,
            "productsCount": 19,
            "transactionsCount": 4,
            "timestamp": 1764652800000
          }
        }
        """

        let client = WeldApiClient()
        let health = try client.parseHealthData(Data(json.utf8), url: WeldApiClient.renderProdUrl, latencyMs: 118)

        XCTAssertTrue(health.isOnline)
        XCTAssertEqual(health.status, "UP")
        XCTAssertEqual(health.service, "weldstock-backend")
        XCTAssertEqual(health.database, "Neon PostgreSQL")
        XCTAssertTrue(health.dbConnected)
        XCTAssertEqual(health.depotsCount, 3)
        XCTAssertEqual(health.categoriesCount, 6)
        XCTAssertEqual(health.productsCount, 19)
        XCTAssertEqual(health.transactionsCount, 4)
        XCTAssertEqual(health.latencyMs, 118)
    }

    func testDecodeAuthResponseAndClearAuth() throws {
        let authJson = """
        {
          "success": true,
          "message": "Login successful",
          "data": {
            "token": "eyJhbGciOiJIUzI1NiJ9.weldstock.token",
            "tokenType": "Bearer",
            "expiresInSeconds": 86400,
            "user": {
              "uid": "usr_admin_01",
              "username": "admin",
              "fullName": "Rajesh Sharma",
              "businessName": "WeldStock Industrial Depot",
              "role": "ROLE_ADMIN"
            }
          }
        }
        """

        let client = WeldApiClient()
        let auth = try client.parseAndStoreAuth(from: Data(authJson.utf8))

        XCTAssertEqual(auth.token, "eyJhbGciOiJIUzI1NiJ9.weldstock.token")
        XCTAssertEqual(client.authToken, "eyJhbGciOiJIUzI1NiJ9.weldstock.token")
        XCTAssertEqual(client.activeUserId, "usr_admin_01")
        XCTAssertEqual(auth.user.username, "admin")
        XCTAssertEqual(auth.user.fullName, "Rajesh Sharma")
        XCTAssertTrue(auth.user.isAdmin)

        client.clearAuth()
        XCTAssertNil(client.authToken)
        XCTAssertNil(client.activeUserId)
    }

    func testDecodeCategoryProductAndDepotPayloads() throws {
        let client = WeldApiClient()

        let categoryJson = """
        {
          "categoryId": "cat_electrodes",
          "name": "Welding Electrodes",
          "description": "MS 6013 & 7018 electrodes",
          "iconKey": "electrode",
          "accentColorHex": "#0C831F",
          "displayOrder": 1,
          "productCount": 4,
          "lowStockCount": 1,
          "totalStock": 410
        }
        """
        let category = try client.parseCategory(from: Data(categoryJson.utf8))
        XCTAssertEqual(category.categoryId, "cat_electrodes")
        XCTAssertEqual(category.name, "Welding Electrodes")
        XCTAssertEqual(category.accentColorHex, "#0C831F")
        XCTAssertEqual(category.productCount, 4)
        XCTAssertEqual(category.totalStock, 410)

        let productJson = """
        {
          "productId": "prod_elec_mangalam_6013",
          "categoryId": "cat_electrodes",
          "categoryName": "Welding Electrodes",
          "name": "Mangalam 6013",
          "sku": "MNG-6013-315",
          "brand": "Mangalam",
          "sizeSpec": "3.15mm x 350mm",
          "unit": "Boxes",
          "stockQuantity": 0,
          "totalGlobalStock": 25,
          "depotId": "depot_thane_main",
          "depotName": "Thane Main Depot",
          "minStockAlert": 20,
          "hasImage": true,
          "imageUrl": "/api/v1/products/prod_elec_mangalam_6013/image",
          "updatedAt": 1764652800000
        }
        """
        let product = try client.parseProduct(from: Data(productJson.utf8))
        XCTAssertEqual(product.productId, "prod_elec_mangalam_6013")
        XCTAssertEqual(product.name, "Mangalam 6013")
        XCTAssertEqual(product.stockQuantity, 0)
        XCTAssertEqual(product.totalGlobalStock, 25)
        XCTAssertEqual(product.depotId, "depot_thane_main")
        XCTAssertEqual(product.depotName, "Thane Main Depot")
        XCTAssertTrue(product.hasImage)
        XCTAssertTrue(product.isOutOfStock)
        XCTAssertTrue(product.isLowStock)
        XCTAssertEqual(product.updatedAt, 1764652800000)

        let isoProductJson = """
        {
          "productId": "prod_iso_1",
          "categoryId": "cat_electrodes",
          "name": "ESAB Ferrods E6013",
          "unit": "Boxes",
          "stockQuantity": 30,
          "minStockAlert": 10,
          "updatedAt": "2026-12-02T10:15:30Z"
        }
        """
        let isoProduct = try client.parseProduct(from: Data(isoProductJson.utf8))
        XCTAssertGreaterThan(isoProduct.updatedAt, 0)
        XCTAssertFalse(isoProduct.isOutOfStock)
        XCTAssertFalse(isoProduct.isLowStock)

        let depotJson = """
        {
          "depotId": "depot_thane_main",
          "name": "Thane Main Depot",
          "code": "THN-01",
          "location": "Wagle Estate, Thane",
          "defaultDepot": true,
          "displayOrder": 1,
          "productCount": 19,
          "totalStock": 140,
          "lowStockCount": 3
        }
        """
        let depot = try client.parseDepot(from: Data(depotJson.utf8))
        XCTAssertEqual(depot.depotId, "depot_thane_main")
        XCTAssertEqual(depot.name, "Thane Main Depot")
        XCTAssertEqual(depot.code, "THN-01")
        XCTAssertTrue(depot.defaultDepot)
        XCTAssertEqual(depot.productCount, 19)
        XCTAssertEqual(depot.totalStock, 140)
    }

    func testDecodeTransactionRecordAndInsufficientStockError() throws {
        let client = WeldApiClient()

        let txnJson = """
        {
          "txnId": "txn_20261202_01",
          "transactionCode": "TXN-20261202-0001",
          "txnType": "SELL",
          "depotId": "depot_thane_main",
          "depotName": "Thane Main Depot",
          "billNumber": "INV-2026-0412",
          "challanNumber": "CH-2026-0198",
          "comment": "Dispatched to Bharat Steel",
          "totalItems": 1,
          "totalUnits": 15,
          "createdByUsername": "operator1",
          "createdAt": 1764652800000,
          "items": [
            {
              "itemId": "txni_01",
              "productId": "prod_elec_mangalam_6013",
              "productName": "Mangalam 6013",
              "unit": "Boxes",
              "quantity": 15,
              "stockBefore": 120,
              "stockAfter": 105
            }
          ]
        }
        """
        let txn = try client.parseTransaction(from: Data(txnJson.utf8))
        XCTAssertEqual(txn.txnCode, "TXN-20261202-0001")
        XCTAssertEqual(txn.txnType, .sell)
        XCTAssertEqual(txn.depotId, "depot_thane_main")
        XCTAssertEqual(txn.depotName, "Thane Main Depot")
        XCTAssertEqual(txn.billNumber, "INV-2026-0412")
        XCTAssertEqual(txn.challanNumber, "CH-2026-0198")
        XCTAssertEqual(txn.comment, "Dispatched to Bharat Steel")
        XCTAssertEqual(txn.items.count, 1)
        XCTAssertEqual(txn.items.first?.stockBefore, 120)
        XCTAssertEqual(txn.items.first?.stockAfter, 105)

        // Spring Boot ApiResponse places insufficient stock details under "data"
        let spring409Json = """
        {
          "success": false,
          "code": "INSUFFICIENT_STOCK",
          "message": "Insufficient stock for Mangalam 6013 in Thane Main Depot: requested 150, available 120",
          "data": {
            "productId": "prod_elec_mangalam_6013",
            "productName": "Mangalam 6013",
            "requestedQty": 150,
            "availableQty": 120
          }
        }
        """
        let springErr = client.parseApiError(statusCode: 409, data: Data(spring409Json.utf8))
        XCTAssertTrue(springErr.isInsufficientStock)
        XCTAssertEqual(springErr.errorCode, "INSUFFICIENT_STOCK")
        XCTAssertEqual(springErr.productId, "prod_elec_mangalam_6013")
        XCTAssertEqual(springErr.productName, "Mangalam 6013")
        XCTAssertEqual(springErr.requestedQty, 150)
        XCTAssertEqual(springErr.availableQty, 120)

        // Also validate "details" payload shape
        let details409Json = """
        {
          "success": false,
          "code": "INSUFFICIENT_STOCK",
          "message": "Insufficient stock",
          "details": {
            "productId": "prod_1",
            "productName": "ESAB",
            "requestedQty": 20,
            "availableQty": 5
          }
        }
        """
        let detailsErr = client.parseApiError(statusCode: 409, data: Data(details409Json.utf8))
        XCTAssertTrue(detailsErr.isInsufficientStock)
        XCTAssertEqual(detailsErr.requestedQty, 20)
        XCTAssertEqual(detailsErr.availableQty, 5)
    }

    // MARK: - CartManager Single-Mode Invariant & Stock Validation

    func testAddAndIncrementMaintainsSingleMode() {
        let manager = CartManager()
        let mangalam = sampleProduct()
        let esab = sampleProduct(id: "prod_esab_6013", name: "ESAB Ferrods E6013", stock: 95)

        let first = manager.addOrIncrement(product: mangalam, targetMode: .add, delta: 1)
        XCTAssertEqual(first, .updated(mode: .add, newQuantity: 1))
        XCTAssertEqual(manager.state.mode, .add)
        XCTAssertEqual(manager.state.quantityFor(mangalam.productId), 1)

        let second = manager.addOrIncrement(product: mangalam, targetMode: .add, delta: 4)
        XCTAssertEqual(second, .updated(mode: .add, newQuantity: 5))

        manager.setExactQuantity(product: esab, targetMode: .add, exactQuantity: 50)
        XCTAssertEqual(manager.state.distinctItemCount, 2)
        XCTAssertEqual(manager.state.totalUnits, 55)
        XCTAssertEqual(manager.state.mode, .add)
    }

    func testCrossModeAttemptTriggersConflictAndProtectsExistingCart() {
        let manager = CartManager()
        let mangalam = sampleProduct(stock: 40)
        let esab = sampleProduct(id: "prod_esab_6013", name: "ESAB Ferrods E6013", stock: 25)

        manager.addOrIncrement(product: mangalam, targetMode: .add, delta: 10)
        let conflict = manager.addOrIncrement(product: esab, targetMode: .sell, delta: 3)

        guard case let .modeConflict(currentMode, targetMode, pending) = conflict else {
            XCTFail("Expected .modeConflict when mixing ADD and SELL")
            return
        }
        XCTAssertEqual(currentMode, .add)
        XCTAssertEqual(targetMode, .sell)
        XCTAssertEqual(pending.product.productId, esab.productId)

        // Existing cart remains untouched until user confirms switch
        XCTAssertEqual(manager.state.distinctItemCount, 1)
        XCTAssertEqual(manager.state.quantityFor(mangalam.productId), 10)
        XCTAssertNotNil(manager.state.pendingSwitch)

        // Dismiss preserves ADD cart
        manager.dismissPendingSwitch()
        XCTAssertNil(manager.state.pendingSwitch)
        XCTAssertEqual(manager.state.mode, .add)
        XCTAssertEqual(manager.state.quantityFor(mangalam.productId), 10)

        // Trigger again and confirm switch & clear
        manager.addOrIncrement(product: esab, targetMode: .sell, delta: 3)
        let switched = manager.confirmClearAndSwitch()
        XCTAssertEqual(switched.mode, .sell)
        XCTAssertEqual(switched.distinctItemCount, 1)
        XCTAssertEqual(switched.quantityFor(mangalam.productId), 0)
        XCTAssertEqual(switched.quantityFor(esab.productId), 3)
        XCTAssertNil(switched.pendingSwitch)
    }

    func testUniformCartModeSwitchDetectsSellStockViolations() {
        let manager = CartManager()
        let lowStockRod = sampleProduct(id: "prod_low", name: "D&H 308L", stock: 8)
        let highStockRod = sampleProduct(id: "prod_high", name: "Mangalam 6013", stock: 100)

        manager.setExactQuantity(product: lowStockRod, targetMode: .add, exactQuantity: 15)
        manager.setExactQuantity(product: highStockRod, targetMode: .add, exactQuantity: 10)

        let violations = manager.switchModeUniformly(.sell)
        XCTAssertEqual(manager.state.mode, .sell)
        XCTAssertEqual(violations.count, 1)
        XCTAssertEqual(violations.first?.product.productId, "prod_low")

        manager.updateItemQuantity(productId: "prod_low", newQuantity: 5)
        XCTAssertTrue(manager.findStockViolations().isEmpty)
    }

    func testRemovingAllItemsResetsModeAndRefreshUpdatesStock() {
        let manager = CartManager()
        let mangalam = sampleProduct(stock: 50)

        manager.addOrIncrement(product: mangalam, targetMode: .sell, delta: 10)
        XCTAssertEqual(manager.state.mode, .sell)

        let updated = sampleProduct(stock: 12)
        manager.refreshProducts([updated])
        XCTAssertEqual(manager.state.item(for: mangalam.productId)?.product.stockQuantity, 12)
        XCTAssertTrue(manager.findStockViolations().isEmpty)

        manager.updateItemQuantity(productId: mangalam.productId, newQuantity: 0)
        XCTAssertTrue(manager.state.isEmpty)
        XCTAssertNil(manager.state.mode)
    }

    func testFirebaseModeDefaultsAndFirestoreCodecRoundTrip() throws {
        let defaultClient = WeldApiClient()
        XCTAssertEqual(defaultClient.baseUrl, WeldApiClient.firebaseSparkUrl)
        XCTAssertTrue(defaultClient.isFirebaseMode)

        let renderClient = WeldApiClient(baseUrl: WeldApiClient.renderProdUrl)
        XCTAssertFalse(renderClient.isFirebaseMode)

        XCTAssertEqual(FirestoreRestClient.usernameToEmail(" Admin "), "admin@weldstock.app")
        XCTAssertEqual(FirestoreRestClient.usernameToEmail("User@Custom.in"), "user@custom.in")
        XCTAssertEqual(FirestoreRestClient.emailToUsername("devendra@weldstock.app"), "devendra")

        let encoded = FirestoreField.encodeFields([
            "name": .string("HIGH-TIDE E 6013 3.15MM"),
            "accountId": .string("acct_salasar_enterprises"),
            "stockQuantity": .num(139.62),
            "active": .bool(true),
            "comment": .null,
            "items": .array([
                .map([
                    "productId": .string("prod_1"),
                    "quantity": .num(5.5)
                ])
            ])
        ])
        let jsonData = try JSONSerialization.data(withJSONObject: [
            "name": "projects/weldstock-pushp/databases/(default)/documents/transactions/txn_1",
            "fields": encoded,
            "updateTime": "2026-12-07T06:00:00Z"
        ])
        let parsedObj = try XCTUnwrap(JSONSerialization.jsonObject(with: jsonData) as? [String: Any])
        let decoded = FirestoreValue.decodeDocument(parsedObj)

        XCTAssertEqual(decoded.docId, "txn_1")
        XCTAssertEqual(decoded.fields["name"]?.stringValue, "HIGH-TIDE E 6013 3.15MM")
        XCTAssertEqual(decoded.fields["accountId"]?.stringValue, "acct_salasar_enterprises")
        XCTAssertEqual(decoded.fields["stockQuantity"]?.doubleValue ?? 0.0, 139.62, accuracy: 1e-6)
        XCTAssertEqual(decoded.fields["active"]?.boolValue, true)
        XCTAssertEqual(decoded.fields["comment"], .null)
        XCTAssertEqual(decoded.fields["items"]?.arrayValue?.first?.mapValue?["productId"]?.stringValue, "prod_1")
        XCTAssertEqual(decoded.fields["items"]?.arrayValue?.first?.mapValue?["quantity"]?.doubleValue ?? 0.0, 5.5, accuracy: 1e-6)
    }

    func testDecimalQuantitiesAndFormatQty() {
        let manager = CartManager()
        let highTide = sampleProduct(id: "prod_hightide", name: "HIGH-TIDE E 6013 3.15MM", stock: 139.62)
        manager.setExactQuantity(product: highTide, targetMode: .sell, exactQuantity: 9.62)
        XCTAssertEqual(manager.state.totalUnits, 9.62, accuracy: 1e-6)
        XCTAssertTrue(manager.findStockViolations().isEmpty)
        XCTAssertEqual(formatQty(139.62), "139.62")
        XCTAssertEqual(formatQty(30975.0), "30975")
    }
}
