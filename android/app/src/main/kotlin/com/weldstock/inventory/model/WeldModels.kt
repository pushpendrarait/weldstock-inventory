package com.weldstock.inventory.model

enum class CartMode(
    val apiValue: String,
    val shortLabel: String,
    val fullLabel: String,
    val symbol: String
) {
    ADD(
        apiValue = "ADD",
        shortLabel = "+ ADD",
        fullLabel = "Add to Inventory (+)",
        symbol = "+"
    ),
    SELL(
        apiValue = "SELL",
        shortLabel = "- SELL",
        fullLabel = "Sell / Check Out (-)",
        symbol = "-"
    );

    companion object {
        fun fromApi(raw: String?): CartMode = when (raw?.trim()?.uppercase()) {
            "SELL", "OUT", "CHECKOUT", "REMOVE" -> SELL
            else -> ADD
        }
    }
}

fun roundQty(raw: Double): Double {
    if (raw.isNaN() || raw.isInfinite()) return 0.0
    return kotlin.math.round(raw * 10000.0) / 10000.0
}

fun formatQty(raw: Double): String {
    val r = roundQty(raw)
    val whole = r.toLong()
    return if (kotlin.math.abs(r - whole.toDouble()) < 1e-6) {
        whole.toString()
    } else {
        val formatted = String.format(java.util.Locale.US, "%.4f", r)
        formatted.trimEnd('0').trimEnd('.')
    }
}

data class UserProfile(
    val uid: String,
    val username: String,
    val fullName: String,
    val businessName: String? = null,
    val accountId: String? = null,
    val role: String = "ROLE_OPERATOR",
    val jwtToken: String? = null,
    val refreshToken: String? = null,
    val tokenExpiresAtMs: Long = 0L
) {
    val isAdmin: Boolean
        get() = role.contains("ADMIN", ignoreCase = true)
}

data class AuthResult(
    val token: String,
    val user: UserProfile
)

data class HealthStatus(
    val status: String,
    val service: String,
    val hosting: String,
    val runtime: String,
    val database: String,
    val dbConnected: Boolean,
    val depotsCount: Long = 0L,
    val categoriesCount: Long = 0L,
    val productsCount: Long = 0L,
    val transactionsCount: Long = 0L,
    val latencyMs: Long = 0L,
    val url: String = "",
    val isOnline: Boolean = false,
    val message: String? = null,
    val timestampMs: Long = 0L
)

data class Depot(
    val depotId: String,
    val name: String,
    val code: String = "",
    val location: String = "",
    val defaultDepot: Boolean = false,
    val displayOrder: Int = 0,
    val productCount: Int = 0,
    val totalStock: Double = 0.0,
    val lowStockCount: Int = 0
)

data class Category(
    val categoryId: String,
    val name: String,
    val description: String = "",
    val iconKey: String = "electrode",
    val accentColorHex: String = "#0C831F",
    val displayOrder: Int = 0,
    val productCount: Int = 0,
    val lowStockCount: Int = 0,
    val totalUnits: Double = 0.0
)

data class Product(
    val productId: String,
    val categoryId: String,
    val categoryName: String = "",
    val name: String,
    val sku: String? = null,
    val brand: String? = null,
    val sizeSpec: String? = null,
    val unit: String = "Boxes",
    val stockQuantity: Double = 0.0,
    val totalGlobalStock: Double = stockQuantity,
    val minStockAlert: Double = 10.0,
    val lowStock: Boolean = stockQuantity <= minStockAlert,
    val hasImage: Boolean = false,
    val imageUrl: String? = null,
    val depotId: String? = null,
    val depotName: String? = null,
    val updatedAtMs: Long = 0L
) {
    val isOutOfStock: Boolean get() = stockQuantity <= 0.0
    val isLowStock: Boolean get() = lowStock || stockQuantity <= minStockAlert
}

data class CartItem(
    val product: Product,
    val quantity: Double
)

data class PendingCartSwitch(
    val product: Product,
    val targetMode: CartMode,
    val quantity: Double
)

data class TransactionLineItem(
    val productId: String,
    val productName: String,
    val categoryName: String? = null,
    val sku: String? = null,
    val unit: String = "Boxes",
    val quantity: Double,
    val stockBefore: Double,
    val stockAfter: Double
)

data class TransactionRecord(
    val txnId: String,
    val txnCode: String,
    val txnType: CartMode,
    val billNumber: String,
    val challanNumber: String,
    val comment: String? = null,
    val depotId: String? = null,
    val depotName: String? = null,
    val totalItems: Int,
    val totalUnits: Double,
    val createdByUsername: String,
    val createdAtMs: Long,
    val createdAtText: String? = null,
    val items: List<TransactionLineItem> = emptyList()
)

class WeldApiException(
    val statusCode: Int,
    val errorCode: String? = null,
    override val message: String,
    val productId: String? = null,
    val productName: String? = null,
    val requestedQty: Double? = null,
    val availableQty: Double? = null
) : RuntimeException(message) {
    val isInsufficientStock: Boolean
        get() = statusCode == 409 && (errorCode == "INSUFFICIENT_STOCK" || message.contains("Insufficient", ignoreCase = true))

    val isUnauthorized: Boolean
        get() = statusCode == 401
}
