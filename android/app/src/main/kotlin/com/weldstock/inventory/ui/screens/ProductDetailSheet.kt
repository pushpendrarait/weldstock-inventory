package com.weldstock.inventory.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Category
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.formatQty
import com.weldstock.inventory.model.roundQty
import com.weldstock.inventory.ui.components.WeldIconCategory
import com.weldstock.inventory.ui.components.WeldIconEdit
import com.weldstock.inventory.ui.components.WeldIconTrash
import com.weldstock.inventory.ui.theme.*
import com.weldstock.inventory.util.ProductImageCache

@Composable
fun ProductDetailSheet(
    product: Product,
    category: Category?,
    currentCartQuantity: Double,
    activeCartMode: CartMode?,
    imageCache: ProductImageCache,
    isAdmin: Boolean = false,
    onEditProduct: (() -> Unit)? = null,
    onDeleteProduct: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onStageQuantity: (CartMode, Double) -> Unit
) {
    val accent = parseHexColorOrDefault(category?.accentColorHex, BrandEmerald)
    var selectedMode by remember(product.productId, activeCartMode) {
        mutableStateOf(activeCartMode ?: CartMode.ADD)
    }
    var qtyText by remember(product.productId, currentCartQuantity) {
        mutableStateOf(if (currentCartQuantity > 0.0) formatQty(currentCartQuantity) else "10")
    }
    var errorText by remember { mutableStateOf<String?>(null) }
    var loadedBitmap by remember(product.productId, product.hasImage) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(product.productId, product.hasImage, product.updatedAtMs) {
        if (product.hasImage) {
            loadedBitmap = imageCache.getOrFetch(product.productId, product.updatedAtMs)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, CardBorder, RoundedCornerShape(22.dp)),
            colors = CardDefaults.cardColors(containerColor = CardWhite)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent.copy(alpha = 0.11f))
                                .border(1.dp, CardBorder, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loadedBitmap != null) {
                                Image(
                                    bitmap = loadedBitmap!!,
                                    contentDescription = product.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                WeldIconCategory(
                                    iconKey = category?.iconKey ?: "electrode",
                                    tint = accent,
                                    size = 38.dp
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = category?.name ?: product.categoryName,
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = product.name,
                                color = Slate900,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            val spec = listOfNotNull(product.brand, product.sizeSpec, product.sku)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            if (spec.isNotEmpty()) {
                                Text(text = spec, color = Slate600, fontSize = 12.sp)
                            }
                        }
                    }

                    TextButton(onClick = onDismiss) {
                        Text("✕", color = Slate600, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Live Stock Banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (product.isLowStock) AmberTint else BrandEmeraldLight)
                        .border(
                            1.dp,
                            if (product.isLowStock) AmberBorder else BrandEmeraldBorder,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Depot Stock (${product.depotName ?: "Active Depot"})",
                            color = Slate600,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (product.totalGlobalStock != product.stockQuantity) {
                            Text(
                                text = "All Depots Total: ${formatQty(product.totalGlobalStock)} ${product.unit}",
                                color = Slate400,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Text(
                        text = "${formatQty(product.stockQuantity)} ${product.unit}",
                        color = if (product.isLowStock) InstamartOrange else BrandEmeraldDark,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (isAdmin && (onEditProduct != null || onDeleteProduct != null)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onEditProduct != null) {
                            OutlinedButton(
                                onClick = onEditProduct,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ElectricBlue)
                            ) {
                                WeldIconEdit(tint = ElectricBlue, size = 15.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Product", color = ElectricBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (onDeleteProduct != null) {
                            OutlinedButton(
                                onClick = onDeleteProduct,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, SellCrimson)
                            ) {
                                WeldIconTrash(tint = SellCrimson, size = 15.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete Product", color = SellCrimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Action Mode Selector (+ Add vs - Sell)
                Text(
                    text = "CHOOSE INVENTORY ACTION",
                    color = Slate600,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val addActive = selectedMode == CartMode.ADD
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (addActive) BrandEmerald else BrandEmeraldLight)
                            .border(1.dp, BrandEmerald, RoundedCornerShape(12.dp))
                            .clickable {
                                selectedMode = CartMode.ADD
                                errorText = null
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ Add Stock",
                            color = if (addActive) CardWhite else BrandEmeraldDark,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    val sellActive = selectedMode == CartMode.SELL
                    val canSell = product.stockQuantity > 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    !canSell -> SurfaceMuted
                                    sellActive -> SellCrimson
                                    else -> SellCrimsonLight
                                }
                            )
                            .border(
                                1.dp,
                                if (canSell) SellCrimson else CardBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = canSell) {
                                selectedMode = CartMode.SELL
                                errorText = null
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (canSell) "- Sell / Out" else "Out of Stock",
                            color = when {
                                !canSell -> Slate400
                                sellActive -> CardWhite
                                else -> SellCrimson
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Bulk Quantity Input + Presets
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { raw ->
                        qtyText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        errorText = null
                    },
                    label = { Text("Exact Quantity (${product.unit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 25, 50, 100).forEach { preset ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceMuted)
                                .border(1.dp, CardBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    qtyText = preset.toString()
                                    errorText = null
                                }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$preset",
                                color = Slate900,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = SellCrimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val ctaColor = if (selectedMode == CartMode.ADD) BrandEmerald else SellCrimson
                Button(
                    onClick = {
                        val qty = qtyText.toDoubleOrNull()?.let { roundQty(it) }
                        if (qty == null || qty <= 0.0) {
                            errorText = "Enter a valid positive quantity"
                            return@Button
                        }
                        if (selectedMode == CartMode.SELL && qty > product.stockQuantity + 1e-6) {
                            errorText = "Cannot sell ${formatQty(qty)} ${product.unit}; only ${formatQty(product.stockQuantity)} in stock"
                            return@Button
                        }
                        onStageQuantity(selectedMode, qty)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ctaColor),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "Confirm ${selectedMode.shortLabel} Quantity",
                        color = CardWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
