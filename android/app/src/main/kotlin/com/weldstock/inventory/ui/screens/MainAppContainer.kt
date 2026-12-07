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
import com.weldstock.inventory.model.Depot
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.TransactionRecord
import com.weldstock.inventory.state.AddToCartOutcome
import com.weldstock.inventory.ui.components.*
import com.weldstock.inventory.ui.theme.*
import kotlinx.coroutines.launch

private data class QtyDialogTarget(
    val product: Product,
    val mode: CartMode,
    val initialQty: Double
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
    val depots by repository.depots.collectAsState()
    val selectedDepot by repository.selectedDepot.collectAsState()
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
    var ledgerDepotFilterId by remember { mutableStateOf<String?>(null) }

    var showServerDialog by remember { mutableStateOf(false) }
    var showDepotDialog by remember { mutableStateOf(false) }
    var pendingDepotSwitch by remember { mutableStateOf<Depot?>(null) }
    var showAddProductSheet by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var deletingProduct by remember { mutableStateOf<Product?>(null) }
    var isDeletingProduct by remember { mutableStateOf(false) }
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

    fun handleAddOrSell(product: Product, mode: CartMode, delta: Double = 1.0) {
        if (mode == CartMode.SELL) {
            if (product.stockQuantity <= 0.0) {
                showToast("${product.name} is out of stock")
                return
            }
            val currentInCart = if (cartState.mode == CartMode.SELL) cartState.quantityFor(product.productId) else 0.0
            if (currentInCart + delta > product.stockQuantity + 1e-6) {
                showToast("Max available stock is ${com.weldstock.inventory.model.formatQty(product.stockQuantity)} ${product.unit}")
                return
            }
        }
        when (val outcome = repository.cartManager.addOrIncrement(product, mode, delta)) {
            is AddToCartOutcome.Updated -> {
                showToast("${product.name}: ${mode.symbol}${com.weldstock.inventory.model.formatQty(outcome.newQuantity)} ${product.unit} in cart")
            }
            is AddToCartOutcome.ModeConflict -> {
                // ModeConflictDialog opens automatically via cartState.pendingSwitch
            }
        }
    }

    fun handleExactQty(product: Product, mode: CartMode, qty: Double) {
        when (repository.cartManager.setExactQuantity(product, mode, qty)) {
            is AddToCartOutcome.Updated -> {
                showToast("${product.name} set to ${mode.symbol}${com.weldstock.inventory.model.formatQty(qty)} ${product.unit}")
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
            Column {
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
                DepotSelectorBar(
                    selectedDepot = selectedDepot,
                    depotCount = depots.size,
                    onClick = { showDepotDialog = true }
                )
            }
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
                            onAddProductTap = { handleAddOrSell(it, CartMode.ADD, 1.0) },
                            onSellProductTap = { handleAddOrSell(it, CartMode.SELL, 1.0) },
                            onIncrementCart = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                handleAddOrSell(prod, mode, 1.0)
                            },
                            onDecrementCart = { prod ->
                                val nextQty = com.weldstock.inventory.model.roundQty(cartState.quantityFor(prod.productId) - 1.0)
                                repository.cartManager.updateItemQuantity(prod.productId, nextQty)
                            },
                            onQuantityBadgeClick = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                qtyDialogTarget = QtyDialogTarget(
                                    product = prod,
                                    mode = mode,
                                    initialQty = cartState.quantityFor(prod.productId)
                                )
                            },
                            isAdmin = activeUser.isAdmin,
                            onEditProduct = { editingProduct = it },
                            onDeleteProduct = { deletingProduct = it }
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
                            onAddProductTap = { handleAddOrSell(it, CartMode.ADD, 1.0) },
                            onSellProductTap = { handleAddOrSell(it, CartMode.SELL, 1.0) },
                            onIncrementCart = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                handleAddOrSell(prod, mode, 1.0)
                            },
                            onDecrementCart = { prod ->
                                val nextQty = com.weldstock.inventory.model.roundQty(cartState.quantityFor(prod.productId) - 1.0)
                                repository.cartManager.updateItemQuantity(prod.productId, nextQty)
                            },
                            onQuantityBadgeClick = { prod ->
                                val mode = cartState.mode ?: CartMode.ADD
                                qtyDialogTarget = QtyDialogTarget(
                                    product = prod,
                                    mode = mode,
                                    initialQty = cartState.quantityFor(prod.productId)
                                )
                            },
                            isAdmin = activeUser.isAdmin,
                            onEditProduct = { editingProduct = it },
                            onDeleteProduct = { deletingProduct = it }
                        )
                    }
                }
                1 -> {
                    CartCheckoutScreen(
                        cartState = cartState,
                        repository = repository,
                        activeDepotName = selectedDepot?.name,
                        onBrowseCategories = { selectedTab = 0 },
                        onUpdateQuantity = { productId, qty ->
                            val item = cartState.items[productId]
                            if (item != null && cartState.mode == CartMode.SELL && qty > item.product.stockQuantity + 1e-6) {
                                showToast("Max available stock is ${com.weldstock.inventory.model.formatQty(item.product.stockQuantity)} ${item.product.unit}")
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
                        depots = depots,
                        selectedDepotFilterId = ledgerDepotFilterId,
                        onSelectDepotFilter = { dId ->
                            ledgerDepotFilterId = dId
                            scope.launch { repository.refreshLedger(depotId = dId) }
                        },
                        onRefresh = { type, q, dId ->
                            scope.launch { repository.refreshLedger(type, q, dId) }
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
            activeDepotName = selectedDepot?.name,
            onDismiss = { showAddProductSheet = false },
            onProductCreated = { created ->
                showAddProductSheet = false
                selectedCategoryFilter = created.categoryId
                browsingCategoryProducts = true
                selectedTab = 0
                showToast("Added \"${created.name}\" (${com.weldstock.inventory.model.formatQty(created.stockQuantity)} ${created.unit})")
            }
        )
    }

    // Admin Edit Product Sheet
    editingProduct?.let { prod ->
        AddProductSheet(
            categories = categories,
            preselectedCategoryId = prod.categoryId,
            repository = repository,
            productToEdit = prod,
            activeDepotName = selectedDepot?.name,
            onDismiss = { editingProduct = null },
            onProductUpdated = { updated ->
                editingProduct = null
                repository.cartManager.removeItem(updated.productId)
                showToast("Updated \"${updated.name}\" (${com.weldstock.inventory.model.formatQty(updated.stockQuantity)} ${updated.unit})")
            }
        )
    }

    // Admin Delete Product Confirmation Dialog
    deletingProduct?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isDeletingProduct) deletingProduct = null },
            containerColor = CardWhite,
            title = {
                Text(
                    text = "Delete Product?",
                    color = Slate900,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to delete \"${target.name}\"? Products with transaction history are archived cleanly; unused products are permanently removed across depots.",
                    color = Slate600,
                    fontSize = 13.sp
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingProduct = null },
                    enabled = !isDeletingProduct
                ) {
                    Text("Cancel", color = Slate600, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            isDeletingProduct = true
                            val res = repository.deleteProduct(target.productId)
                            isDeletingProduct = false
                            res.onSuccess {
                                repository.cartManager.removeItem(target.productId)
                                deletingProduct = null
                                showToast("Removed \"${target.name}\"")
                            }.onFailure { err ->
                                showToast(err.message ?: "Failed to delete product")
                            }
                        }
                    },
                    enabled = !isDeletingProduct,
                    colors = ButtonDefaults.buttonColors(containerColor = SellCrimson)
                ) {
                    Text(
                        text = if (isDeletingProduct) "Deleting..." else "Delete",
                        color = CardWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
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
            isAdmin = activeUser.isAdmin,
            onEditProduct = {
                detailProduct = null
                editingProduct = prod
            },
            onDeleteProduct = {
                detailProduct = null
                deletingProduct = prod
            },
            onDismiss = { detailProduct = null },
            onStageQuantity = { mode, qty ->
                detailProduct = null
                handleExactQty(prod, mode, qty)
            }
        )
    }

    // Depot Selector & Admin Depot Creation Dialog
    if (showDepotDialog) {
        DepotSelectorDialog(
            depots = depots,
            selectedDepot = selectedDepot,
            isAdmin = activeUser.isAdmin,
            repository = repository,
            onSelectDepot = { chosen ->
                showDepotDialog = false
                if (chosen.depotId == selectedDepot?.depotId) return@DepotSelectorDialog
                if (!cartState.isEmpty) {
                    pendingDepotSwitch = chosen
                } else {
                    scope.launch {
                        repository.selectDepot(chosen, clearCart = true)
                        showToast("Switched depot to ${chosen.name}")
                    }
                }
            },
            onDismiss = { showDepotDialog = false }
        )
    }

    // Depot Switch Cart Protection Dialog
    pendingDepotSwitch?.let { targetDepot ->
        AlertDialog(
            onDismissRequest = { pendingDepotSwitch = null },
            containerColor = CardWhite,
            title = {
                Text(
                    text = "Switch Warehouse Depot?",
                    color = Slate900,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = "You have ${cartState.distinctItemCount} product(s) staged for ${selectedDepot?.name ?: "current depot"}. Switching to ${targetDepot.name} will clear your current cart.",
                    color = Slate600,
                    fontSize = 13.sp
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDepotSwitch = null }) {
                    Text("Keep Cart", color = Slate600, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDepotSwitch = null
                        scope.launch {
                            repository.selectDepot(targetDepot, clearCart = true)
                            showToast("Switched depot to ${targetDepot.name}")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald)
                ) {
                    Text("Switch & Clear Cart", color = CardWhite, fontWeight = FontWeight.Bold)
                }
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
                if (pending.targetMode == CartMode.SELL && pending.quantity > pending.product.stockQuantity + 1e-6) {
                    repository.cartManager.dismissPendingSwitch()
                    showToast("${pending.product.name} has only ${com.weldstock.inventory.model.formatQty(pending.product.stockQuantity)} ${pending.product.unit} in stock")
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
