package com.weldstock.inventory.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.formatQty
import com.weldstock.inventory.ui.theme.*
import com.weldstock.inventory.util.ProductImageCache

@Composable
fun ProductCard(
    product: Product,
    categoryIconKey: String,
    categoryAccentHex: String,
    cartQuantity: Double,
    activeCartMode: CartMode?,
    imageCache: ProductImageCache,
    onCardClick: () -> Unit,
    onAddTap: () -> Unit,
    onSellTap: () -> Unit,
    onIncrementCart: () -> Unit,
    onDecrementCart: () -> Unit,
    onQuantityBadgeClick: () -> Unit,
    isAdmin: Boolean = false,
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = parseHexColorOrDefault(categoryAccentHex, BrandEmerald)
    val inCart = cartQuantity > 0 && activeCartMode != null

    var loadedBitmap by remember(product.productId, product.updatedAtMs, product.hasImage) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(product.productId, product.updatedAtMs, product.hasImage) {
        if (product.hasImage) {
            loadedBitmap = imageCache.getOrFetch(product.productId, product.updatedAtMs)
        }
    }

    val cardBorderColor = when {
        inCart && activeCartMode == CartMode.ADD -> BrandEmerald
        inCart && activeCartMode == CartMode.SELL -> SellCrimson
        else -> CardBorder
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(if (inCart) 1.5.dp else 1.dp, cardBorderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onCardClick),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Thumbnail or Category Badge
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.10f))
                        .border(1.dp, CardBorder, RoundedCornerShape(12.dp)),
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
                            iconKey = categoryIconKey,
                            tint = accent,
                            size = 34.dp
                        )
                    }
                }

                // Product Info & Stock Badge
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = product.name,
                        color = Slate900,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val subtitle = listOfNotNull(product.brand, product.sizeSpec)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = Slate600,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Live Stock Pill
                        val (stockBg, stockBorder, stockTextCol, stockLabel) = when {
                            product.isOutOfStock -> StockVisual(
                                SellCrimsonLight,
                                SellCrimsonBorder,
                                SellCrimson,
                                "Out of Stock: 0 ${product.unit}"
                            )
                            product.isLowStock -> StockVisual(
                                AmberTint,
                                AmberBorder,
                                InstamartOrange,
                                "Low Stock: ${formatQty(product.stockQuantity)} ${product.unit}"
                            )
                            else -> StockVisual(
                                BrandEmeraldLight,
                                BrandEmeraldBorder,
                                BrandEmeraldDark,
                                "In Stock: ${formatQty(product.stockQuantity)} ${product.unit}"
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(stockBg)
                                .border(1.dp, stockBorder, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stockLabel,
                                color = stockTextCol,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (!product.sku.isNullOrBlank()) {
                            Text(
                                text = product.sku,
                                color = Slate400,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Dual Action Controls Row (+ ADD vs - SELL)
            if (cartQuantity > 0 && activeCartMode != null) {
                val activeColor = if (activeCartMode == CartMode.ADD) BrandEmerald else SellCrimson
                val activeLight = if (activeCartMode == CartMode.ADD) BrandEmeraldLight else SellCrimsonLight
                val oppositeLabel = if (activeCartMode == CartMode.ADD) "- SELL" else "+ ADD"
                val oppositeColor = if (activeCartMode == CartMode.ADD) SellCrimson else BrandEmerald
                val oppositeAction = if (activeCartMode == CartMode.ADD) onSellTap else onAddTap

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Active Cart Stepper with Tap-to-Type Exact Qty
                    Row(
                        modifier = Modifier
                            .weight(1.4f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(activeColor)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDecrementCart)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("−", color = CardWhite, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(CardWhite.copy(alpha = 0.20f))
                                .clickable(onClick = onQuantityBadgeClick)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${activeCartMode.symbol}${formatQty(cartQuantity)} ${product.unit}",
                                color = CardWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onIncrementCart)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", color = CardWhite, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    // Opposite mode button (triggers clean switch dialog if clicked)
                    Box(
                        modifier = Modifier
                            .weight(0.75f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(activeLight.copy(alpha = 0.35f))
                            .border(1.dp, oppositeColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .clickable(onClick = oppositeAction)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = oppositeLabel,
                            color = oppositeColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // + ADD Button (Emerald)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BrandEmeraldLight)
                            .border(1.dp, BrandEmerald, RoundedCornerShape(10.dp))
                            .clickable(onClick = onAddTap)
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ ADD",
                            color = BrandEmerald,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // - SELL Button (Crimson)
                    val canSell = product.stockQuantity > 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (canSell) SellCrimsonLight else SurfaceMuted)
                            .border(
                                1.dp,
                                if (canSell) SellCrimson else CardBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = canSell, onClick = onSellTap)
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (canSell) "- SELL" else "NO STOCK",
                            color = if (canSell) SellCrimson else Slate400,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (isAdmin && (onEditClick != null || onDeleteClick != null)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onEditClick != null) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ElectricBlueTint)
                                .border(1.dp, ElectricBlue.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onEditClick)
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WeldIconEdit(tint = ElectricBlue, size = 14.dp)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Edit",
                                color = ElectricBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (onDeleteClick != null) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SellCrimsonLight)
                                .border(1.dp, SellCrimsonBorder, RoundedCornerShape(8.dp))
                                .clickable(onClick = onDeleteClick)
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WeldIconTrash(tint = SellCrimson, size = 14.dp)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Delete",
                                color = SellCrimson,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class StockVisual(
    val bg: Color,
    val border: Color,
    val text: Color,
    val label: String
)
