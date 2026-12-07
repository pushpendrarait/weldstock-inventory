package com.weldstock.inventory.network

import com.weldstock.inventory.model.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID

internal data class FirestoreDoc(
    val name: String,
    val docId: String,
    val fields: Map<String, Any?>,
    val updateTime: String?
)

internal class FirestoreRestClient(
    private val projectId: String = DEFAULT_PROJECT_ID,
    private val apiKey: String = DEFAULT_API_KEY
) {
    var authToken: String? = null
    var refreshToken: String? = null
    var tokenExpiresAtMs: Long = 0L
    var activeUserId: String? = null
    var activeUser: UserProfile? = null
    var onSessionUpdated: ((UserProfile) -> Unit)? = null

    private val identityBase = "https://identitytoolkit.googleapis.com/v1"
    private val secureTokenBase = "https://securetoken.googleapis.com/v1"
    private val firestoreRoot =
        "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents"

    companion object {
        const val DEFAULT_PROJECT_ID = "weldstock-pushp"
        const val DEFAULT_API_KEY = "AIzaSyAqZlryptrBbHSv1beSLngh619gSIzTQDk"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000

        fun usernameToEmail(rawInput: String): String {
            val clean = rawInput.trim().lowercase()
            if (clean.isEmpty()) return ""
            return if (clean.contains("@")) clean else "$clean@weldstock.app"
        }

        fun emailToUsername(emailOrName: String): String {
            val clean = emailOrName.trim().lowercase()
            return if (clean.contains("@")) clean.substringBefore("@") else clean
        }

        fun encodeFsValue(value: Any?): Map<String, Any?> = when (value) {
            null -> mapOf("nullValue" to null)
            is Boolean -> mapOf("booleanValue" to value)
            is Int -> mapOf("integerValue" to value.toString())
            is Long -> mapOf("integerValue" to value.toString())
            is Double -> mapOf("doubleValue" to value)
            is Float -> mapOf("doubleValue" to value.toDouble())
            is Number -> mapOf("integerValue" to value.toLong().toString())
            is String -> mapOf("stringValue" to value)
            is Iterable<*> -> mapOf(
                "arrayValue" to mapOf(
                    "values" to value.map { encodeFsValue(it) }
                )
            )
            is Map<*, *> -> {
                val inner = LinkedHashMap<String, Any?>()
                for ((k, v) in value) {
                    if (k != null && v !== Unit) {
                        inner[k.toString()] = encodeFsValue(v)
                    }
                }
                mapOf("mapValue" to mapOf("fields" to inner))
            }
            else -> mapOf("stringValue" to value.toString())
        }

        fun encodeFsFields(map: Map<String, Any?>): Map<String, Any?> {
            val fields = LinkedHashMap<String, Any?>()
            for ((k, v) in map) {
                fields[k] = encodeFsValue(v)
            }
            return fields
        }

        @Suppress("UNCHECKED_CAST")
        fun decodeFsValue(fsVal: Map<String, Any?>?): Any? {
            if (fsVal == null) return null
            if (fsVal.containsKey("nullValue")) return null
            if (fsVal.containsKey("stringValue")) return fsVal["stringValue"] as? String
            if (fsVal.containsKey("booleanValue")) return fsVal["booleanValue"] as? Boolean
            if (fsVal.containsKey("integerValue")) {
                val raw = fsVal["integerValue"]
                return when (raw) {
                    is Number -> raw.toLong()
                    is String -> raw.toLongOrNull() ?: 0L
                    else -> 0L
                }
            }
            if (fsVal.containsKey("doubleValue")) {
                val raw = fsVal["doubleValue"]
                return when (raw) {
                    is Number -> raw.toDouble()
                    is String -> raw.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }
            }
            if (fsVal.containsKey("timestampValue")) {
                val ts = fsVal["timestampValue"] as? String
                return try {
                    if (ts != null) Instant.parse(ts).toEpochMilli() else 0L
                } catch (_: Exception) {
                    0L
                }
            }
            if (fsVal.containsKey("arrayValue")) {
                val arrMap = fsVal["arrayValue"] as? Map<String, Any?> ?: return emptyList<Any?>()
                val rawValues = arrMap["values"] as? List<Any?> ?: return emptyList<Any?>()
                return rawValues.map { item ->
                    decodeFsValue(item as? Map<String, Any?>)
                }
            }
            if (fsVal.containsKey("mapValue")) {
                val mv = fsVal["mapValue"] as? Map<String, Any?> ?: return emptyMap<String, Any?>()
                val rawFields = mv["fields"] as? Map<String, Any?> ?: return emptyMap<String, Any?>()
                val out = LinkedHashMap<String, Any?>()
                for ((k, v) in rawFields) {
                    out[k] = decodeFsValue(v as? Map<String, Any?>)
                }
                return out
            }
            return null
        }

        @Suppress("UNCHECKED_CAST")
        fun decodeFsDocument(docObj: Map<String, Any?>): FirestoreDoc {
            val fullName = docObj["name"] as? String ?: ""
            val docId = fullName.substringAfterLast('/')
            val rawFields = docObj["fields"] as? Map<String, Any?> ?: emptyMap()
            val decoded = LinkedHashMap<String, Any?>()
            for ((k, v) in rawFields) {
                decoded[k] = decodeFsValue(v as? Map<String, Any?>)
            }
            return FirestoreDoc(
                name = fullName,
                docId = docId,
                fields = decoded,
                updateTime = docObj["updateTime"] as? String
            )
        }
    }

    fun restoreSession(user: UserProfile) {
        authToken = user.jwtToken
        refreshToken = user.refreshToken
        tokenExpiresAtMs = user.tokenExpiresAtMs
        activeUserId = user.uid
        activeUser = user
    }

    fun clearAuth() {
        authToken = null
        refreshToken = null
        tokenExpiresAtMs = 0L
        activeUserId = null
        activeUser = null
    }

    // =========================================================================
    // Health
    // =========================================================================

    fun checkHealth(): HealthStatus? {
        val startedAt = System.currentTimeMillis()
        return try {
            val raw = httpRaw(
                "$firestoreRoot/system/status",
                method = "GET",
                bearer = null
            )
            val latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            val doc = decodeFsDocument(WeldJson.parseObject(raw))
            val fields = doc.fields
            HealthStatus(
                status = (fields["status"] as? String) ?: "UP",
                service = "firebase-$projectId",
                hosting = "Firebase Spark (Google Cloud)",
                runtime = "Cloud Firestore Native + Firebase Auth",
                database = (fields["database"] as? String) ?: "Cloud Firestore (Spark)",
                dbConnected = true,
                depotsCount = (fields["depotsCount"] as? Number)?.toLong() ?: 3L,
                categoriesCount = (fields["categoriesCount"] as? Number)?.toLong() ?: 6L,
                productsCount = (fields["productsCount"] as? Number)?.toLong() ?: 19L,
                transactionsCount = (fields["transactionsCount"] as? Number)?.toLong() ?: 0L,
                latencyMs = latencyMs,
                url = "firebase://$projectId",
                isOnline = true,
                message = "Firebase Spark connected",
                timestampMs = (fields["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    // =========================================================================
    // Auth
    // =========================================================================

    fun login(username: String, password: String): AuthResult {
        val cleanInput = username.trim()
        val email = usernameToEmail(cleanInput)
        if (email.isBlank() || password.isEmpty()) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Username and password are required")
        }

        val payload = WeldJson.encode(
            mapOf(
                "email" to email,
                "password" to password,
                "returnSecureToken" to true
            )
        )
        val raw = try {
            httpRaw("$identityBase/accounts:signInWithPassword?key=$apiKey", "POST", payload, null)
        } catch (ex: WeldApiException) {
            throw mapAuthException(ex)
        }

        val authJson = WeldJson.parseObject(raw)
        val uid = authJson["localId"] as? String
            ?: throw WeldApiException(401, "AUTH_ERROR", "Missing UID in Firebase response")
        val idToken = authJson["idToken"] as? String
            ?: throw WeldApiException(401, "AUTH_ERROR", "Missing ID token in Firebase response")
        val rToken = (authJson["refreshToken"] as? String)?.takeIf { it.isNotBlank() }
        val expiresSec = (authJson["expiresIn"] as? String)?.toLongOrNull() ?: 3600L
        val expMs = System.currentTimeMillis() + expiresSec * 1000L

        authToken = idToken
        refreshToken = rToken
        tokenExpiresAtMs = expMs
        activeUserId = uid

        val profile = fetchOrCreateUserProfile(
            uid = uid,
            email = email,
            fallbackName = (authJson["displayName"] as? String)?.takeIf { it.isNotBlank() }
                ?: emailToUsername(email),
            idToken = idToken,
            rToken = rToken,
            expMs = expMs
        )
        activeUser = profile
        return AuthResult(token = idToken, user = profile)
    }

    fun register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ): AuthResult {
        val cleanUser = username.trim().lowercase()
        if (!Regex("^[a-z0-9_.-]{3,32}$").matches(cleanUser)) {
            throw WeldApiException(
                400,
                "VALIDATION_ERROR",
                "Username must be 3-32 characters (letters, numbers, ., _, -)"
            )
        }
        val cleanName = fullName.trim()
        if (cleanName.length < 2) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Full name is required")
        }
        if (password.length < 6) {
            throw WeldApiException(400, "WEAK_PASSWORD", "Password must be at least 6 characters")
        }

        val email = usernameToEmail(cleanUser)
        val signUpPayload = WeldJson.encode(
            mapOf(
                "email" to email,
                "password" to password,
                "displayName" to cleanName,
                "returnSecureToken" to true
            )
        )
        val raw = try {
            httpRaw("$identityBase/accounts:signUp?key=$apiKey", "POST", signUpPayload, null)
        } catch (ex: WeldApiException) {
            throw mapAuthException(ex)
        }

        val authJson = WeldJson.parseObject(raw)
        val uid = authJson["localId"] as? String ?: throw WeldApiException(500, "AUTH_ERROR", "Missing UID")
        val idToken = authJson["idToken"] as? String ?: throw WeldApiException(500, "AUTH_ERROR", "Missing token")
        val rToken = (authJson["refreshToken"] as? String)?.takeIf { it.isNotBlank() }
        val expiresSec = (authJson["expiresIn"] as? String)?.toLongOrNull() ?: 3600L
        val expMs = System.currentTimeMillis() + expiresSec * 1000L

        authToken = idToken
        refreshToken = rToken
        tokenExpiresAtMs = expMs
        activeUserId = uid

        val now = System.currentTimeMillis()
        val biz = businessName?.trim()?.takeIf { it.isNotEmpty() } ?: "$cleanName's Company"
        val accountId = "acct_$uid"
        val userFields = linkedMapOf<String, Any?>(
            "uid" to uid,
            "username" to cleanUser,
            "email" to email,
            "fullName" to cleanName,
            "businessName" to biz,
            "accountId" to accountId,
            "role" to "ROLE_ADMIN",
            "active" to true,
            "createdAt" to now,
            "updatedAt" to now
        )
        patchDoc("users/$uid", userFields, idToken)
        patchDoc(
            "accounts/$accountId",
            linkedMapOf<String, Any?>(
                "accountId" to accountId,
                "name" to biz,
                "code" to (biz.replace(Regex("[^A-Za-z0-9]"), "").uppercase().take(8).ifEmpty { "COMPANY" }),
                "location" to "Primary Workspace",
                "active" to true,
                "ownerUid" to uid,
                "createdAt" to now,
                "updatedAt" to now
            ),
            idToken
        )
        val initDepotId = "depot_${uid.take(8)}_main"
        val initCatId = "cat_${uid.take(8)}_general"
        commitWrites(
            listOf(
                buildUpdateWrite(
                    "depots/$initDepotId",
                    mapOf(
                        "depotId" to initDepotId,
                        "accountId" to accountId,
                        "name" to "Main Godown",
                        "code" to "MAIN-01",
                        "location" to biz,
                        "defaultDepot" to true,
                        "displayOrder" to 1,
                        "active" to true,
                        "createdBy" to uid,
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                ),
                buildUpdateWrite(
                    "categories/$initCatId",
                    mapOf(
                        "categoryId" to initCatId,
                        "accountId" to accountId,
                        "name" to "Welding Consumables",
                        "description" to "Electrodes, filler wires, cutting wheels & spares",
                        "iconKey" to "electrode",
                        "accentColorHex" to "#0C831F",
                        "displayOrder" to 1,
                        "createdBy" to uid,
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )
            ),
            idToken
        )

        val profile = UserProfile(
            uid = uid,
            username = cleanUser,
            fullName = cleanName,
            businessName = biz,
            accountId = accountId,
            role = "ROLE_ADMIN",
            jwtToken = idToken,
            refreshToken = rToken,
            tokenExpiresAtMs = expMs
        )
        activeUser = profile
        return AuthResult(token = idToken, user = profile)
    }

    fun fetchMe(): UserProfile {
        val uid = activeUserId ?: throw WeldApiException(401, "UNAUTHORIZED", "Session expired")
        val token = ensureFreshToken()
        val doc = getDocOrNull("users/$uid", token)
            ?: throw WeldApiException(401, "UNAUTHORIZED", "User profile not found")
        val profile = mapUserProfile(doc.fields, uid, token, refreshToken, tokenExpiresAtMs)
        activeUser = profile
        return profile
    }

    // =========================================================================
    // Depots & Categories
    // =========================================================================

    fun fetchDepots(): List<Depot> {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val depotsDocs = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val prodDocs = listCollection("products", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val invDocs = listCollection("depot_inventory", token, acctId)

        val invByDepotAndProd = HashMap<String, Double>(invDocs.size * 2)
        for (inv in invDocs) {
            val dId = inv.fields["depotId"] as? String ?: continue
            val pId = inv.fields["productId"] as? String ?: continue
            val qty = roundQty((inv.fields["stockQuantity"] as? Number)?.toDouble() ?: 0.0)
            invByDepotAndProd["$dId::$pId"] = qty
        }

        return depotsDocs.map { doc ->
            val dId = (doc.fields["depotId"] as? String)?.ifBlank { doc.docId } ?: doc.docId
            var totalStock = 0.0
            var lowCount = 0
            for (p in prodDocs) {
                val pId = (p.fields["productId"] as? String)?.ifBlank { p.docId } ?: p.docId
                val stock = invByDepotAndProd["$dId::$pId"] ?: 0.0
                val minAlert = roundQty((p.fields["minStockAlert"] as? Number)?.toDouble() ?: 10.0)
                totalStock = roundQty(totalStock + stock)
                if (stock <= minAlert) lowCount++
            }
            Depot(
                depotId = dId,
                name = doc.fields["name"] as? String ?: "Main Depot",
                code = doc.fields["code"] as? String ?: "",
                location = doc.fields["location"] as? String ?: "",
                defaultDepot = doc.fields["defaultDepot"] as? Boolean ?: false,
                displayOrder = (doc.fields["displayOrder"] as? Number)?.toInt() ?: 0,
                productCount = prodDocs.size,
                totalStock = totalStock,
                lowStockCount = lowCount
            )
        }.sortedWith(compareBy<Depot>({ it.displayOrder }, { it.name }))
    }

    fun createDepot(name: String, code: String?, location: String?): Depot {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Depot name is required")
        }
        val existingDepots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val cleanCode = (code?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleanName.replace(Regex("[^A-Za-z0-9]"), "").uppercase().take(4) + "-0" + (existingDepots.size + 1))
            .uppercase()

        if (existingDepots.any { (it.fields["code"] as? String)?.equals(cleanCode, ignoreCase = true) == true }) {
            throw WeldApiException(409, "DEPOT_CODE_EXISTS", "Depot code '$cleanCode' already exists")
        }

        val now = System.currentTimeMillis()
        val depotId = "depot_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
        val cleanLoc = location?.trim()?.ifEmpty { "Maharashtra Industrial Hub" } ?: "Maharashtra Industrial Hub"
        val order = existingDepots.size + 1

        val activeProducts = listCollection("products", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }

        val writes = ArrayList<Map<String, Any?>>(activeProducts.size + 2)
        writes.add(
            buildUpdateWrite(
                "depots/$depotId",
                mapOf(
                    "depotId" to depotId,
                    "accountId" to acctId,
                    "name" to cleanName,
                    "code" to cleanCode,
                    "location" to cleanLoc,
                    "defaultDepot" to false,
                    "displayOrder" to order,
                    "active" to true,
                    "createdBy" to (activeUserId ?: "admin"),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
        )

        for (p in activeProducts) {
            val pId = (p.fields["productId"] as? String)?.ifBlank { p.docId } ?: p.docId
            val invId = "${depotId}__${pId}"
            val minAlert = roundQty((p.fields["minStockAlert"] as? Number)?.toDouble() ?: 10.0)
            writes.add(
                buildUpdateWrite(
                    "depot_inventory/$invId",
                    mapOf(
                        "inventoryId" to invId,
                        "accountId" to acctId,
                        "depotId" to depotId,
                        "productId" to pId,
                        "stockQuantity" to 0.0,
                        "minStockAlert" to minAlert,
                        "updatedAt" to now
                    )
                )
            )
        }

        commitWrites(writes, token)
        updateSystemStatusCounts(token = token)

        return Depot(
            depotId = depotId,
            name = cleanName,
            code = cleanCode,
            location = cleanLoc,
            defaultDepot = false,
            displayOrder = order,
            productCount = activeProducts.size,
            totalStock = 0.0,
            lowStockCount = activeProducts.size
        )
    }

    fun fetchCategories(query: String? = null, depotId: String? = null): List<Category> {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val cats = listCollection("categories", token, acctId)
        val prods = listCollection("products", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val depots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val resolvedDepotId = resolveDepotId(depotId, depots)
        val invMap = loadDepotStockMap(resolvedDepotId, token, acctId)

        val statsByCat = HashMap<String, Triple<Int, Double, Int>>() // count, units, low
        for (p in prods) {
            val pId = (p.fields["productId"] as? String)?.ifBlank { p.docId } ?: p.docId
            val catId = p.fields["categoryId"] as? String ?: continue
            val stock = invMap[pId] ?: 0.0
            val minAlert = roundQty((p.fields["minStockAlert"] as? Number)?.toDouble() ?: 10.0)
            val prev = statsByCat[catId] ?: Triple(0, 0.0, 0)
            statsByCat[catId] = Triple(
                prev.first + 1,
                roundQty(prev.second + stock),
                prev.third + if (stock <= minAlert) 1 else 0
            )
        }

        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return cats.map { doc ->
            val cId = (doc.fields["categoryId"] as? String)?.ifBlank { doc.docId } ?: doc.docId
            val st = statsByCat[cId] ?: Triple(0, 0.0, 0)
            Category(
                categoryId = cId,
                name = doc.fields["name"] as? String ?: "General",
                description = doc.fields["description"] as? String ?: "",
                iconKey = doc.fields["iconKey"] as? String ?: "electrode",
                accentColorHex = doc.fields["accentColorHex"] as? String ?: "#0C831F",
                displayOrder = (doc.fields["displayOrder"] as? Number)?.toInt() ?: 0,
                productCount = st.first,
                lowStockCount = st.third,
                totalUnits = st.second
            )
        }.filter { cat ->
            q == null || cat.name.lowercase().contains(q) || cat.description.lowercase().contains(q)
        }.sortedWith(compareBy<Category>({ it.displayOrder }, { it.name }))
    }

    fun createCategory(
        name: String,
        description: String? = null,
        iconKey: String = "electrode",
        accentColorHex: String = "#0C831F"
    ): Category {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Category name must be at least 2 characters")
        }
        val existing = listCollection("categories", token, acctId)
        existing.firstOrNull { (it.fields["name"] as? String)?.equals(cleanName, ignoreCase = true) == true }?.let { doc ->
            return Category(
                categoryId = (doc.fields["categoryId"] as? String)?.ifBlank { doc.docId } ?: doc.docId,
                name = doc.fields["name"] as? String ?: cleanName,
                description = doc.fields["description"] as? String ?: "",
                iconKey = doc.fields["iconKey"] as? String ?: iconKey,
                accentColorHex = doc.fields["accentColorHex"] as? String ?: accentColorHex,
                displayOrder = (doc.fields["displayOrder"] as? Number)?.toInt() ?: 0
            )
        }

        val now = System.currentTimeMillis()
        val catId = "cat_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
        val order = existing.size + 1
        val desc = description?.trim() ?: ""
        patchDoc(
            "categories/$catId",
            mapOf(
                "categoryId" to catId,
                "accountId" to acctId,
                "name" to cleanName,
                "description" to desc,
                "iconKey" to iconKey,
                "accentColorHex" to accentColorHex,
                "displayOrder" to order,
                "createdBy" to (activeUserId ?: "system"),
                "createdAt" to now,
                "updatedAt" to now
            ),
            token
        )
        return Category(
            categoryId = catId,
            name = cleanName,
            description = desc,
            iconKey = iconKey,
            accentColorHex = accentColorHex,
            displayOrder = order
        )
    }

    // =========================================================================
    // Products & Product Images
    // =========================================================================

    fun fetchProducts(
        categoryId: String? = null,
        query: String? = null,
        lowStockOnly: Boolean = false,
        depotId: String? = null
    ): List<Product> {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val depots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val resolvedDepotId = resolveDepotId(depotId, depots)
        val resolvedDepotName = depots.firstOrNull {
            ((it.fields["depotId"] as? String) ?: it.docId) == resolvedDepotId
        }?.fields?.get("name") as? String ?: "Main Depot"

        val invMap = loadDepotStockMap(resolvedDepotId, token, acctId)
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        return listCollection("products", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
            .map { doc -> mapProduct(doc, invMap, resolvedDepotId, resolvedDepotName) }
            .filter { prod ->
                (categoryId.isNullOrBlank() || prod.categoryId == categoryId) &&
                    (!lowStockOnly || prod.isLowStock) &&
                    (q == null || listOfNotNull(
                        prod.name,
                        prod.sku,
                        prod.brand,
                        prod.sizeSpec,
                        prod.categoryName
                    ).any { it.lowercase().contains(q) })
            }
            .sortedBy { it.name.lowercase() }
    }

    fun createProduct(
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
    ): Product {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Product name must be at least 2 characters")
        }

        val resolvedCategory = if (!newCategoryName.isNullOrBlank()) {
            createCategory(newCategoryName.trim())
        } else {
            val cId = categoryId?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw WeldApiException(400, "VALIDATION_ERROR", "Category is required")
            val cDoc = getDocOrNull("categories/$cId", token)
                ?: throw WeldApiException(404, "CATEGORY_NOT_FOUND", "Selected category was not found")
            Category(
                categoryId = cId,
                name = cDoc.fields["name"] as? String ?: "Category"
            )
        }

        val now = System.currentTimeMillis()
        val prodId = "prod_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
        val cleanSku = sku?.trim()?.takeIf { it.isNotEmpty() }
            ?: "WS-${now.toString(36).uppercase().takeLast(6)}"
        val skuLower = cleanSku.lowercase()

        val activeProds = listCollection("products", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        if (activeProds.any { (it.fields["skuLower"] as? String) == skuLower ||
                (it.fields["sku"] as? String)?.equals(cleanSku, ignoreCase = true) == true }
        ) {
            throw WeldApiException(409, "SKU_EXISTS", "SKU '$cleanSku' already exists on another product")
        }

        val depots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val resolvedDepotId = resolveDepotId(depotId, depots)
        val resolvedDepotName = depots.firstOrNull {
            ((it.fields["depotId"] as? String) ?: it.docId) == resolvedDepotId
        }?.fields?.get("name") as? String ?: "Main Depot"

        val opening = roundQty(openingStock).coerceAtLeast(0.0)
        val alert = roundQty(minStockAlert).coerceAtLeast(0.0)
        val hasImage = imageBytes != null && imageBytes.isNotEmpty()
        val cleanUnit = unit.trim().ifEmpty { "Boxes" }
        val cleanBrand = brand?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSpec = sizeSpec?.trim()?.takeIf { it.isNotEmpty() }

        val writes = ArrayList<Map<String, Any?>>()
        writes.add(
            buildUpdateWrite(
                "products/$prodId",
                linkedMapOf<String, Any?>(
                    "productId" to prodId,
                    "accountId" to acctId,
                    "categoryId" to resolvedCategory.categoryId,
                    "categoryName" to resolvedCategory.name,
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "skuLower" to skuLower,
                    "brand" to cleanBrand,
                    "sizeSpec" to cleanSpec,
                    "unit" to cleanUnit,
                    "minStockAlert" to alert,
                    "totalGlobalStock" to opening,
                    "hasImage" to hasImage,
                    "active" to true,
                    "createdBy" to (activeUserId ?: "operator"),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
        )

        for (d in depots) {
            val dId = (d.fields["depotId"] as? String)?.ifBlank { d.docId } ?: d.docId
            val invId = "${dId}__${prodId}"
            val qty = if (dId == resolvedDepotId) opening else 0.0
            writes.add(
                buildUpdateWrite(
                    "depot_inventory/$invId",
                    mapOf(
                        "inventoryId" to invId,
                        "accountId" to acctId,
                        "depotId" to dId,
                        "productId" to prodId,
                        "stockQuantity" to qty,
                        "minStockAlert" to alert,
                        "updatedAt" to now
                    )
                )
            )
        }

        if (hasImage && imageBytes != null) {
            val b64 = Base64.getEncoder().encodeToString(imageBytes)
            writes.add(
                buildUpdateWrite(
                    "product_images/$prodId",
                    mapOf(
                        "productId" to prodId,
                        "accountId" to acctId,
                        "contentType" to imageContentType,
                        "imageBase64" to b64,
                        "sizeBytes" to b64.length,
                        "updatedAt" to now
                    )
                )
            )
        }

        if (opening > 0.0 && resolvedDepotId != null) {
            val txnId = "txn_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
            writes.add(
                buildUpdateWrite(
                    "transactions/$txnId",
                    mapOf(
                        "txnId" to txnId,
                        "accountId" to acctId,
                        "transactionCode" to generateTxnCode("OPEN"),
                        "txnType" to "ADD",
                        "depotId" to resolvedDepotId,
                        "depotName" to resolvedDepotName,
                        "billNumber" to "OPENING",
                        "challanNumber" to "INIT",
                        "comment" to "Initial opening stock",
                        "totalItems" to 1,
                        "totalUnits" to opening,
                        "createdByUid" to (activeUserId ?: "operator"),
                        "createdByUsername" to (activeUser?.username ?: "operator"),
                        "createdAt" to now,
                        "items" to listOf(
                            mapOf(
                                "productId" to prodId,
                                "productName" to cleanName,
                                "categoryName" to resolvedCategory.name,
                                "sku" to cleanSku,
                                "unit" to cleanUnit,
                                "quantity" to opening,
                                "stockBefore" to 0.0,
                                "stockAfter" to opening
                            )
                        )
                    )
                )
            )
        }

        commitWrites(writes, token)
        updateSystemStatusCounts(token = token)

        return Product(
            productId = prodId,
            categoryId = resolvedCategory.categoryId,
            categoryName = resolvedCategory.name,
            name = cleanName,
            sku = cleanSku,
            brand = cleanBrand,
            sizeSpec = cleanSpec,
            unit = cleanUnit,
            stockQuantity = opening,
            totalGlobalStock = opening,
            minStockAlert = alert,
            lowStock = opening <= alert,
            hasImage = hasImage,
            depotId = resolvedDepotId,
            depotName = resolvedDepotName,
            updatedAtMs = now
        )
    }

    fun updateProduct(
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
    ): Product {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val prodDoc = getDocOrNull("products/$productId", token)
            ?: throw WeldApiException(404, "PRODUCT_NOT_FOUND", "Product not found")

        val resolvedCategory = if (!newCategoryName.isNullOrBlank()) {
            createCategory(newCategoryName.trim())
        } else {
            val cId = categoryId?.trim()?.takeIf { it.isNotEmpty() }
                ?: (prodDoc.fields["categoryId"] as? String)
                ?: ""
            val cDoc = getDocOrNull("categories/$cId", token)
            Category(
                categoryId = cId,
                name = cDoc?.fields?.get("name") as? String ?: (prodDoc.fields["categoryName"] as? String ?: "")
            )
        }

        val cleanName = name.trim()
        val cleanSku = sku?.trim()?.takeIf { it.isNotEmpty() }
            ?: (prodDoc.fields["sku"] as? String ?: "SKU-$productId")
        val skuLower = cleanSku.lowercase()
        val cleanUnit = unit.trim().ifEmpty { "Boxes" }
        val alert = roundQty(minStockAlert).coerceAtLeast(0.0)
        val cleanBrand = brand?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSpec = sizeSpec?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()

        val depots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val resolvedDepotId = resolveDepotId(depotId, depots)
        val resolvedDepotName = depots.firstOrNull {
            ((it.fields["depotId"] as? String) ?: it.docId) == resolvedDepotId
        }?.fields?.get("name") as? String ?: "Main Depot"

        val existingGlobal = roundQty((prodDoc.fields["totalGlobalStock"] as? Number)?.toDouble() ?: 0.0)
        var finalGlobal = existingGlobal
        var currentDepotStock = existingGlobal

        val writes = ArrayList<Map<String, Any?>>()
        if (resolvedDepotId != null) {
            val invId = "${resolvedDepotId}__${productId}"
            val invDoc = getDocOrNull("depot_inventory/$invId", token)
            val prevDepotQty = roundQty((invDoc?.fields?.get("stockQuantity") as? Number)?.toDouble() ?: 0.0)
            currentDepotStock = prevDepotQty
            if (stockQuantity != null) {
                val targetQty = roundQty(stockQuantity).coerceAtLeast(0.0)
                val delta = roundQty(targetQty - prevDepotQty)
                finalGlobal = roundQty(existingGlobal + delta).coerceAtLeast(0.0)
                currentDepotStock = targetQty
                writes.add(
                    buildUpdateWrite(
                        "depot_inventory/$invId",
                        mapOf(
                            "inventoryId" to invId,
                            "accountId" to acctId,
                            "depotId" to resolvedDepotId,
                            "productId" to productId,
                            "stockQuantity" to targetQty,
                            "minStockAlert" to alert,
                            "updatedAt" to now
                        )
                    )
                )
            }
        }

        val prevHasImage = prodDoc.fields["hasImage"] as? Boolean ?: false
        val newImageBytesProvided = !removeImage && imageBytes != null && imageBytes.isNotEmpty()
        val finalHasImage = when {
            removeImage -> false
            newImageBytesProvided -> true
            else -> prevHasImage
        }

        val mergedProd = LinkedHashMap<String, Any?>(prodDoc.fields)
        mergedProd["productId"] = productId
        mergedProd["accountId"] = acctId
        mergedProd["categoryId"] = resolvedCategory.categoryId
        mergedProd["categoryName"] = resolvedCategory.name
        mergedProd["name"] = cleanName
        mergedProd["sku"] = cleanSku
        mergedProd["skuLower"] = skuLower
        mergedProd["brand"] = cleanBrand
        mergedProd["sizeSpec"] = cleanSpec
        mergedProd["unit"] = cleanUnit
        mergedProd["minStockAlert"] = alert
        mergedProd["totalGlobalStock"] = finalGlobal
        mergedProd["hasImage"] = finalHasImage
        mergedProd["active"] = true
        mergedProd["updatedAt"] = now

        writes.add(buildUpdateWrite("products/$productId", mergedProd))

        if (removeImage) {
            writes.add(mapOf("delete" to "projects/$projectId/databases/(default)/documents/product_images/$productId"))
        } else if (newImageBytesProvided && imageBytes != null) {
            val b64 = Base64.getEncoder().encodeToString(imageBytes)
            writes.add(
                buildUpdateWrite(
                    "product_images/$productId",
                    mapOf(
                        "productId" to productId,
                        "accountId" to acctId,
                        "contentType" to imageContentType,
                        "imageBase64" to b64,
                        "sizeBytes" to b64.length,
                        "updatedAt" to now
                    )
                )
            )
        }

        commitWrites(writes, token)
        return Product(
            productId = productId,
            categoryId = resolvedCategory.categoryId,
            categoryName = resolvedCategory.name,
            name = cleanName,
            sku = cleanSku,
            brand = cleanBrand,
            sizeSpec = cleanSpec,
            unit = cleanUnit,
            stockQuantity = currentDepotStock,
            totalGlobalStock = finalGlobal,
            minStockAlert = alert,
            lowStock = currentDepotStock <= alert,
            hasImage = finalHasImage,
            depotId = resolvedDepotId,
            depotName = resolvedDepotName,
            updatedAtMs = now
        )
    }

    fun deleteProduct(productId: String): Boolean {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val txns = listCollection("transactions", token, acctId)
        @Suppress("UNCHECKED_CAST")
        val hasTxns = txns.any { tDoc ->
            val items = tDoc.fields["items"] as? List<Any?> ?: emptyList()
            items.any { rawItem ->
                (rawItem as? Map<String, Any?>)?.get("productId") == productId
            }
        }

        val now = System.currentTimeMillis()
        if (hasTxns) {
            patchDocFieldsMask(
                "products/$productId",
                mapOf("active" to false, "updatedAt" to now),
                listOf("active", "updatedAt"),
                token
            )
        } else {
            val depots = listCollection("depots", token, acctId)
            val writes = ArrayList<Map<String, Any?>>()
            writes.add(mapOf("delete" to "projects/$projectId/databases/(default)/documents/products/$productId"))
            for (d in depots) {
                val dId = (d.fields["depotId"] as? String)?.ifBlank { d.docId } ?: d.docId
                writes.add(
                    mapOf("delete" to "projects/$projectId/databases/(default)/documents/depot_inventory/${dId}__${productId}")
                )
            }
            writes.add(mapOf("delete" to "projects/$projectId/databases/(default)/documents/product_images/$productId"))
            commitWrites(writes, token)
        }
        updateSystemStatusCounts(token = token)
        return true
    }

    fun fetchProductImageBytes(productId: String): ByteArray? {
        val token = try {
            ensureFreshToken()
        } catch (_: Exception) {
            authToken
        } ?: return null
        return try {
            val doc = getDocOrNull("product_images/$productId", token) ?: return null
            val b64 = doc.fields["imageBase64"] as? String ?: return null
            Base64.getDecoder().decode(b64)
        } catch (_: Exception) {
            null
        }
    }

    fun uploadProductImage(productId: String, imageBytes: ByteArray, contentType: String): Product {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val now = System.currentTimeMillis()
        val b64 = Base64.getEncoder().encodeToString(imageBytes)
        patchDoc(
            "product_images/$productId",
            mapOf(
                "productId" to productId,
                "accountId" to acctId,
                "contentType" to contentType,
                "imageBase64" to b64,
                "sizeBytes" to b64.length,
                "updatedAt" to now
            ),
            token
        )
        val prodDoc = getDocOrNull("products/$productId", token)
        if (prodDoc != null) {
            val globalStock = roundQty((prodDoc.fields["totalGlobalStock"] as? Number)?.toDouble() ?: 0.0)
            patchDocFieldsMask(
                "products/$productId",
                mapOf("totalGlobalStock" to globalStock, "hasImage" to true, "updatedAt" to now),
                listOf("totalGlobalStock", "hasImage", "updatedAt"),
                token
            )
        }
        return fetchProducts().firstOrNull { it.productId == productId }
            ?: Product(productId = productId, categoryId = "", name = "Product", hasImage = true, updatedAtMs = now)
    }

    // =========================================================================
    // Transactions (Atomic BatchGet + Optimistic Lock Commit)
    // =========================================================================

    fun submitTransaction(
        txnType: CartMode,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        items: List<CartItem>,
        depotId: String? = null
    ): TransactionRecord {
        val cleanBill = billNumber.trim()
        val cleanChallan = challanNumber.trim()
        if (cleanBill.isEmpty() || cleanChallan.isEmpty()) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Bill Number and Challan Number are required")
        }
        if (items.isEmpty()) {
            throw WeldApiException(400, "VALIDATION_ERROR", "Cart is empty")
        }

        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val depots = listCollection("depots", token, acctId)
            .filter { (it.fields["active"] as? Boolean) != false }
        val resolvedDepotId = resolveDepotId(depotId, depots)
            ?: throw WeldApiException(400, "NO_DEPOT", "No active depot selected")
        val resolvedDepotName = depots.firstOrNull {
            ((it.fields["depotId"] as? String) ?: it.docId) == resolvedDepotId
        }?.fields?.get("name") as? String ?: "Main Depot"

        val sortedItems = items.sortedBy { it.product.productId }
        val cleanComment = comment?.trim()?.takeIf { it.isNotEmpty() }

        var lastError: Exception? = null
        for (attempt in 0..1) {
            try {
                return executeAtomicTransactionCommit(
                    token = token,
                    acctId = acctId,
                    txnType = txnType,
                    depotId = resolvedDepotId,
                    depotName = resolvedDepotName,
                    billNumber = cleanBill,
                    challanNumber = cleanChallan,
                    comment = cleanComment,
                    sortedItems = sortedItems
                )
            } catch (ex: WeldApiException) {
                if ((ex.statusCode == 400 || ex.statusCode == 409) && attempt == 0 && !ex.isInsufficientStock) {
                    lastError = ex
                    continue
                }
                throw ex
            }
        }
        throw lastError ?: WeldApiException(500, "COMMIT_FAILED", "Transaction failed")
    }

    @Suppress("UNCHECKED_CAST")
    private fun executeAtomicTransactionCommit(
        token: String,
        acctId: String,
        txnType: CartMode,
        depotId: String,
        depotName: String,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        sortedItems: List<CartItem>
    ): TransactionRecord {
        val docPaths = ArrayList<String>(sortedItems.size * 2)
        for (item in sortedItems) {
            val pId = item.product.productId
            docPaths.add("projects/$projectId/databases/(default)/documents/depot_inventory/${depotId}__${pId}")
            docPaths.add("projects/$projectId/databases/(default)/documents/products/$pId")
        }

        val batchResRaw = httpRaw(
            "$firestoreRoot:batchGet",
            method = "POST",
            body = WeldJson.encode(mapOf("documents" to docPaths)),
            bearer = token
        )
        val batchList = WeldJson.parseArray(batchResRaw)
        val foundByPath = HashMap<String, FirestoreDoc>()
        for (entry in batchList) {
            val map = entry as? Map<String, Any?> ?: continue
            val foundObj = map["found"] as? Map<String, Any?> ?: continue
            val doc = decodeFsDocument(foundObj)
            foundByPath[doc.name] = doc
        }

        val now = System.currentTimeMillis()
        val txnId = "txn_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
        val txnCode = generateTxnCode("WS")
        val writes = ArrayList<Map<String, Any?>>()
        val lineItems = ArrayList<TransactionLineItem>(sortedItems.size)
        val rawLineItems = ArrayList<Map<String, Any?>>(sortedItems.size)
        var totalUnits = 0.0

        for (item in sortedItems) {
            val pId = item.product.productId
            val invPath = "projects/$projectId/databases/(default)/documents/depot_inventory/${depotId}__${pId}"
            val prodPath = "projects/$projectId/databases/(default)/documents/products/$pId"
            val invDoc = foundByPath[invPath]
            val prodDoc = foundByPath[prodPath]
                ?: throw WeldApiException(404, "PRODUCT_NOT_FOUND", "Product ${item.product.name} not found")

            val prodFields = prodDoc.fields
            val prodName = prodFields["name"] as? String ?: item.product.name
            val stockBefore = roundQty((invDoc?.fields?.get("stockQuantity") as? Number)?.toDouble() ?: 0.0)
            val qty = roundQty(item.quantity)
            if (txnType == CartMode.SELL && stockBefore + 1e-6 < qty) {
                throw WeldApiException(
                    statusCode = 409,
                    errorCode = "INSUFFICIENT_STOCK",
                    message = "Insufficient stock in $depotName for $prodName: requested $qty, available $stockBefore",
                    productId = pId,
                    productName = prodName,
                    requestedQty = qty,
                    availableQty = stockBefore
                )
            }

            val stockAfter = roundQty(if (txnType == CartMode.ADD) stockBefore + qty else (stockBefore - qty).coerceAtLeast(0.0))
            val delta = roundQty(stockAfter - stockBefore)
            val prevGlobal = roundQty((prodFields["totalGlobalStock"] as? Number)?.toDouble() ?: 0.0)
            val nextGlobal = roundQty(prevGlobal + delta).coerceAtLeast(0.0)
            val minAlert = roundQty((prodFields["minStockAlert"] as? Number)?.toDouble() ?: item.product.minStockAlert)
            val hasImg = prodFields["hasImage"] as? Boolean ?: item.product.hasImage
            val catName = prodFields["categoryName"] as? String ?: item.product.categoryName
            val sku = prodFields["sku"] as? String ?: item.product.sku
            val unit = (prodFields["unit"] as? String)?.ifBlank { item.product.unit } ?: item.product.unit

            val invWrite = buildUpdateWrite(
                "depot_inventory/${depotId}__${pId}",
                mapOf(
                    "inventoryId" to "${depotId}__${pId}",
                    "accountId" to acctId,
                    "depotId" to depotId,
                    "productId" to pId,
                    "stockQuantity" to stockAfter,
                    "minStockAlert" to minAlert,
                    "updatedAt" to now
                )
            ).toMutableMap()
            invWrite["currentDocument"] = if (invDoc?.updateTime != null) {
                mapOf("updateTime" to invDoc.updateTime)
            } else {
                mapOf("exists" to false)
            }
            writes.add(invWrite)

            val prodUpdateWrite = linkedMapOf<String, Any?>(
                "update" to mapOf(
                    "name" to prodPath,
                    "fields" to encodeFsFields(
                        mapOf(
                            "totalGlobalStock" to nextGlobal,
                            "hasImage" to hasImg,
                            "updatedAt" to now
                        )
                    )
                ),
                "updateMask" to mapOf(
                    "fieldPaths" to listOf("totalGlobalStock", "hasImage", "updatedAt")
                )
            )
            if (prodDoc.updateTime != null) {
                prodUpdateWrite["currentDocument"] = mapOf("updateTime" to prodDoc.updateTime)
            }
            writes.add(prodUpdateWrite)

            totalUnits = roundQty(totalUnits + qty)
            lineItems.add(
                TransactionLineItem(
                    productId = pId,
                    productName = prodName,
                    categoryName = catName,
                    sku = sku,
                    unit = unit,
                    quantity = qty,
                    stockBefore = stockBefore,
                    stockAfter = stockAfter
                )
            )
            rawLineItems.add(
                mapOf(
                    "productId" to pId,
                    "productName" to prodName,
                    "categoryName" to catName,
                    "sku" to sku,
                    "unit" to unit,
                    "quantity" to qty,
                    "stockBefore" to stockBefore,
                    "stockAfter" to stockAfter
                )
            )
        }

        val actorUid = activeUserId ?: "operator"
        val actorUsername = activeUser?.username ?: "operator"
        writes.add(
            buildUpdateWrite(
                "transactions/$txnId",
                mapOf(
                    "txnId" to txnId,
                    "accountId" to acctId,
                    "transactionCode" to txnCode,
                    "txnType" to txnType.apiValue,
                    "depotId" to depotId,
                    "depotName" to depotName,
                    "billNumber" to billNumber,
                    "challanNumber" to challanNumber,
                    "comment" to comment,
                    "totalItems" to lineItems.size,
                    "totalUnits" to totalUnits,
                    "createdByUid" to actorUid,
                    "createdByUsername" to actorUsername,
                    "createdAt" to now,
                    "items" to rawLineItems
                )
            )
        )

        val logId = "log_${now.toString(36)}_${UUID.randomUUID().toString().take(4)}"
        writes.add(
            buildUpdateWrite(
                "audit_logs/$logId",
                mapOf(
                    "logId" to logId,
                    "accountId" to acctId,
                    "action" to "TRANSACTION_${txnType.apiValue}",
                    "actorUid" to actorUid,
                    "actorUsername" to actorUsername,
                    "entityType" to "TRANSACTION",
                    "entityId" to txnId,
                    "details" to "${txnType.apiValue} $totalUnits units in $depotName ($txnCode)",
                    "createdAt" to now
                )
            )
        )

        commitWrites(writes, token)
        updateSystemStatusCounts(token = token)

        return TransactionRecord(
            txnId = txnId,
            txnCode = txnCode,
            txnType = txnType,
            billNumber = billNumber,
            challanNumber = challanNumber,
            comment = comment,
            depotId = depotId,
            depotName = depotName,
            totalItems = lineItems.size,
            totalUnits = totalUnits,
            createdByUsername = actorUsername,
            createdAtMs = now,
            items = lineItems
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun fetchTransactions(
        typeFilter: CartMode? = null,
        query: String? = null,
        depotId: String? = null,
        limit: Int = 1000
    ): List<TransactionRecord> {
        val token = ensureFreshToken()
        val acctId = resolveAccountId(token)
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        return listCollection("transactions", token, acctId)
            .map { doc ->
                val f = doc.fields
                val rawItems = (f["items"] as? List<Any?>).orEmpty().mapNotNull { rawItem ->
                    val m = rawItem as? Map<String, Any?> ?: return@mapNotNull null
                    TransactionLineItem(
                        productId = m["productId"] as? String ?: "",
                        productName = m["productName"] as? String ?: "Item",
                        categoryName = m["categoryName"] as? String,
                        sku = m["sku"] as? String,
                        unit = (m["unit"] as? String)?.ifBlank { "Boxes" } ?: "Boxes",
                        quantity = roundQty((m["quantity"] as? Number)?.toDouble() ?: 0.0),
                        stockBefore = roundQty((m["stockBefore"] as? Number)?.toDouble() ?: 0.0),
                        stockAfter = roundQty((m["stockAfter"] as? Number)?.toDouble() ?: 0.0)
                    )
                }
                val txnId = (f["txnId"] as? String)?.ifBlank { doc.docId } ?: doc.docId
                TransactionRecord(
                    txnId = txnId,
                    txnCode = (f["transactionCode"] as? String)?.ifBlank { txnId } ?: txnId,
                    txnType = CartMode.fromApi(f["txnType"] as? String),
                    billNumber = f["billNumber"] as? String ?: "",
                    challanNumber = f["challanNumber"] as? String ?: "",
                    comment = (f["comment"] as? String)?.takeIf { it.isNotBlank() },
                    depotId = (f["depotId"] as? String)?.takeIf { it.isNotBlank() },
                    depotName = (f["depotName"] as? String)?.takeIf { it.isNotBlank() },
                    totalItems = (f["totalItems"] as? Number)?.toInt() ?: rawItems.size,
                    totalUnits = roundQty((f["totalUnits"] as? Number)?.toDouble() ?: rawItems.sumOf { it.quantity }),
                    createdByUsername = f["createdByUsername"] as? String ?: "operator",
                    createdAtMs = (f["createdAt"] as? Number)?.toLong() ?: 0L,
                    items = rawItems
                )
            }
            .filter { tx ->
                (depotId.isNullOrBlank() || tx.depotId == depotId) &&
                    (typeFilter == null || tx.txnType == typeFilter) &&
                    (q == null || listOfNotNull(
                        tx.txnCode,
                        tx.billNumber,
                        tx.challanNumber,
                        tx.comment,
                        tx.createdByUsername,
                        tx.depotName
                    ).any { it.lowercase().contains(q) } ||
                        tx.items.any { it.productName.lowercase().contains(q) })
            }
            .sortedByDescending { it.createdAtMs }
            .take(limit)
    }

    // =========================================================================
    // Internal Firestore Helpers
    // =========================================================================

    private fun ensureFreshToken(): String {
        val current = authToken
        val rToken = refreshToken
        val shouldRefresh = !rToken.isNullOrBlank() &&
            (current.isNullOrBlank() || (tokenExpiresAtMs > 0L && System.currentTimeMillis() >= tokenExpiresAtMs - 60_000L))
        if (shouldRefresh && rToken != null) {
            try {
                refreshIdTokenWith(rToken)
            } catch (_: Exception) {
                if (current.isNullOrBlank()) throw WeldApiException(401, "UNAUTHORIZED", "Session expired. Please sign in again.")
            }
        }
        return authToken ?: throw WeldApiException(401, "UNAUTHORIZED", "Please sign in first.")
    }

    private fun refreshIdTokenWith(rToken: String): String {
        val body = "grant_type=refresh_token&refresh_token=${URLEncoder.encode(rToken, StandardCharsets.UTF_8.name())}"
        val raw = httpRaw(
            "$secureTokenBase/token?key=$apiKey",
            method = "POST",
            body = body,
            bearer = null,
            contentType = "application/x-www-form-urlencoded"
        )
        val parsed = WeldJson.parseObject(raw)
        val newIdToken = parsed["id_token"] as? String
            ?: throw WeldApiException(401, "TOKEN_REFRESH_FAILED", "Unable to refresh session")
        val newRefresh = (parsed["refresh_token"] as? String)?.takeIf { it.isNotBlank() } ?: rToken
        val expSec = (parsed["expires_in"] as? String)?.toLongOrNull() ?: 3600L
        val expMs = System.currentTimeMillis() + expSec * 1000L

        authToken = newIdToken
        refreshToken = newRefresh
        tokenExpiresAtMs = expMs
        activeUser?.let { prev ->
            val updated = prev.copy(
                jwtToken = newIdToken,
                refreshToken = newRefresh,
                tokenExpiresAtMs = expMs
            )
            activeUser = updated
            onSessionUpdated?.invoke(updated)
        }
        return newIdToken
    }

    private fun fetchOrCreateUserProfile(
        uid: String,
        email: String,
        fallbackName: String,
        idToken: String,
        rToken: String?,
        expMs: Long
    ): UserProfile {
        val doc = getDocOrNull("users/$uid", idToken)
        if (doc != null) {
            return mapUserProfile(doc.fields, uid, idToken, rToken, expMs)
        }
        val now = System.currentTimeMillis()
        val username = emailToUsername(email)
        val fields = linkedMapOf<String, Any?>(
            "uid" to uid,
            "username" to username,
            "email" to email,
            "fullName" to fallbackName,
            "businessName" to "WeldStock Depot",
            "accountId" to "acct_$uid",
            "role" to "ROLE_OPERATOR",
            "active" to true,
            "createdAt" to now,
            "updatedAt" to now
        )
        patchDoc("users/$uid", fields, idToken)
        return mapUserProfile(fields, uid, idToken, rToken, expMs)
    }

    private fun mapUserProfile(
        fields: Map<String, Any?>,
        uid: String,
        idToken: String?,
        rToken: String?,
        expMs: Long
    ): UserProfile {
        val username = (fields["username"] as? String)?.takeIf { it.isNotBlank() } ?: "operator"
        return UserProfile(
            uid = (fields["uid"] as? String)?.ifBlank { uid } ?: uid,
            username = username,
            fullName = (fields["fullName"] as? String)?.ifBlank { username } ?: username,
            businessName = (fields["businessName"] as? String)?.takeIf { it.isNotBlank() },
            accountId = (fields["accountId"] as? String)?.takeIf { it.isNotBlank() },
            role = (fields["role"] as? String)?.ifBlank { "ROLE_OPERATOR" } ?: "ROLE_OPERATOR",
            jwtToken = idToken,
            refreshToken = rToken,
            tokenExpiresAtMs = expMs
        )
    }

    private fun mapProduct(
        doc: FirestoreDoc,
        depotStockMap: Map<String, Double>,
        depotId: String?,
        depotName: String?
    ): Product {
        val f = doc.fields
        val pId = (f["productId"] as? String)?.ifBlank { doc.docId } ?: doc.docId
        val stock = roundQty(depotStockMap[pId] ?: 0.0)
        val minAlert = roundQty((f["minStockAlert"] as? Number)?.toDouble() ?: 10.0)
        val globalStock = roundQty((f["totalGlobalStock"] as? Number)?.toDouble() ?: stock)
        return Product(
            productId = pId,
            categoryId = f["categoryId"] as? String ?: "",
            categoryName = f["categoryName"] as? String ?: "",
            name = f["name"] as? String ?: "Welding Product",
            sku = (f["sku"] as? String)?.takeIf { it.isNotBlank() },
            brand = (f["brand"] as? String)?.takeIf { it.isNotBlank() },
            sizeSpec = (f["sizeSpec"] as? String)?.takeIf { it.isNotBlank() },
            unit = (f["unit"] as? String)?.ifBlank { "Boxes" } ?: "Boxes",
            stockQuantity = stock,
            totalGlobalStock = globalStock,
            minStockAlert = minAlert,
            lowStock = stock <= minAlert,
            hasImage = f["hasImage"] as? Boolean ?: false,
            imageUrl = null,
            depotId = depotId,
            depotName = depotName,
            updatedAtMs = (f["updatedAt"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun loadDepotStockMap(depotId: String?, token: String, accountId: String): Map<String, Double> {
        if (depotId.isNullOrBlank()) return emptyMap()
        val invDocs = listCollection("depot_inventory", token, accountId)
        val out = HashMap<String, Double>(invDocs.size)
        for (doc in invDocs) {
            if ((doc.fields["depotId"] as? String) == depotId) {
                val pId = doc.fields["productId"] as? String ?: continue
                out[pId] = roundQty((doc.fields["stockQuantity"] as? Number)?.toDouble() ?: 0.0)
            }
        }
        return out
    }

    private fun resolveDepotId(requestedDepotId: String?, depots: List<FirestoreDoc>): String? {
        if (!requestedDepotId.isNullOrBlank() &&
            depots.any { ((it.fields["depotId"] as? String) ?: it.docId) == requestedDepotId }
        ) {
            return requestedDepotId
        }
        val def = depots.firstOrNull { (it.fields["defaultDepot"] as? Boolean) == true }
            ?: depots.firstOrNull()
        return def?.let { (it.fields["depotId"] as? String)?.ifBlank { it.docId } ?: it.docId }
    }

    private fun resolveAccountId(token: String): String {
        activeUser?.accountId?.takeIf { it.isNotBlank() }?.let { return it }
        val uid = activeUserId ?: throw WeldApiException(401, "UNAUTHORIZED", "Missing active user")
        val doc = getDocOrNull("users/$uid", token)
        val acctId = (doc?.fields?.get("accountId") as? String)?.takeIf { it.isNotBlank() }
            ?: throw WeldApiException(403, "NO_ACCOUNT", "User account assignment is missing")
        activeUser = activeUser?.copy(accountId = acctId)
        return acctId
    }

    private fun updateSystemStatusCounts(
        token: String
    ) {
        try {
            patchDoc(
                "system/status",
                mapOf(
                    "status" to "UP",
                    "database" to "Cloud Firestore (Spark)",
                    "updatedAt" to System.currentTimeMillis()
                ),
                token
            )
        } catch (_: Exception) {
        }
    }

    private fun listCollection(collectionName: String, token: String, accountId: String = resolveAccountId(token)): List<FirestoreDoc> {
        val queryPayload = WeldJson.encode(
            mapOf(
                "structuredQuery" to mapOf(
                    "from" to listOf(mapOf("collectionId" to collectionName)),
                    "where" to mapOf(
                        "fieldFilter" to mapOf(
                            "field" to mapOf("fieldPath" to "accountId"),
                            "op" to "EQUAL",
                            "value" to mapOf("stringValue" to accountId)
                        )
                    )
                )
            )
        )
        val raw = httpAuthorized("$firestoreRoot:runQuery", "POST", queryPayload, token)
        val entries = WeldJson.parseArray(raw)
        val docs = ArrayList<FirestoreDoc>(entries.size)
        for (entry in entries) {
            @Suppress("UNCHECKED_CAST")
            val row = entry as? Map<String, Any?> ?: continue
            @Suppress("UNCHECKED_CAST")
            val docObj = row["document"] as? Map<String, Any?> ?: continue
            docs.add(decodeFsDocument(docObj))
        }
        return docs
    }

    private fun getDocOrNull(relativePath: String, token: String): FirestoreDoc? {
        return try {
            val raw = httpAuthorized("$firestoreRoot/$relativePath", "GET", null, token)
            decodeFsDocument(WeldJson.parseObject(raw))
        } catch (ex: WeldApiException) {
            if (ex.statusCode == 404) null else throw ex
        }
    }

    private fun patchDoc(relativePath: String, fields: Map<String, Any?>, token: String): FirestoreDoc {
        val body = WeldJson.encode(mapOf("fields" to encodeFsFields(fields)))
        val raw = httpAuthorized("$firestoreRoot/$relativePath", "PATCH", body, token)
        return decodeFsDocument(WeldJson.parseObject(raw))
    }

    private fun patchDocFieldsMask(
        relativePath: String,
        fields: Map<String, Any?>,
        maskFields: List<String>,
        token: String
    ): FirestoreDoc {
        val maskQs = maskFields.joinToString("&") {
            "updateMask.fieldPaths=${URLEncoder.encode(it, StandardCharsets.UTF_8.name())}"
        }
        val body = WeldJson.encode(mapOf("fields" to encodeFsFields(fields)))
        val raw = httpAuthorized("$firestoreRoot/$relativePath?$maskQs", "PATCH", body, token)
        return decodeFsDocument(WeldJson.parseObject(raw))
    }

    private fun commitWrites(writes: List<Map<String, Any?>>, token: String) {
        if (writes.isEmpty()) return
        val chunks = writes.chunked(450)
        for (chunk in chunks) {
            val body = WeldJson.encode(mapOf("writes" to chunk))
            httpAuthorized("$firestoreRoot:commit", "POST", body, token)
        }
    }

    private fun buildUpdateWrite(relativePath: String, fields: Map<String, Any?>): Map<String, Any?> {
        return mapOf(
            "update" to mapOf(
                "name" to "projects/$projectId/databases/(default)/documents/$relativePath",
                "fields" to encodeFsFields(fields)
            )
        )
    }

    private fun generateTxnCode(prefix: String): String {
        val date = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(Instant.now())
        val suffix = UUID.randomUUID().toString().replace("-", "").uppercase().take(4)
        return "$prefix-$date-$suffix"
    }

    private fun httpAuthorized(urlStr: String, method: String, body: String?, token: String): String {
        return try {
            httpRaw(urlStr, method, body, token)
        } catch (ex: WeldApiException) {
            val rToken = refreshToken
            if (ex.statusCode == 401 && !rToken.isNullOrBlank()) {
                val fresh = refreshIdTokenWith(rToken)
                httpRaw(urlStr, method, body, fresh)
            } else {
                throw ex
            }
        }
    }

    private fun httpRaw(
        urlStr: String,
        method: String,
        body: String? = null,
        bearer: String? = null,
        contentType: String = "application/json; charset=utf-8"
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = method
            setRequestProperty("Accept", "application/json")
            if (method == "POST" || method == "PUT" || method == "PATCH") {
                setRequestProperty("Content-Type", contentType)
            }
            if (!bearer.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearer")
            }
        }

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
            throw parseGoogleApiError(code, responseBody)
        }
        return responseBody
    }

    private fun parseGoogleApiError(httpCode: Int, responseBody: String): WeldApiException {
        return try {
            val root = WeldJson.parseObject(responseBody)
            val errObj = (root["error"] as? Map<*, *>)
            val rawMsg = (errObj?.get("message") as? String)?.takeIf { it.isNotBlank() }
                ?: (root["message"] as? String)
                ?: "Firebase request failed with HTTP $httpCode"
            val statusStr = errObj?.get("status") as? String
            val friendlyMsg = when {
                rawMsg.contains("PERMISSION_DENIED", ignoreCase = true) || httpCode == 403 ->
                    "Permission denied by Cloud Firestore rules (Admin access may be required)."
                else -> rawMsg
            }
            WeldApiException(
                statusCode = if (httpCode == 403 && rawMsg.contains("UNAUTHENTICATED", true)) 401 else httpCode,
                errorCode = statusStr ?: rawMsg,
                message = friendlyMsg
            )
        } catch (_: Exception) {
            WeldApiException(httpCode, message = "HTTP $httpCode error")
        }
    }

    private fun mapAuthException(ex: WeldApiException): WeldApiException {
        val raw = ex.message.uppercase()
        return when {
            raw.contains("INVALID_LOGIN_CREDENTIALS") ||
                raw.contains("INVALID_PASSWORD") ||
                raw.contains("EMAIL_NOT_FOUND") ->
                WeldApiException(401, "INVALID_CREDENTIALS", "Invalid username or password.")
            raw.contains("EMAIL_EXISTS") ->
                WeldApiException(409, "USERNAME_EXISTS", "This username is already registered.")
            raw.contains("WEAK_PASSWORD") ->
                WeldApiException(400, "WEAK_PASSWORD", "Password must be at least 6 characters.")
            raw.contains("TOO_MANY_ATTEMPTS") ->
                WeldApiException(429, "RATE_LIMITED", "Too many attempts. Please wait a moment.")
            else -> ex
        }
    }
}
