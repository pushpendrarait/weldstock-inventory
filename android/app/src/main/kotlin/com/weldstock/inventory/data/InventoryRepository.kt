package com.weldstock.inventory.data

import com.weldstock.inventory.model.*
import com.weldstock.inventory.network.WeldApiClient
import com.weldstock.inventory.state.CartStateManager
import com.weldstock.inventory.util.ProductImageCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class InventoryRepository(
    private val prefs: SessionPreferences? = null,
    val apiClient: WeldApiClient = WeldApiClient(prefs?.getBackendUrl() ?: WeldApiClient.FIREBASE_SPARK_URL),
    val cartManager: CartStateManager = CartStateManager()
) {
    val imageCache = ProductImageCache(apiClient)

    init {
        apiClient.onSessionUpdated = { refreshed ->
            prefs?.saveSession(refreshed)
            _currentUser.value = refreshed
        }
    }

    private val _backendUrl = MutableStateFlow(apiClient.baseUrl)
    val backendUrl: StateFlow<String> = _backendUrl.asStateFlow()

    private val _isBackendConnected = MutableStateFlow(false)
    val isBackendConnected: StateFlow<Boolean> = _isBackendConnected.asStateFlow()

    private val _healthStatus = MutableStateFlow<HealthStatus?>(null)
    val healthStatus: StateFlow<HealthStatus?> = _healthStatus.asStateFlow()

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _depots = MutableStateFlow<List<Depot>>(emptyList())
    val depots: StateFlow<List<Depot>> = _depots.asStateFlow()

    private val _selectedDepot = MutableStateFlow<Depot?>(null)
    val selectedDepot: StateFlow<Depot?> = _selectedDepot.asStateFlow()

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products: StateFlow<List<Product>> = _products.asStateFlow()

    private val _transactions = MutableStateFlow<List<TransactionRecord>>(emptyList())
    val transactions: StateFlow<List<TransactionRecord>> = _transactions.asStateFlow()

    private val _isCatalogLoading = MutableStateFlow(false)
    val isCatalogLoading: StateFlow<Boolean> = _isCatalogLoading.asStateFlow()

    private val _isLedgerLoading = MutableStateFlow(false)
    val isLedgerLoading: StateFlow<Boolean> = _isLedgerLoading.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    suspend fun initializeSession() {
        val savedUrl = prefs?.getBackendUrl()
        if (!savedUrl.isNullOrBlank()) {
            apiClient.baseUrl = savedUrl
            _backendUrl.value = apiClient.baseUrl
        }

        val savedUser = prefs?.loadSession()
        if (savedUser != null && !savedUser.jwtToken.isNullOrBlank()) {
            apiClient.restoreSession(savedUser)
            _currentUser.value = savedUser
        }

        checkHealth()

        if (_currentUser.value != null) {
            val meResult = apiClient.fetchMe()
            if (meResult.isSuccess) {
                val prev = _currentUser.value
                val fresh = meResult.getOrThrow().copy(
                    jwtToken = apiClient.authToken,
                    refreshToken = meResult.getOrThrow().refreshToken ?: prev?.refreshToken,
                    tokenExpiresAtMs = if (meResult.getOrThrow().tokenExpiresAtMs > 0L) {
                        meResult.getOrThrow().tokenExpiresAtMs
                    } else {
                        prev?.tokenExpiresAtMs ?: 0L
                    }
                )
                apiClient.restoreSession(fresh)
                _currentUser.value = fresh
                prefs?.saveSession(fresh)
            } else {
                val err = meResult.exceptionOrNull()
                if (err is WeldApiException && err.isUnauthorized) {
                    logout()
                }
            }
        }
    }

    suspend fun checkHealth(customUrl: String? = null): HealthStatus? {
        if (!customUrl.isNullOrBlank()) {
            val clean = WeldApiClient.normalizeBaseUrl(customUrl)
            if (clean.isNotEmpty()) {
                apiClient.baseUrl = clean
                _backendUrl.value = clean
                prefs?.saveBackendUrl(clean)
            }
        }
        val status = apiClient.checkHealth(apiClient.baseUrl)
        _healthStatus.value = status
        _isBackendConnected.value = status?.isOnline == true
        return status
    }

    suspend fun updateBackendUrl(newUrl: String): HealthStatus? {
        val clean = WeldApiClient.normalizeBaseUrl(newUrl)
        if (clean.isEmpty()) return null
        apiClient.baseUrl = clean
        _backendUrl.value = clean
        prefs?.saveBackendUrl(clean)
        imageCache.clear()
        return checkHealth(clean)
    }

    suspend fun login(username: String, password: String): Result<AuthResult> {
        val res = apiClient.login(username, password)
        if (res.isSuccess) {
            val auth = res.getOrThrow()
            prefs?.saveSession(auth.user)
            _isBackendConnected.value = true
            _currentUser.value = auth.user
        }
        return res
    }

    suspend fun register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ): Result<AuthResult> {
        val res = apiClient.register(fullName, businessName, username, password)
        if (res.isSuccess) {
            val auth = res.getOrThrow()
            prefs?.saveSession(auth.user)
            _isBackendConnected.value = true
            _currentUser.value = auth.user
        }
        return res
    }

    suspend fun logout() {
        apiClient.clearAuth()
        prefs?.clearSession()
        cartManager.clear()
        imageCache.clear()
        _currentUser.value = null
        _depots.value = emptyList()
        _selectedDepot.value = null
        _categories.value = emptyList()
        _products.value = emptyList()
        _transactions.value = emptyList()
        _catalogError.value = null
    }

    suspend fun refreshCatalog(depotIdOverride: String? = null) {
        _isCatalogLoading.value = true
        _catalogError.value = null
        try {
            val depotResult = apiClient.fetchDepots()
            val desiredDepotId = depotIdOverride ?: _selectedDepot.value?.depotId ?: prefs?.getSelectedDepotId()
            var resolvedDepotId = desiredDepotId

            if (depotResult.isSuccess) {
                val list = depotResult.getOrThrow()
                _depots.value = list
                val matched = list.firstOrNull { it.depotId == desiredDepotId }
                    ?: list.firstOrNull { it.defaultDepot }
                    ?: list.firstOrNull()
                _selectedDepot.value = matched
                resolvedDepotId = matched?.depotId
                if (resolvedDepotId != null) {
                    prefs?.saveSelectedDepotId(resolvedDepotId)
                }
                _isBackendConnected.value = true
            }

            val catResult = apiClient.fetchCategories(depotId = resolvedDepotId)
            val prodResult = apiClient.fetchProducts(depotId = resolvedDepotId)

            if (catResult.isSuccess) {
                _categories.value = catResult.getOrThrow()
                _isBackendConnected.value = true
            }
            if (prodResult.isSuccess) {
                val latest = prodResult.getOrThrow()
                _products.value = latest
                cartManager.refreshProducts(latest)
                _isBackendConnected.value = true
            }

            val err = prodResult.exceptionOrNull() ?: catResult.exceptionOrNull() ?: depotResult.exceptionOrNull()
            if (err != null) {
                if (err is WeldApiException && err.isUnauthorized) {
                    logout()
                } else {
                    _catalogError.value = err.message ?: "Failed to load inventory catalog"
                }
            }
        } finally {
            _isCatalogLoading.value = false
        }
    }

    suspend fun selectDepot(depot: Depot, clearCart: Boolean = true) {
        if (clearCart) {
            cartManager.clear()
        }
        _selectedDepot.value = depot
        prefs?.saveSelectedDepotId(depot.depotId)
        refreshCatalog(depot.depotId)
    }

    suspend fun createDepot(
        name: String,
        code: String?,
        location: String?
    ): Result<Depot> {
        val result = apiClient.createDepot(name, code, location)
        if (result.isSuccess) {
            val created = result.getOrThrow()
            refreshCatalog(created.depotId)
        }
        return result
    }

    suspend fun refreshLedger(
        typeFilter: CartMode? = null,
        query: String? = null,
        depotId: String? = null
    ) {
        _isLedgerLoading.value = true
        try {
            val res = apiClient.fetchTransactions(typeFilter = typeFilter, query = query, depotId = depotId)
            if (res.isSuccess) {
                _transactions.value = res.getOrThrow()
            } else {
                val err = res.exceptionOrNull()
                if (err is WeldApiException && err.isUnauthorized) {
                    logout()
                }
            }
        } finally {
            _isLedgerLoading.value = false
        }
    }

    suspend fun createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String?,
        sizeSpec: String?,
        sku: String?,
        unit: String,
        openingStock: Double,
        minStockAlert: Double,
        imageBytes: ByteArray?
    ): Result<Product> {
        val activeDepotId = _selectedDepot.value?.depotId
        val result = apiClient.createProduct(
            categoryId = categoryId,
            newCategoryName = newCategoryName,
            name = name,
            brand = brand,
            sizeSpec = sizeSpec,
            sku = sku,
            unit = unit,
            openingStock = openingStock,
            minStockAlert = minStockAlert,
            depotId = activeDepotId,
            imageBytes = imageBytes
        )
        if (result.isSuccess) {
            val created = result.getOrThrow()
            if (imageBytes != null && created.hasImage) {
                imageCache.putPreviewBytes(created.productId, created.updatedAtMs, imageBytes)
            }
            refreshCatalog(activeDepotId)
            if (openingStock > 0.0) {
                refreshLedger()
            }
        }
        return result
    }

    suspend fun updateProduct(
        productId: String,
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String?,
        sizeSpec: String?,
        sku: String?,
        unit: String,
        stockQuantity: Double?,
        minStockAlert: Double,
        imageBytes: ByteArray?,
        removeImage: Boolean
    ): Result<Product> {
        val activeDepotId = _selectedDepot.value?.depotId
        val result = apiClient.updateProduct(
            productId = productId,
            categoryId = categoryId,
            newCategoryName = newCategoryName,
            name = name,
            brand = brand,
            sizeSpec = sizeSpec,
            sku = sku,
            unit = unit,
            depotId = activeDepotId,
            stockQuantity = stockQuantity,
            minStockAlert = minStockAlert,
            imageBytes = imageBytes,
            removeImage = removeImage
        )
        if (result.isSuccess) {
            val updated = result.getOrThrow()
            if (removeImage) {
                imageCache.evict(productId)
            } else if (imageBytes != null && updated.hasImage) {
                imageCache.putPreviewBytes(updated.productId, updated.updatedAtMs, imageBytes)
            }
            refreshCatalog(activeDepotId)
        }
        return result
    }

    suspend fun deleteProduct(productId: String): Result<Boolean> {
        val activeDepotId = _selectedDepot.value?.depotId
        val result = apiClient.deleteProduct(productId)
        if (result.isSuccess) {
            cartManager.removeItem(productId)
            imageCache.evict(productId)
            refreshCatalog(activeDepotId)
        }
        return result
    }

    suspend fun submitCheckout(
        billNumber: String,
        challanNumber: String,
        comment: String?
    ): Result<TransactionRecord> {
        val cartState = cartManager.state.value
        val activeMode = cartState.mode ?: return Result.failure(IllegalStateException("Cart is empty"))
        if (cartState.items.isEmpty()) {
            return Result.failure(IllegalStateException("Cart has no items"))
        }

        val activeDepotId = _selectedDepot.value?.depotId
        val result = apiClient.submitTransaction(
            txnType = activeMode,
            billNumber = billNumber,
            challanNumber = challanNumber,
            comment = comment,
            items = cartState.itemList,
            depotId = activeDepotId
        )

        if (result.isSuccess) {
            cartManager.clear()
            refreshCatalog(activeDepotId)
            refreshLedger()
        } else {
            val err = result.exceptionOrNull()
            if (err is WeldApiException && err.isInsufficientStock) {
                refreshCatalog(activeDepotId)
            }
        }
        return result
    }
}
