package com.weldstock.inventory.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Category
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.state.CartState
import com.weldstock.inventory.ui.components.CategoryTile
import com.weldstock.inventory.ui.components.ProductCard
import com.weldstock.inventory.ui.components.WeldIconSearch
import com.weldstock.inventory.ui.theme.*
import com.weldstock.inventory.util.ProductImageCache

@Composable
fun HomeScreen(
    categories: List<Category>,
    products: List<Product>,
    cartState: CartState,
    isLoading: Boolean,
    errorMessage: String?,
    imageCache: ProductImageCache,
    onRefresh: () -> Unit,
    onOpenAddProduct: () -> Unit,
    onSelectCategory: (Category) -> Unit,
    onOpenLowStockFilter: () -> Unit,
    onOpenProductDetail: (Product) -> Unit,
    onAddProductTap: (Product) -> Unit,
    onSellProductTap: (Product) -> Unit,
    onIncrementCart: (Product) -> Unit,
    onDecrementCart: (Product) -> Unit,
    onQuantityBadgeClick: (Product) -> Unit,
    isAdmin: Boolean = false,
    onEditProduct: (Product) -> Unit = {},
    onDeleteProduct: (Product) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }

    val totalUnits = remember(products) { com.weldstock.inventory.model.roundQty(products.sumOf { it.stockQuantity }) }
    val lowStockCount = remember(products) { products.count { it.isLowStock } }

    val categoryById = remember(categories) { categories.associateBy { it.categoryId } }

    // Precompute SKU count, total units, and low-stock count per category from live products
    val productsByCategory = remember(products) { products.groupBy { it.categoryId } }

    val matchingCategories = remember(categories, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) categories else categories.filter {
            it.name.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true)
        }
    }

    val matchingProducts = remember(products, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList() else products.filter { p ->
            p.name.contains(q, ignoreCase = true) ||
                (p.brand?.contains(q, ignoreCase = true) == true) ||
                (p.sizeSpec?.contains(q, ignoreCase = true) == true) ||
                (p.sku?.contains(q, ignoreCase = true) == true) ||
                p.categoryName.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MarketBg),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = if (cartState.isEmpty) 24.dp else 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Unified Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Mangalam 6013, ESAB, categories...", fontSize = 13.sp) },
                leadingIcon = { WeldIconSearch(tint = Slate600, size = 18.dp) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        TextButton(onClick = { searchQuery = "" }) {
                            Text("Clear", color = BrandEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CardWhite,
                    unfocusedContainerColor = CardWhite,
                    focusedBorderColor = BrandEmerald,
                    unfocusedBorderColor = CardBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Prominent + Add New Product Action Banner
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenAddProduct),
                colors = CardDefaults.cardColors(containerColor = BrandEmeraldLight),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BrandEmeraldBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add New Welding Product",
                            color = BrandEmeraldDark,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Pick existing or new category + optional product photo",
                            color = Slate600,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(BrandEmerald)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "+ Add New",
                            color = CardWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Error or Loading Feedback
        if (errorMessage != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SellCrimsonLight)
                        .border(1.dp, SellCrimsonBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorMessage,
                        color = SellCrimson,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRefresh) {
                        Text("Retry", color = SellCrimson, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Quick Inventory KPI Strip (4 compact tiles)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiTile(
                    label = "Categories",
                    value = "${categories.size}",
                    accent = BrandEmerald,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    label = "Total SKUs",
                    value = "${products.size}",
                    accent = ElectricBlue,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    label = "Stock Units",
                    value = com.weldstock.inventory.model.formatQty(totalUnits),
                    accent = Slate900,
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    label = "Low Stock",
                    value = "$lowStockCount",
                    accent = if (lowStockCount > 0) InstamartOrange else BrandEmerald,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenLowStockFilter)
                )
            }
        }

        if (searchQuery.isNotBlank()) {
            // Search Results Section (matching categories + matching products)
            if (matchingCategories.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Matching Categories (${matchingCategories.size})",
                        actionLabel = null,
                        onAction = null
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matchingCategories, key = { it.categoryId }) { cat ->
                            val accent = parseHexColorOrDefault(cat.accentColorHex, BrandEmerald)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(accent.copy(alpha = 0.12f))
                                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                                    .clickable { onSelectCategory(cat) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = cat.name,
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Matching Products (${matchingProducts.size})",
                    actionLabel = "Refresh",
                    onAction = onRefresh
                )
            }

            if (matchingProducts.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No products match \"$searchQuery\"",
                        subtitle = "Try searching another electrode gauge or tap \"+ Add New\" to create it."
                    )
                }
            } else {
                items(matchingProducts, key = { it.productId }) { prod ->
                    val cat = categoryById[prod.categoryId]
                    ProductCard(
                        product = prod,
                        categoryIconKey = cat?.iconKey ?: "electrode",
                        categoryAccentHex = cat?.accentColorHex ?: "#0C831F",
                        cartQuantity = cartState.quantityFor(prod.productId),
                        activeCartMode = cartState.mode,
                        imageCache = imageCache,
                        onCardClick = { onOpenProductDetail(prod) },
                        onAddTap = { onAddProductTap(prod) },
                        onSellTap = { onSellProductTap(prod) },
                        onIncrementCart = { onIncrementCart(prod) },
                        onDecrementCart = { onDecrementCart(prod) },
                        onQuantityBadgeClick = { onQuantityBadgeClick(prod) },
                        isAdmin = isAdmin,
                        onEditClick = { onEditProduct(prod) },
                        onDeleteClick = { onDeleteProduct(prod) }
                    )
                }
            }
        } else {
            // Horizontal Quick Category Strip
            if (categories.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories, key = { it.categoryId }) { cat ->
                            val accent = parseHexColorOrDefault(cat.accentColorHex, BrandEmerald)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(CardWhite)
                                    .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                                    .clickable { onSelectCategory(cat) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = cat.name,
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Main 2-Column Instamart-Style Categories Grid
            item {
                SectionHeader(
                    title = "Shop by Welding Category",
                    actionLabel = if (isLoading) "Syncing..." else "Refresh",
                    onAction = onRefresh
                )
            }

            if (isLoading && categories.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = BrandEmerald)
                    }
                }
            } else if (categories.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Categories Yet",
                        subtitle = "Tap \"+ Add New\" above to create your first welding category and SKU."
                    )
                }
            } else {
                val rows = categories.chunked(2)
                items(rows) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { cat ->
                            val catProducts = productsByCategory[cat.categoryId].orEmpty()
                            val skuCount = if (catProducts.isNotEmpty()) catProducts.size else cat.productCount
                            val catUnits = if (catProducts.isNotEmpty()) com.weldstock.inventory.model.roundQty(catProducts.sumOf { it.stockQuantity }) else cat.totalUnits
                            val catLow = if (catProducts.isNotEmpty()) catProducts.count { it.isLowStock } else cat.lowStockCount

                            CategoryTile(
                                category = cat,
                                skuCount = skuCount,
                                totalUnits = catUnits,
                                lowStockCount = catLow,
                                onClick = { onSelectCategory(cat) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CardWhite)
            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = label,
            color = Slate600,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Slate900,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = BrandEmerald,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = title, color = Slate900, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = Slate600, fontSize = 13.sp)
        }
    }
}
