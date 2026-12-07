package com.weldstock.inventory.network

import com.weldstock.inventory.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import java.util.UUID

class WeldApiClient(
    baseUrl: String = FIREBASE_SPARK_URL
) {
    var baseUrl: String = normalizeBaseUrl(baseUrl).ifEmpty { FIREBASE_SPARK_URL }
        set(value) {
            val norm = normalizeBaseUrl(value)
            if (norm.isNotEmpty()) {
                field = norm
            }
        }

    val isFirebaseMode: Boolean
        get() = baseUrl.startsWith("firebase://", ignoreCase = true)

    internal val firestoreClient = FirestoreRestClient()

    var authToken: String? = null
        set(value) {
            field = value
            firestoreClient.authToken = value
        }

    var activeUserId: String? = null
        set(value) {
            field = value
            firestoreClient.activeUserId = value
        }

    var onSessionUpdated: ((UserProfile) -> Unit)? = null
        set(value) {
            field = value
            firestoreClient.onSessionUpdated = value
        }

    fun restoreSession(user: UserProfile) {
        authToken = user.jwtToken
        activeUserId = user.uid
        firestoreClient.restoreSession(user)
    }

    companion object {
        const val FIREBASE_SPARK_URL = "firebase://weldstock-pushp"
        const val RENDER_PROD_URL = "https://weldstock-backend.onrender.com"
        const val EMULATOR_LOCAL_URL = "http://10.0.2.2:8080"
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 60_000

        /**
         * Strips trailing slashes and trailing `/api/v1` segment so callers can store
         * either root origin or `/api/v1`-suffixed URLs without creating duplicate paths.
         */
        fun normalizeBaseUrl(url: String?): String {
            if (url == null) return ""
            var cleaned = url.trim()
            if (cleaned.isEmpty()) return ""
            while (cleaned.endsWith("/")) {
                cleaned = cleaned.dropLast(1)
            }
            if (cleaned.lowercase().endsWith("/api/v1")) {
                cleaned = cleaned.dropLast("/api/v1".length)
            }
            while (cleaned.endsWith("/")) {
                cleaned = cleaned.dropLast(1)
            }
            return cleaned
        }
    }

    private fun buildUrl(path: String, baseOverride: String? = null): String {
        val root = normalizeBaseUrl(baseOverride ?: baseUrl)
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        return "$root$normalizedPath"
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    // =========================================================================
    // Health Endpoint
    // =========================================================================

    fun parseHealthJson(
        jsonStr: String,
        url: String = baseUrl,
        latencyMs: Long = 0L
    ): HealthStatus {
        val root = WeldJson.parseObject(jsonStr)
        val payload = root.obj("data") ?: root
        val isLocal = url.contains("10.0.2.2") || url.contains("localhost") || url.contains("127.0.0.1")

        val rawStatus = payload.str("status") ?: if (root.bool("success", true)) "UP" else "DOWN"
        val dbField = payload.str("database") ?: "Neon PostgreSQL"
        val dbConnected = payload.bool(
            "dbConnected",
            dbField.equals("UP", ignoreCase = true) || rawStatus.equals("UP", ignoreCase = true)
        )
        val isOnline = rawStatus.equals("UP", ignoreCase = true) || root.bool("success", false)

        return HealthStatus(
            status = rawStatus,
            service = payload.str("service") ?: "weldstock-inventory-api",
            hosting = payload.str("hosting") ?: if (isLocal) "Localhost Dev (8080)" else "Render",
            runtime = payload.str("runtime") ?: "Java 21 LTS + Spring Boot 3.2.3",
            database = dbField,
            dbConnected = dbConnected,
            depotsCount = payload.lng("depotsCount", 0L),
            categoriesCount = payload.lng("categoriesCount", 0L),
            productsCount = payload.lng("productsCount", 0L),
            transactionsCount = payload.lng("transactionsCount", 0L),
            latencyMs = latencyMs,
            url = normalizeBaseUrl(url),
            isOnline = isOnline,
            message = root.str("message"),
            timestampMs = parseTimestampMs(payload["timestamp"] ?: root["timestamp"])
        )
    }

    suspend fun checkHealth(customUrl: String? = null): HealthStatus? = withContext(Dispatchers.IO) {
        val targetBase = normalizeBaseUrl(customUrl ?: baseUrl)
        if (targetBase.isEmpty()) return@withContext null
        if (targetBase.startsWith("firebase://", ignoreCase = true)) {
            return@withContext firestoreClient.checkHealth()
        }

        val endpoint = buildUrl("/api/v1/health", targetBase)
        val startedAt = System.currentTimeMillis()
        try {
            val raw = httpRequest(endpoint, method = "GET")
            val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            parseHealthJson(raw, targetBase, latencyMs)
        } catch (_: Exception) {
            null
        }
    }

    // =========================================================================
    // Authentication APIs
    // =========================================================================

    suspend fun login(username: String, password: String): Result<AuthResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                val res = firestoreClient.login(username, password)
                authToken = res.token
                activeUserId = res.user.uid
                return@runCatching res
            }
            val body = WeldJson.encode(
                mapOf(
                    "username" to username.trim(),
                    "password" to password
                )
            )
            val raw = httpRequest(buildUrl("/api/v1/auth/login"), "POST", body)
            parseAndStoreAuth(raw)
        }
    }

    suspend fun register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ): Result<AuthResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                val res = firestoreClient.register(fullName, businessName, username, password)
                authToken = res.token
                activeUserId = res.user.uid
                return@runCatching res
            }
            val payload = linkedMapOf<String, Any?>(
                "username" to username.trim(),
                "password" to password,
                "fullName" to fullName.trim()
            )
            val cleanBiz = businessName?.trim()
            if (!cleanBiz.isNullOrEmpty()) {
                payload["businessName"] = cleanBiz
            }
            val raw = httpRequest(buildUrl("/api/v1/auth/register"), "POST", WeldJson.encode(payload))
            parseAndStoreAuth(raw)
        }
    }

    suspend fun fetchMe(): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.fetchMe()
            }
            val raw = httpRequest(buildUrl("/api/v1/auth/me"), "GET")
            val data = extractDataObject(raw)
            val userMap = data.obj("user") ?: data
            parseUserProfile(userMap, authToken)
        }
    }

    fun clearAuth() {
        authToken = null
        activeUserId = null
        firestoreClient.clearAuth()
    }

    // =========================================================================
    // Depots APIs
    // =========================================================================

    suspend fun fetchDepots(): Result<List<Depot>> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.fetchDepots()
            }
            val raw = httpRequest(buildUrl("/api/v1/depots"), "GET")
            val dataList = extractDataArray(raw)
            dataList.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { parseDepot(it) }
            }
        }
    }

    suspend fun createDepot(
        name: String,
        code: String? = null,
        location: String? = null
    ): Result<Depot> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.createDepot(name, code, location)
            }
            val payload = linkedMapOf<String, Any?>(
                "name" to name.trim()
            )
            code?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["code"] = it }
            location?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["location"] = it }
            val raw = httpRequest(buildUrl("/api/v1/depots"), "POST", WeldJson.encode(payload))
            parseDepot(extractDataObject(raw))
        }
    }

    // =========================================================================
    // Categories & Products APIs (Depot-Scoped + Admin CRUD)
    // =========================================================================

    suspend fun fetchCategories(
        query: String? = null,
        depotId: String? = null
    ): Result<List<Category>> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.fetchCategories(query, depotId)
            }
            val params = mutableListOf<String>()
            if (!query.isNullOrBlank()) params.add("q=${encodeQuery(query.trim())}")
            if (!depotId.isNullOrBlank()) params.add("depotId=${encodeQuery(depotId.trim())}")
            val qs = if (params.isNotEmpty()) "?${params.joinToString("&")}" else ""
            val raw = httpRequest(buildUrl("/api/v1/categories$qs"), "GET")
            val dataList = extractDataArray(raw)
            dataList.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { parseCategory(it) }
            }
        }
    }

    suspend fun createCategory(
        name: String,
        description: String? = null,
        iconKey: String = "electrode",
        accentColorHex: String = "#0C831F"
    ): Result<Category> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.createCategory(name, description, iconKey, accentColorHex)
            }
            val payload = linkedMapOf<String, Any?>(
                "name" to name.trim(),
                "iconKey" to iconKey,
                "accentColorHex" to accentColorHex
            )
            val cleanDesc = description?.trim()
            if (!cleanDesc.isNullOrEmpty()) {
                payload["description"] = cleanDesc
            }
            val raw = httpRequest(buildUrl("/api/v1/categories"), "POST", WeldJson.encode(payload))
            val data = extractDataObject(raw)
            parseCategory(data)
        }
    }

    suspend fun fetchProducts(
        categoryId: String? = null,
        query: String? = null,
        lowStockOnly: Boolean = false,
        depotId: String? = null
    ): Result<List<Product>> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.fetchProducts(categoryId, query, lowStockOnly, depotId)
            }
            val params = mutableListOf<String>()
            if (!categoryId.isNullOrBlank()) params.add("categoryId=${encodeQuery(categoryId)}")
            if (!query.isNullOrBlank()) params.add("q=${encodeQuery(query.trim())}")
            if (lowStockOnly) params.add("lowStockOnly=true")
            if (!depotId.isNullOrBlank()) params.add("depotId=${encodeQuery(depotId.trim())}")
            val qs = if (params.isNotEmpty()) "?${params.joinToString("&")}" else ""
            val raw = httpRequest(buildUrl("/api/v1/products$qs"), "GET")
            val dataList = extractDataArray(raw)
            dataList.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { parseProduct(it) }
            }
        }
    }

    suspend fun createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String? = null,
        sizeSpec: String? = null,
        sku: String? = null,
        unit: String = "Boxes",
        openingStock: Double = 0.0,
        minStockAlert: Double = 10.0,
        depotId: String? = null,
        imageBytes: ByteArray? = null,
        imageContentType: String = "image/jpeg"
    ): Result<Product> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.createProduct(
                    categoryId, newCategoryName, name, brand, sizeSpec, sku,
                    unit, openingStock, minStockAlert, depotId, imageBytes, imageContentType
                )
            }
            val payload = linkedMapOf<String, Any?>(
                "name" to name.trim(),
                "unit" to unit.trim().ifEmpty { "Boxes" },
                "openingStock" to roundQty(openingStock).coerceAtLeast(0.0),
                "minStockAlert" to roundQty(minStockAlert).coerceAtLeast(0.0)
            )
            if (!newCategoryName.isNullOrBlank()) {
                payload["newCategoryName"] = newCategoryName.trim()
            } else if (!categoryId.isNullOrBlank()) {
                payload["categoryId"] = categoryId
            }
            depotId?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["depotId"] = it }
            brand?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["brand"] = it }
            sizeSpec?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["sizeSpec"] = it }
            sku?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["sku"] = it }

            if (imageBytes != null && imageBytes.isNotEmpty()) {
                val base64 = Base64.getEncoder().encodeToString(imageBytes)
                payload["imageBase64"] = base64
                payload["imageContentType"] = imageContentType
            }

            val raw = httpRequest(buildUrl("/api/v1/products"), "POST", WeldJson.encode(payload))
            val created = parseProduct(extractDataObject(raw))

            if (imageBytes != null && imageBytes.isNotEmpty() && !created.hasImage) {
                try {
                    val uploaded = uploadProductImageMultipart(created.productId, imageBytes, imageContentType)
                    return@runCatching uploaded
                } catch (_: Exception) {
                    // Product creation itself succeeded
                }
            }
            created
        }
    }

    suspend fun updateProduct(
        productId: String,
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String? = null,
        sizeSpec: String? = null,
        sku: String? = null,
        unit: String = "Boxes",
        depotId: String? = null,
        stockQuantity: Double? = null,
        minStockAlert: Double = 10.0,
        imageBytes: ByteArray? = null,
        imageContentType: String = "image/jpeg",
        removeImage: Boolean = false
    ): Result<Product> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.updateProduct(
                    productId, categoryId, newCategoryName, name, brand, sizeSpec, sku,
                    unit, depotId, stockQuantity, minStockAlert, imageBytes, imageContentType, removeImage
                )
            }
            val payload = linkedMapOf<String, Any?>(
                "name" to name.trim(),
                "unit" to unit.trim().ifEmpty { "Boxes" },
                "minStockAlert" to roundQty(minStockAlert).coerceAtLeast(0.0),
                "removeImage" to removeImage
            )
            if (!newCategoryName.isNullOrBlank()) {
                payload["newCategoryName"] = newCategoryName.trim()
            } else if (!categoryId.isNullOrBlank()) {
                payload["categoryId"] = categoryId
            }
            depotId?.trim()?.takeIf { it.isNotEmpty() }?.let { payload["depotId"] = it }
            if (stockQuantity != null) {
                payload["stockQuantity"] = roundQty(stockQuantity).coerceAtLeast(0.0)
            }
            payload["brand"] = brand?.trim()?.takeIf { it.isNotEmpty() }
            payload["sizeSpec"] = sizeSpec?.trim()?.takeIf { it.isNotEmpty() }
            payload["sku"] = sku?.trim()?.takeIf { it.isNotEmpty() }

            if (!removeImage && imageBytes != null && imageBytes.isNotEmpty()) {
                payload["imageBase64"] = Base64.getEncoder().encodeToString(imageBytes)
                payload["imageContentType"] = imageContentType
            }

            val raw = httpRequest(
                buildUrl("/api/v1/products/${encodeQuery(productId)}"),
                "PUT",
                WeldJson.encode(payload)
            )
            parseProduct(extractDataObject(raw))
        }
    }

    suspend fun deleteProduct(productId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.deleteProduct(productId)
            }
            val raw = httpRequest(
                buildUrl("/api/v1/products/${encodeQuery(productId)}"),
                "DELETE"
            )
            val data = extractDataObject(raw)
            data.bool("deleted", true)
        }
    }

    suspend fun uploadProductImageMultipart(
        productId: String,
        imageBytes: ByteArray,
        contentType: String = "image/jpeg"
    ): Product = withContext(Dispatchers.IO) {
        if (isFirebaseMode) {
            return@withContext firestoreClient.uploadProductImage(productId, imageBytes, contentType)
        }
        val boundary = "----WeldStockBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val url = buildUrl("/api/v1/products/${encodeQuery(productId)}/image")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val token = authToken
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }

        DataOutputStream(conn.outputStream).use { out ->
            out.writeBytes("--$boundary\r\n")
            out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"product.jpg\"\r\n")
            out.writeBytes("Content-Type: $contentType\r\n\r\n")
            out.write(imageBytes)
            out.writeBytes("\r\n--$boundary--\r\n")
            out.flush()
        }

        val code = conn.responseCode
        val stream = (if (code in 200..299) conn.inputStream else conn.errorStream) ?: conn.inputStream
        val responseBody = stream?.let {
            BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use(BufferedReader::readText)
        } ?: ""
        conn.disconnect()

        if (code !in 200..299) {
            throw parseApiError(code, responseBody)
        }
        parseProduct(extractDataObject(responseBody))
    }

    suspend fun fetchProductImageBytes(productId: String): ByteArray? = withContext(Dispatchers.IO) {
        if (isFirebaseMode) {
            return@withContext firestoreClient.fetchProductImageBytes(productId)
        }
        val endpoint = buildUrl("/api/v1/products/${encodeQuery(productId)}/image")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                val token = authToken
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { input ->
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val read = input.read(chunk)
                        if (read == -1) break
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toByteArray()
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    // =========================================================================
    // Transactions & Ledger APIs
    // =========================================================================

    suspend fun submitTransaction(
        txnType: CartMode,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        items: List<CartItem>,
        depotId: String? = null
    ): Result<TransactionRecord> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.submitTransaction(
                    txnType, billNumber, challanNumber, comment, items, depotId
                )
            }
            val itemPayloads = items.map { item ->
                linkedMapOf<String, Any?>(
                    "productId" to item.product.productId,
                    "quantity" to item.quantity
                )
            }
            val payload = linkedMapOf<String, Any?>(
                "txnType" to txnType.apiValue,
                "billNumber" to billNumber.trim(),
                "challanNumber" to challanNumber.trim(),
                "comment" to comment?.trim()?.takeIf { it.isNotEmpty() },
                "depotId" to depotId?.trim()?.takeIf { it.isNotEmpty() },
                "items" to itemPayloads
            )
            val raw = httpRequest(buildUrl("/api/v1/transactions"), "POST", WeldJson.encode(payload))
            parseTransaction(extractDataObject(raw))
        }
    }

    suspend fun fetchTransactions(
        typeFilter: CartMode? = null,
        query: String? = null,
        depotId: String? = null,
        limit: Int = 1000
    ): Result<List<TransactionRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            if (isFirebaseMode) {
                return@runCatching firestoreClient.fetchTransactions(typeFilter, query, depotId, limit)
            }
            val params = mutableListOf("limit=$limit")
            if (typeFilter != null) params.add("type=${typeFilter.apiValue}")
            if (!query.isNullOrBlank()) params.add("q=${encodeQuery(query.trim())}")
            if (!depotId.isNullOrBlank()) params.add("depotId=${encodeQuery(depotId.trim())}")
            val raw = httpRequest(buildUrl("/api/v1/transactions?${params.joinToString("&")}"), "GET")
            val dataList = extractDataArray(raw)
            dataList.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { parseTransaction(it) }
            }
        }
    }

    // =========================================================================
    // JSON Mappers (tested offline in JVM unit tests)
    // =========================================================================

    internal fun parseAndStoreAuth(rawJson: String): AuthResult {
        val data = extractDataObject(rawJson)
        val token = data.str("token") ?: data.str("accessToken") ?: ""
        val userMap = data.obj("user") ?: emptyMap()
        val user = parseUserProfile(userMap, token.ifBlank { null })

        if (token.isNotBlank()) {
            authToken = token
        }
        activeUserId = user.uid
        return AuthResult(token = token, user = user)
    }

    internal fun parseUserProfile(map: Map<String, Any?>, token: String? = null): UserProfile {
        val uid = map.str("uid") ?: map.str("id") ?: "usr_remote"
        val username = map.str("username") ?: "operator"
        return UserProfile(
            uid = uid,
            username = username,
            fullName = map.str("fullName") ?: username,
            businessName = map.str("businessName")?.takeIf { it.isNotBlank() },
            accountId = map.str("accountId")?.takeIf { it.isNotBlank() },
            role = map.str("role") ?: "ROLE_OPERATOR",
            jwtToken = token
        )
    }

    internal fun parseDepot(map: Map<String, Any?>): Depot {
        return Depot(
            depotId = map.str("depotId") ?: map.str("id") ?: "",
            name = map.str("name") ?: "Main Depot",
            code = map.str("code") ?: "",
            location = map.str("location") ?: "",
            defaultDepot = map.bool("defaultDepot", false),
            displayOrder = map.intVal("displayOrder", 0),
            productCount = map.intVal("productCount", 0),
            totalStock = roundQty(map.dblVal("totalStock", 0.0)),
            lowStockCount = map.intVal("lowStockCount", 0)
        )
    }

    internal fun parseCategory(map: Map<String, Any?>): Category {
        return Category(
            categoryId = map.str("categoryId") ?: map.str("id") ?: "",
            name = map.str("name") ?: "General",
            description = map.str("description") ?: "",
            iconKey = map.str("iconKey") ?: "electrode",
            accentColorHex = map.str("accentColorHex") ?: map.str("accentColor") ?: "#0C831F",
            displayOrder = map.intVal("displayOrder", 0),
            productCount = map.intVal("productCount", 0),
            lowStockCount = map.intVal("lowStockCount", 0),
            totalUnits = roundQty(map.dblVal("totalStock", map.dblVal("totalUnits", 0.0)))
        )
    }

    internal fun parseProduct(map: Map<String, Any?>): Product {
        val stock = roundQty(map.dblVal("stockQuantity", map.dblVal("currentStock", 0.0)))
        val globalStock = roundQty(map.dblVal("totalGlobalStock", stock))
        val minAlert = roundQty(map.dblVal("minStockAlert", map.dblVal("lowStockThreshold", 10.0)))
        return Product(
            productId = map.str("productId") ?: map.str("id") ?: "",
            categoryId = map.str("categoryId") ?: "",
            categoryName = map.str("categoryName") ?: "",
            name = map.str("name") ?: "Welding Product",
            sku = map.str("sku")?.takeIf { it.isNotBlank() },
            brand = map.str("brand")?.takeIf { it.isNotBlank() },
            sizeSpec = map.str("sizeSpec")?.takeIf { it.isNotBlank() },
            unit = map.str("unit")?.takeIf { it.isNotBlank() } ?: "Boxes",
            stockQuantity = stock,
            totalGlobalStock = globalStock,
            minStockAlert = minAlert,
            lowStock = map.bool("lowStock", stock <= minAlert),
            hasImage = map.bool("hasImage", false),
            imageUrl = map.str("imageUrl"),
            depotId = map.str("depotId")?.takeIf { it.isNotBlank() },
            depotName = map.str("depotName")?.takeIf { it.isNotBlank() },
            updatedAtMs = parseTimestampMs(map["updatedAt"])
        )
    }

    internal fun parseTransaction(map: Map<String, Any?>): TransactionRecord {
        val lineItems = map.arr("items").orEmpty().mapNotNull { rawItem ->
            @Suppress("UNCHECKED_CAST")
            val itemMap = rawItem as? Map<String, Any?> ?: return@mapNotNull null
            TransactionLineItem(
                productId = itemMap.str("productId") ?: "",
                productName = itemMap.str("productName") ?: "Item",
                categoryName = itemMap.str("categoryName"),
                sku = itemMap.str("sku"),
                unit = itemMap.str("unit")?.takeIf { it.isNotBlank() } ?: "Boxes",
                quantity = roundQty(itemMap.dblVal("quantity", 0.0)),
                stockBefore = roundQty(itemMap.dblVal("stockBefore", 0.0)),
                stockAfter = roundQty(itemMap.dblVal("stockAfter", 0.0))
            )
        }

        val txnId = map.str("txnId") ?: map.str("id") ?: ""
        val txnCode = map.str("transactionCode") ?: map.str("txnCode") ?: txnId
        val rawCreatedAt = map["createdAt"]

        return TransactionRecord(
            txnId = txnId,
            txnCode = txnCode,
            txnType = CartMode.fromApi(map.str("txnType") ?: map.str("actionType")),
            billNumber = map.str("billNumber") ?: "",
            challanNumber = map.str("challanNumber") ?: "",
            comment = (map.str("comment") ?: map.str("commentText"))?.takeIf { it.isNotBlank() },
            depotId = map.str("depotId")?.takeIf { it.isNotBlank() },
            depotName = map.str("depotName")?.takeIf { it.isNotBlank() },
            totalItems = map.intVal("totalItems", lineItems.size),
            totalUnits = roundQty(map.dblVal("totalUnits", map.dblVal("totalQuantity", lineItems.sumOf { it.quantity }))),
            createdByUsername = map.str("createdByUsername") ?: "operator",
            createdAtMs = parseTimestampMs(rawCreatedAt),
            createdAtText = rawCreatedAt as? String,
            items = lineItems
        )
    }

    internal fun parseApiError(httpCode: Int, responseBody: String): WeldApiException {
        return try {
            val root = WeldJson.parseObject(responseBody)
            val details = root.obj("details") ?: root.obj("data")
            val errCode = root.str("code") ?: details?.str("code")
            val message = root.str("message")?.takeIf { it.isNotBlank() }
                ?: "Request failed with HTTP $httpCode"
            WeldApiException(
                statusCode = httpCode,
                errorCode = errCode,
                message = message,
                productId = details?.str("productId"),
                productName = details?.str("productName"),
                requestedQty = details?.get("requestedQty")?.let { (it as? Number)?.toDouble() },
                availableQty = details?.get("availableQty")?.let { (it as? Number)?.toDouble() }
            )
        } catch (_: Exception) {
            WeldApiException(
                statusCode = httpCode,
                message = if (responseBody.isNotBlank()) "HTTP $httpCode: $responseBody" else "HTTP $httpCode error"
            )
        }
    }

    private fun parseTimestampMs(raw: Any?): Long = when (raw) {
        is Number -> raw.toLong()
        is String -> raw.toLongOrNull() ?: try {
            Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
        else -> System.currentTimeMillis()
    }

    private fun extractDataObject(rawJson: String): Map<String, Any?> {
        val root = WeldJson.parseObject(rawJson)
        if (root.containsKey("success") && !root.bool("success", true)) {
            throw parseApiError(400, rawJson)
        }
        return root.obj("data") ?: root
    }

    private fun extractDataArray(rawJson: String): List<Any?> {
        val parsed = WeldJson.parse(rawJson)
        return when (parsed) {
            is List<*> -> parsed
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                val root = parsed as Map<String, Any?>
                if (root.containsKey("success") && !root.bool("success", true)) {
                    throw parseApiError(400, rawJson)
                }
                root.arr("data") ?: emptyList()
            }
            else -> emptyList()
        }
    }

    // =========================================================================
    // HTTP Transport Layer (HttpURLConnection + Bearer JWT)
    // =========================================================================

    private fun openConnection(urlStr: String, method: String): HttpURLConnection {
        val url = URL(urlStr)
        return (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = method
            setRequestProperty("Accept", "application/json")
            if (method == "POST" || method == "PUT" || method == "PATCH") {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val token = authToken
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
    }

    private fun httpRequest(urlStr: String, method: String, body: String? = null): String {
        val conn = openConnection(urlStr, method)
        if (body != null && (method == "POST" || method == "PUT" || method == "PATCH")) {
            conn.doOutput = true
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
        }

        val code = conn.responseCode
        val isSuccess = code in 200..299
        val stream = (if (isSuccess) conn.inputStream else conn.errorStream) ?: conn.inputStream
        val responseBody = if (stream != null) {
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use(BufferedReader::readText)
        } else {
            ""
        }
        conn.disconnect()

        if (!isSuccess) {
            throw parseApiError(code, responseBody)
        }
        return responseBody
    }
}
