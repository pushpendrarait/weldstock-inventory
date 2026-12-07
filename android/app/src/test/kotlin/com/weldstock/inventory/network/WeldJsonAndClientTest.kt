package com.weldstock.inventory.network

import com.weldstock.inventory.model.CartMode
import org.junit.Assert.*
import org.junit.Test

class WeldJsonAndClientTest {

    @Test
    fun testNormalizeBaseUrlStripsSlashesAndApiV1() {
        assertEquals(
            "https://weldstock-backend.onrender.com",
            WeldApiClient.normalizeBaseUrl("https://weldstock-backend.onrender.com/")
        )
        assertEquals(
            "https://weldstock-backend.onrender.com",
            WeldApiClient.normalizeBaseUrl("  https://weldstock-backend.onrender.com/api/v1/  ")
        )
        assertEquals(
            "http://10.0.2.2:8080",
            WeldApiClient.normalizeBaseUrl("http://10.0.2.2:8080/API/V1")
        )
        assertEquals("", WeldApiClient.normalizeBaseUrl("   "))
    }

    @Test
    fun testParseHealthWrappedApiResponse() {
        val json = """
            {
              "success": true,
              "message": "WeldStock API healthy",
              "data": {
                "status": "UP",
                "service": "weldstock-inventory-api",
                "database": "Neon PostgreSQL",
                "dbConnected": true,
                "depotsCount": 3,
                "categoriesCount": 6,
                "productsCount": 19,
                "transactionsCount": 0
              }
            }
        """.trimIndent()

        val client = WeldApiClient()
        val health = client.parseHealthJson(json, WeldApiClient.RENDER_PROD_URL, 118L)

        assertTrue(health.isOnline)
        assertEquals("UP", health.status)
        assertEquals("Neon PostgreSQL", health.database)
        assertTrue(health.dbConnected)
        assertEquals(3L, health.depotsCount)
        assertEquals(6L, health.categoriesCount)
        assertEquals(19L, health.productsCount)
        assertEquals(0L, health.transactionsCount)
        assertEquals(118L, health.latencyMs)
    }

    @Test
    fun testParseAuthResponseAndClearAuth() {
        val authJson = """
            {
              "success": true,
              "message": "Login successful",
              "data": {
                "token": "eyJhbGciOiJIUzI1NiJ9.weldstock.token",
                "user": {
                  "uid": "usr_operator_01",
                  "username": "operator1",
                  "fullName": "Ramesh Kumar",
                  "businessName": "WeldStock Industrial Depot",
                  "role": "ROLE_OPERATOR"
                }
              }
            }
        """.trimIndent()

        val client = WeldApiClient()
        val result = client.parseAndStoreAuth(authJson)

        assertEquals("eyJhbGciOiJIUzI1NiJ9.weldstock.token", result.token)
        assertEquals("eyJhbGciOiJIUzI1NiJ9.weldstock.token", client.authToken)
        assertEquals("usr_operator_01", client.activeUserId)
        assertEquals("operator1", result.user.username)
        assertEquals("Ramesh Kumar", result.user.fullName)
        assertEquals("WeldStock Industrial Depot", result.user.businessName)
        assertFalse(result.user.isAdmin)

        client.clearAuth()
        assertNull(client.authToken)
        assertNull(client.activeUserId)
    }

    @Test
    fun testParseCategoryAndProductPayloads() {
        val client = WeldApiClient()

        val cat = client.parseCategory(
            WeldJson.parseObject(
                """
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
                """.trimIndent()
            )
        )
        assertEquals("cat_electrodes", cat.categoryId)
        assertEquals("Welding Electrodes", cat.name)
        assertEquals("#0C831F", cat.accentColorHex)
        assertEquals(4, cat.productCount)
        assertEquals(410.0, cat.totalUnits, 1e-6)

        val prod = client.parseProduct(
            WeldJson.parseObject(
                """
                {
                  "productId": "prod_elec_mangalam_6013",
                  "categoryId": "cat_electrodes",
                  "categoryName": "Welding Electrodes",
                  "name": "Mangalam 6013",
                  "sku": "MNG-6013-315",
                  "brand": "Mangalam",
                  "sizeSpec": "3.15mm x 350mm",
                  "unit": "Boxes",
                  "stockQuantity": 139.62,
                  "totalGlobalStock": 164.62,
                  "depotId": "depot_thane_main",
                  "depotName": "Thane Main Depot",
                  "minStockAlert": 20,
                  "hasImage": true,
                  "imageUrl": "/api/v1/products/prod_elec_mangalam_6013/image",
                  "updatedAt": 1764652800000
                }
                """.trimIndent()
            )
        )
        assertEquals("prod_elec_mangalam_6013", prod.productId)
        assertEquals("Mangalam 6013", prod.name)
        assertEquals(139.62, prod.stockQuantity, 1e-6)
        assertEquals(164.62, prod.totalGlobalStock, 1e-6)
        assertEquals("depot_thane_main", prod.depotId)
        assertEquals("Thane Main Depot", prod.depotName)
        assertTrue(prod.hasImage)
        assertFalse(prod.isOutOfStock)

        val depot = client.parseDepot(
            WeldJson.parseObject(
                """
                {
                  "depotId": "depot_thane_main",
                  "name": "Thane Main Depot",
                  "code": "THN-01",
                  "location": "Wagle Estate, Thane",
                  "defaultDepot": true,
                  "displayOrder": 1,
                  "productCount": 19,
                  "totalStock": 0,
                  "lowStockCount": 19
                }
                """.trimIndent()
            )
        )
        assertEquals("depot_thane_main", depot.depotId)
        assertEquals("Thane Main Depot", depot.name)
        assertEquals("THN-01", depot.code)
        assertTrue(depot.defaultDepot)
        assertEquals(0.0, depot.totalStock, 1e-6)
    }

