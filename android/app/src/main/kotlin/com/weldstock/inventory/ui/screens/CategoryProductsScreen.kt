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
import com.weldstock.inventory.model.Category
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.state.CartState
import com.weldstock.inventory.ui.components.ProductCard
import com.weldstock.inventory.ui.components.WeldIconBack
import com.weldstock.inventory.ui.components.WeldIconSearch
import com.weldstock.inventory.ui.theme.*
import com.weldstock.inventory.util.ProductImageCache

@Composable
fun CategoryProductsScreen(
    categories: List<Category>,
    products: List<Product>,
    selectedCategoryId: String?, // null = All, "__LOW_STOCK__" = Low Stock Alert filter
    cartState: CartState,
    imageCache: ProductImageCache,
    onBack: () -> Unit,
    onSelectCategoryId: (String?) -> Unit,
    onOpenAddProduct: () -> Unit,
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
    var filterQuery by remember { mutableStateOf("") }

    val categoryById = remember(categories) { categories.associateBy { it.categoryId } }
    val activeCategory = selectedCategoryId?.let { categoryById[it] }
    val isLowStockMode = selectedCategoryId == LOW_STOCK_FILTER_ID

    val filteredProducts = remember(products, selectedCategoryId, filterQuery) {
        val base = when {
            isLowStockMode -> products.filter { it.isLowStock }
            selectedCategoryId != null -> products.filter { it.categoryId == selectedCategoryId }
            else -> products
        }
        val q = filterQuery.trim()
        if (q.isEmpty()) base else base.filter { p ->
            p.name.contains(q, ignoreCase = true) ||
                (p.brand?.contains(q, ignoreCase = true) == true) ||
                (p.sizeSpec?.contains(q, ignoreCase = true) == true) ||
                (p.sku?.contains(q, ignoreCase = true) == true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MarketBg)
    ) {
        // Sub-Screen Top Header
        Surface(color = CardWhite) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceMuted)
                                .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center
                        ) {
                            WeldIconBack(tint = Slate900, size = 18.dp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = when {
                                    isLowStockMode -> "Low Stock Alerts"
                                    activeCategory != null -> activeCategory.name
                                    else -> "All Products"
                                },
                                color = Slate900,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${filteredProducts.size} SKU(s) available",
                                color = Slate600,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(BrandEmeraldLight)
                            .border(1.dp, BrandEmeraldBorder, RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenAddProduct)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "+ New SKU",
                            color = BrandEmeraldDark,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Horizontal Category Switcher Chips
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        CategoryFilterChip(
                            label = "All",
                            selected = selectedCategoryId == null,
                            onClick = { onSelectCategoryId(null) }
                        )
                    }
                    item {
                        CategoryFilterChip(
                            label = "Low Stock",
                            selected = isLowStockMode,
                            onClick = { onSelectCategoryId(LOW_STOCK_FILTER_ID) }
                        )
                    }
                    items(categories, key = { it.categoryId }) { cat ->
                        CategoryFilterChip(
                            label = cat.name,
                            selected = selectedCategoryId == cat.categoryId,
                            onClick = { onSelectCategoryId(cat.categoryId) }
                        )
                    }
                }
                HorizontalDivider(color = CardBorder, thickness = 1.dp)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = if (cartState.isEmpty) 24.dp else 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Filter within category...", fontSize = 13.sp) },
                    leadingIcon = { WeldIconSearch(tint = Slate600, size = 18.dp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardWhite,
                        unfocusedContainerColor = CardWhite,
                        focusedBorderColor = BrandEmerald,
                        unfocusedBorderColor = CardBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (filteredProducts.isEmpty()) {
                item {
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
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No Products Found",
                                color = Slate900,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Add a new welding SKU right into this category.",
                                color = Slate600,
                                fontSize = 13.sp
                            )
                            Button(
                                onClick = onOpenAddProduct,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("+ Add New Product", color = CardWhite, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(filteredProducts, key = { it.productId }) { prod ->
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
        }
    }
}

const val LOW_STOCK_FILTER_ID = "__LOW_STOCK__"

@Composable
private fun CategoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) BrandEmerald else SurfaceMuted)
            .border(1.dp, if (selected) BrandEmerald else CardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) CardWhite else Slate600,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
