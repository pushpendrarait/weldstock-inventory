package com.weldstock.inventory.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.data.SessionPreferences
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.TransactionRecord
import com.weldstock.inventory.state.AddToCartOutcome
import com.weldstock.inventory.ui.components.*
import com.weldstock.inventory.ui.theme.*
import kotlinx.coroutines.launch

private data class QtyDialogTarget(
    val product: Product,
    val mode: CartMode,
    val initialQty: Int
)

@Composable
fun MainAppContainer() {
    val context = LocalContext.current
    val repository = remember {
        InventoryRepository(prefs = SessionPreferences(context))
    }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val currentUser by repository.currentUser.collectAsState()
    val isBackendConnected by repository.isBackendConnected.collectAsState()
    val categories by repository.categories.collectAsState()
    val products by repository.products.collectAsState()
    val transactions by repository.transactions.collectAsState()
    val isCatalogLoading by repository.isCatalogLoading.collectAsState()
    val isLedgerLoading by repository.isLedgerLoading.collectAsState()
    val catalogError by repository.catalogError.collectAsState()
    val cartState by repository.cartManager.state.collectAsState()

    var selectedTab by remember { mutableStateOf(0) } // 0: Categories, 1: Cart, 2: Ledger
    var browsingCategoryProducts by remember { mutableStateOf(false) }
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }

    var showServerDialog by remember { mutableStateOf(false) }
    var showAddProductSheet by remember { mutableStateOf(false) }
    var detailProduct by remember { mutableStateOf<Product?>(null) }
    var qtyDialogTarget by remember { mutableStateOf<QtyDialogTarget?>(null) }
    var latestReceipt by remember { mutableStateOf<TransactionRecord?>(null) }

    LaunchedEffect(Unit) {
        repository.initializeSession()
    }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null) {
            repository.refreshCatalog()
            repository.refreshLedger()
        }
    }

    fun showToast(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    fun handleAddOrSell(product: Product, mode: CartMode, delta: Int = 1) {
        if (mode == CartMode.SELL) {
            if (product.stockQuantity <= 0) {
                showToast("${product.name} is out of stock")
                return
            }
            val currentInCart = if (cartState.mode == CartMode.SELL) cartState.quantityFor(product.productId) else 0
            if (currentInCart + delta > product.stockQuantity) {
                showToast("Max available stock is ${product.stockQuantity} ${product.unit}")
                return
            }
        }
        when (val outcome = repository.cartManager.addOrIncrement(product, mode, delta)) {
            is AddToCartOutcome.Updated -> {
                showToast("${product.name}: ${mode.symbol}${outcome.newQuantity} ${product.unit} in cart")
            }
            is AddToCartOutcome.ModeConflict -> {
                // ModeConflictDialog opens automatically via cartState.pendingSwitch
            }
        }
    }

    fun handleExactQty(product: Product, mode: CartMode, qty: Int) {
        when (repository.cartManager.setExactQuantity(product, mode, qty)) {
            is AddToCartOutcome.Updated -> {
                showToast("${product.name} set to ${mode.symbol}$qty ${product.unit}")
            }
            is AddToCartOutcome.ModeConflict -> {
                // ModeConflictDialog opens automatically
            }
        }
    }

    if (currentUser == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            AuthScreen(
                repository = repository,
                onOpenServerSettings = { showServerDialog = true }
            )
            if (showServerDialog) {
                BackendSettingsDialog(
                    repository = repository,
                    onDismiss = { showServerDialog = false }
                )
            }
        }
        return
    }

    val activeUser = currentUser!!
    val categoryById = remember(categories) { categories.associateBy { it.categoryId } }

    Scaffold(
        containerColor = MarketBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            WeldTopBar(
                user = activeUser,
                isServerOnline = isBackendConnected,
                onAddProductClick = { showAddProductSheet = true },
                onServerSettingsClick = { showServerDialog = true },
                onLogoutClick = {
                    scope.launch {
                        browsingCategoryProducts = false
                        selectedCategoryFilter = null
                        selectedTab = 0
                        repository.logout()
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = CardWhite) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = CardBorder, thickness = 1.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomNavTab(
                            label = "Categories",
                            selected = selectedTab == 0,
                            badgeText = null,
                            badgeColor = BrandEmerald,
                            icon = { tint -> WeldIconGrid(tint = tint, size = 20.dp) },
                            onClick = {
                                if (selectedTab == 0) {
                                    browsingCategoryProducts = false
                                    selectedCategoryFilter = null
                                } else {
                                    selectedTab = 0
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        val cartBadge = if (cartState.isEmpty) null else {
                            "${cartState.mode?.symbol ?: ""}${cartState.distinctItemCount}"
                        }
                        val cartBadgeColor = if (cartState.mode == CartMode.SELL) SellCrimson else BrandEmerald
                        BottomNavTab(
                            label = "Cart",
                            selected = selectedTab == 1,
                            badgeText = cartBadge,
                            badgeColor = cartBadgeColor,
                            icon = { tint -> WeldIconCart(tint = tint, size = 20.dp) },
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.weight(1f)
                        )

                        BottomNavTab(
                            label = "Ledger",
                            selected = selectedTab == 2,
                            badgeText = if (transactions.isNotEmpty()) "${transactions.size}" else null,
                            badgeColor = ElectricBlue,
                            icon = { tint -> WeldIconLedger(tint = tint, size = 20.dp) },
                            onClick = {
                                selectedTab = 2
                                scope.launch { repository.refreshLedger() }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> {
                    if (browsingCategoryProducts) {
                        CategoryProductsScreen(
                            categories = categories,
                            products = products,
                            selectedCategoryId = selectedCategoryFilter,
                            cartState = cartState,
                            imageCache = repository.imageCache,
                            onBack = {
                                browsingCategoryProducts = false
                                selectedCategoryFilter = null
                            },
                            onSelectCategoryId = { selectedCategoryFilter = it },
                            onOpenAddProduct = { showAddProductSheet = true },
                            onOpenProductDetail = { detailProduct = it },
                            onAddProductTap = { handleAddOrSell(it, CartMode.ADD, 1) },
                            onSellProductTap = { handleAddOrSell(it, CartMode.SELL, 1) },
                            onIncrementCart = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                handleAddOrSell(prod, mode, 1)
                            },
                            onDecrementCart = { prod ->
                                val nextQty = cartState.quantityFor(prod.productId) - 1
                                repository.cartManager.updateItemQuantity(prod.productId, nextQty)
                            },
                            onQuantityBadgeClick = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                qtyDialogTarget = QtyDialogTarget(
                                    product = prod,
                                    mode = mode,
                                    initialQty = cartState.quantityFor(prod.productId)
                                )
                            }
                        )
                    } else {
                        HomeScreen(
                            categories = categories,
                            products = products,
                            cartState = cartState,
                            isLoading = isCatalogLoading,
                            errorMessage = catalogError,
                            imageCache = repository.imageCache,
                            onRefresh = { scope.launch { repository.refreshCatalog() } },
                            onOpenAddProduct = { showAddProductSheet = true },
                            onSelectCategory = { cat ->
                                selectedCategoryFilter = cat.categoryId
                                browsingCategoryProducts = true
                            },
                            onOpenLowStockFilter = {
                                selectedCategoryFilter = LOW_STOCK_FILTER_ID
                                browsingCategoryProducts = true
                            },
                            onOpenProductDetail = { detailProduct = it },
                            onAddProductTap = { handleAddOrSell(it, CartMode.ADD, 1) },
                            onSellProductTap = { handleAddOrSell(it, CartMode.SELL, 1) },
                            onIncrementCart = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                handleAddOrSell(prod, mode, 1)
                            },
                            onDecrementCart = { prod ->
                                val nextQty = cartState.quantityFor(prod.productId) - 1
                                repository.cartManager.updateItemQuantity(prod.productId, nextQty)
                            },
                            onQuantityBadgeClick = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                qtyDialogTarget = QtyDialogTarget(
                                    product = prod,
                                    mode = mode,
                                    initialQty = cartState.quantityFor(prod.productId)
                                )
                            }
                        )
                    }
                }
                1 -> {
                    CartCheckoutScreen(
                        cartState = cartState,
                        repository = repository,
                        onBrowseCategories = { selectedTab = 0 },
                        onUpdateQuantity = { productId, qty ->
                            val item = cartState.items[productId]
                            if (item != null && cartState.mode == CartMode.SELL && qty > item.product.stockQuantity) {
                                showToast("Max available stock is ${item.product.stockQuantity} ${item.product.unit}")
                            } else {
                                repository.cartManager.updateItemQuantity(productId, qty)
                            }
                        },
                        onRemoveItem = { repository.cartManager.removeItem(it) },
                        onQuantityBadgeClick = { item ->
                            val mode = cartState.mode ?: CartMode.ADD
                            qtyDialogTarget = QtyDialogTarget(
                                product = item.product,
                                mode = mode,
                                initialQty = item.quantity
                            )
                        },
                        onSwitchModeUniformly = { targetMode ->
                            val violations = repository.cartManager.switchCartModeUniformly(targetMode)
                            if (violations.isNotEmpty()) {
                                showToast("${violations.size} item(s) exceed available stock for SELL")
                            }
                        },
                        onClearCart = { repository.cartManager.clear() },
                        onTransactionSuccess = { record -> latestReceipt = record }
                    )
                }
                2 -> {
                    LedgerScreen(
                        transactions = transactions,
                        isLoading = isLedgerLoading,
                        hasCartItems = !cartState.isEmpty,
                        onRefresh = { type, q ->
                            scope.launch { repository.refreshLedger(type, q) }
                        }
                    )
                }
            }

            // Sticky Instamart-Style Cart Bar above bottom navigation when outside Cart tab
            if (selectedTab != 1 && !cartState.isEmpty) {
                StickyCartBar(
                    cartState = cartState,
                    onOpenCart = { selectedTab = 1 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    // Add New Product Sheet
    if (showAddProductSheet) {
        AddProductSheet(
            categories = categories,
            preselectedCategoryId = selectedCategoryFilter?.takeIf { it != LOW_STOCK_FILTER_ID },
            repository = repository,
            onDismiss = { showAddProductSheet = false },
            onProductCreated = { created ->
                showAddProductSheet = false
                selectedCategoryFilter = created.categoryId
                browsingCategoryProducts = true
                selectedTab = 0
                showToast("Added \"${created.name}\" (${created.stockQuantity} ${created.unit})")
            }
        )
    }

    // Product Detail & Bulk Qty Sheet
    detailProduct?.let { prod ->
        ProductDetailSheet(
            product = prod,
            category = categoryById[prod.categoryId],
            currentCartQuantity = cartState.quantityFor(prod.productId),
            activeCartMode = cartState.mode,
            imageCache = repository.imageCache,
            onDismiss = { detailProduct = null },
            onStageQuantity = { mode, qty ->
                detailProduct = null
                handleExactQty(prod, mode, qty)
            }
        )
    }

    // Tap-to-Type Exact Quantity Dialog
    qtyDialogTarget?.let { target ->
        QuantityInputDialog(
            product = target.product,
            mode = target.mode,
            initialQuantity = target.initialQty,
            onDismiss = { qtyDialogTarget = null },
            onConfirmQuantity = { newQty ->
                qtyDialogTarget = null
                handleExactQty(target.product, target.mode, newQty)
            }
        )
    }

    // Single-Mode Cart Conflict Guard Dialog
    val pending = cartState.pendingSwitch
    val activeMode = cartState.mode
    if (pending != null && activeMode != null) {
        ModeConflictDialog(
            currentMode = activeMode,
            currentItemCount = cartState.distinctItemCount,
            pending = pending,
            onKeepCurrent = { repository.cartManager.dismissPendingSwitch() },
            onSwitchAndClear = {
                if (pending.targetMode == CartMode.SELL && pending.quantity > pending.product.stockQuantity) {
                    repository.cartManager.dismissPendingSwitch()
                    showToast("${pending.product.name} has only ${pending.product.stockQuantity} ${pending.product.unit} in stock")
                } else {
                    repository.cartManager.confirmClearAndSwitch()
                    showToast("Switched cart to ${pending.targetMode.shortLabel}")
                }
            }
        )
    }

    // Server Settings Dialog
    if (showServerDialog) {
        BackendSettingsDialog(
            repository = repository,
            onDismiss = { showServerDialog = false }
        )
    }

    // Committed Transaction Receipt Dialog
    latestReceipt?.let { receipt ->
        TransactionReceiptDialog(
            receipt = receipt,
            onDismiss = { latestReceipt = null },
            onViewLedger = {
                latestReceipt = null
                selectedTab = 2
            }
        )
    }
}

@Composable
private fun BottomNavTab(
    label: String,
    selected: Boolean,
    badgeText: String?,
    badgeColor: androidx.compose.ui.graphics.Color,
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) BrandEmerald else Slate400
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)) {
                icon(tint)
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor)
                        .border(1.dp, CardWhite, RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = CardWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Text(
            text = label,
            color = if (selected) BrandEmeraldDark else Slate600,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
        )
    }
}