    @Test
    fun testParseTransactionRecordAndInsufficientStockError() {
        val client = WeldApiClient()

        val txn = client.parseTransaction(
            WeldJson.parseObject(
                """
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
                      "productId": "prod_elec_mangalam_6013",
                      "productName": "Mangalam 6013",
                      "unit": "Boxes",
                      "quantity": 15,
                      "stockBefore": 120,
                      "stockAfter": 105
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        assertEquals("TXN-20261202-0001", txn.txnCode)
        assertEquals(CartMode.SELL, txn.txnType)
        assertEquals("depot_thane_main", txn.depotId)
        assertEquals("Thane Main Depot", txn.depotName)
        assertEquals("INV-2026-0412", txn.billNumber)
        assertEquals("CH-2026-0198", txn.challanNumber)
        assertEquals("Dispatched to Bharat Steel", txn.comment)
        assertEquals(1, txn.items.size)
        assertEquals(120.0, txn.items.first().stockBefore, 1e-6)
        assertEquals(105.0, txn.items.first().stockAfter, 1e-6)

        val errorJson = """
            {
              "success": false,
              "status": 409,
              "code": "INSUFFICIENT_STOCK",
              "message": "Insufficient stock for Mangalam 6013: requested 150, available 120",
              "details": {
                "productId": "prod_elec_mangalam_6013",
                "productName": "Mangalam 6013",
                "requestedQty": 150,
                "availableQty": 120
              }
            }
        """.trimIndent()

        val apiEx = client.parseApiError(409, errorJson)
        assertTrue(apiEx.isInsufficientStock)
        assertEquals("INSUFFICIENT_STOCK", apiEx.errorCode)
        assertEquals("prod_elec_mangalam_6013", apiEx.productId)
        assertEquals(150.0, apiEx.requestedQty!!, 1e-6)
        assertEquals(120.0, apiEx.availableQty!!, 1e-6)
    }

    @Test
    fun testFirebaseModeDefaultsAndFirestoreValueCodec() {
        val defaultClient = WeldApiClient()
        assertEquals(WeldApiClient.FIREBASE_SPARK_URL, defaultClient.baseUrl)
        assertTrue(defaultClient.isFirebaseMode)

        val renderClient = WeldApiClient(WeldApiClient.RENDER_PROD_URL)
        assertFalse(renderClient.isFirebaseMode)

        assertEquals("admin@weldstock.app", FirestoreRestClient.usernameToEmail(" Admin "))
        assertEquals("user@custom.in", FirestoreRestClient.usernameToEmail("User@Custom.in"))
        assertEquals("operator1", FirestoreRestClient.emailToUsername("operator1@weldstock.app"))

        val payload = mapOf(
            "name" to "Mangalam 6013",
            "stockQuantity" to 25,
            "active" to true,
            "comment" to null,
            "items" to listOf(
                mapOf("productId" to "prod_1", "quantity" to 5)
            )
        )
        val encodedJson = WeldJson.encode(mapOf("fields" to FirestoreRestClient.encodeFsFields(payload)))
        val parsedRoot = WeldJson.parseObject(encodedJson)
        val decodedDoc = FirestoreRestClient.decodeFsDocument(
            mapOf(
                "name" to "projects/weldstock-pushp/databases/(default)/documents/transactions/txn_1",
                "fields" to parsedRoot["fields"],
                "updateTime" to "2026-12-07T06:00:00Z"
            )
        )

        assertEquals("txn_1", decodedDoc.docId)
        assertEquals("Mangalam 6013", decodedDoc.fields["name"])
        assertEquals(25L, decodedDoc.fields["stockQuantity"])
        assertEquals(true, decodedDoc.fields["active"])
        assertNull(decodedDoc.fields["comment"])

        @Suppress("UNCHECKED_CAST")
        val items = decodedDoc.fields["items"] as List<Map<String, Any?>>
        assertEquals(1, items.size)
        assertEquals("prod_1", items.first()["productId"])
        assertEquals(5L, items.first()["quantity"])
    }
}
