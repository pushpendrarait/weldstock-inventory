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
    val apiClient: WeldApiClient = WeldApiClient(prefs?.getBackendUrl() ?: WeldApiClient.RENDER_PROD_URL),
    val cartManager: CartStateManager = CartStateManager()
) {
    val imageCache = ProductImageCache(apiClient)

    private val _backendUrl = MutableStateFlow(apiClient.baseUrl)
    val backendUrl: StateFlow<String> = _backendUrl.asStateFlow()

    private val _isBackendConnected = MutableStateFlow(false)
    val isBackendConnected: StateFlow<Boolean> = _isBackendConnected.asStateFlow()

    private val _healthStatus = MutableStateFlow<HealthStatus?>(null)
    val healthStatus: StateFlow<HealthStatus?> = _healthStatus.asStateFlow()

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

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
            apiClient.authToken = savedUser.jwtToken
            apiClient.activeUserId = savedUser.uid
            _currentUser.value = savedUser
        }

        // Pre-warm Render container & verify connectivity
        checkHealth()

        if (_currentUser.value != null) {
            val meResult = apiClient.fetchMe()
            if (meResult.isSuccess) {
                val fresh = meResult.getOrThrow().copy(jwtToken = apiClient.authToken)
                _currentUser.value = fresh
                prefs?.saveSession(fresh)
                refreshCatalog()
                refreshLedger()
            } else {
                val err = meResult.exceptionOrNull()
                if (err is WeldApiException && err.isUnauthorized) {
                    logout()
                } else {
                    // Server might still be waking up; attempt catalog load or leave user ready to retry
                    refreshCatalog()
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
            _currentUser.value = auth.user
            prefs?.saveSession(auth.user)
            _isBackendConnected.value = true
            refreshCatalog()
            refreshLedger()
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
            _currentUser.value = auth.user
            prefs?.saveSession(auth.user)
            _isBackendConnected.value = true
            refreshCatalog()
            refreshLedger()
        }
        return res
    }

    suspend fun logout() {
        apiClient.clearAuth()
        prefs?.clearSession()
        cartManager.clear()
        imageCache.clear()
        _currentUser.value = null
        _categories.value = emptyList()
        _products.value = emptyList()
        _transactions.value = emptyList()
        _catalogError.value = null
    }

    suspend fun refreshCatalog() {
        _isCatalogLoading.value = true
        _catalogError.value = null
        val catResult = apiClient.fetchCategories()
        val prodResult = apiClient.fetchProducts()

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

        val err = prodResult.exceptionOrNull() ?: catResult.exceptionOrNull()
        if (err != null) {
            if (err is WeldApiException && err.isUnauthorized) {
                logout()
            } else {
                _catalogError.value = err.message ?: "Failed to load inventory catalog"
            }
        }
        _isCatalogLoading.value = false
    }

    suspend fun refreshLedger(typeFilter: CartMode? = null, query: String? = null) {
        _isLedgerLoading.value = true
        val res = apiClient.fetchTransactions(typeFilter = typeFilter, query = query)
        if (res.isSuccess) {
            _transactions.value = res.getOrThrow()
        } else {
            val err = res.exceptionOrNull()
            if (err is WeldApiException && err.isUnauthorized) {
                logout()
            }
        }
        _isLedgerLoading.value = false
    }

    suspend fun createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String?,
        sizeSpec: String?,
        sku: String?,
        unit: String,
        openingStock: Int,
        minStockAlert: Int,
        imageBytes: ByteArray?
    ): Result<Product> {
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
            imageBytes = imageBytes
        )
        if (result.isSuccess) {
            val created = result.getOrThrow()
            if (imageBytes != null && created.hasImage) {
                imageCache.putPreviewBytes(created.productId, created.updatedAtMs, imageBytes)
            }
            refreshCatalog()
            if (openingStock > 0) {
                refreshLedger()
            }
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

        val result = apiClient.submitTransaction(
            txnType = activeMode,
            billNumber = billNumber,
            challanNumber = challanNumber,
            comment = comment,
            items = cartState.itemList
        )

        if (result.isSuccess) {
            cartManager.clear()
            refreshCatalog()
            refreshLedger()
        } else {
            val err = result.exceptionOrNull()
            if (err is WeldApiException && err.isInsufficientStock) {
                // Immediately refresh catalog so live stock counts update for operator
                refreshCatalog()
            }
        }
        return result
    }
}
