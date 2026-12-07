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

data class UserProfile(
    val uid: String,
    val username: String,
    val fullName: String,
    val businessName: String? = null,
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
    val totalStock: Int = 0,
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
    val totalUnits: Int = 0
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
    val stockQuantity: Int = 0,
    val totalGlobalStock: Int = stockQuantity,
    val minStockAlert: Int = 10,
    val lowStock: Boolean = stockQuantity <= minStockAlert,
    val hasImage: Boolean = false,
    val imageUrl: String? = null,
    val depotId: String? = null,
    val depotName: String? = null,
    val updatedAtMs: Long = 0L
) {
    val isOutOfStock: Boolean get() = stockQuantity <= 0
    val isLowStock: Boolean get() = lowStock || stockQuantity <= minStockAlert
}

data class CartItem(
    val product: Product,
    val quantity: Int
)

data class PendingCartSwitch(
    val product: Product,
    val targetMode: CartMode,
    val quantity: Int
)

data class TransactionLineItem(
    val productId: String,
    val productName: String,
    val categoryName: String? = null,
    val sku: String? = null,
    val unit: String = "Boxes",
    val quantity: Int,
    val stockBefore: Int,
    val stockAfter: Int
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
    val totalUnits: Int,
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
    val requestedQty: Int? = null,
    val availableQty: Int? = null
) : RuntimeException(message) {
    val isInsufficientStock: Boolean
        get() = statusCode == 409 && (errorCode == "INSUFFICIENT_STOCK" || message.contains("Insufficient", ignoreCase = true))

    val isUnauthorized: Boolean
        get() = statusCode == 401
}
