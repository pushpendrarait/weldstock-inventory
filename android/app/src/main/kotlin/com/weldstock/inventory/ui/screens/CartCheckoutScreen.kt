package com.weldstock.inventory.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.model.CartItem
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.TransactionRecord
import com.weldstock.inventory.state.CartState
import com.weldstock.inventory.ui.components.WeldIconCart
import com.weldstock.inventory.ui.components.WeldIconCheck
import com.weldstock.inventory.ui.components.WeldIconTrash
import com.weldstock.inventory.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun CartCheckoutScreen(
    cartState: CartState,
    repository: InventoryRepository,
    activeDepotName: String? = null,
    onBrowseCategories: () -> Unit,
    onUpdateQuantity: (String, Double) -> Unit,
    onRemoveItem: (String) -> Unit,
    onQuantityBadgeClick: (CartItem) -> Unit,
    onSwitchModeUniformly: (CartMode) -> Unit,
    onClearCart: () -> Unit,
    onTransactionSuccess: (TransactionRecord) -> Unit
) {
    val scope = rememberCoroutineScope()

    var billNumber by remember { mutableStateOf("") }
    var challanNumber by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var checkoutError by remember { mutableStateOf<String?>(null) }

    if (cartState.isEmpty || cartState.mode == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MarketBg)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(BrandEmeraldLight),
                contentAlignment = Alignment.Center
            ) {
                WeldIconCart(tint = BrandEmerald, size = 34.dp)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Your Inventory Cart is Empty",
                color = Slate900,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Pick a category and tap + ADD or - SELL on any welding consumable.",
                color = Slate600,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onBrowseCategories,
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Browse Categories", color = CardWhite, fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    val activeMode = cartState.mode
    val modeColor = if (activeMode == CartMode.ADD) BrandEmerald else SellCrimson
    val stockViolations = remember(cartState) {
        if (activeMode == CartMode.SELL) {
            cartState.itemList.filter { it.quantity > it.product.stockQuantity + 1e-6 }
        } else {
            emptyList()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MarketBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Uniform Cart-Level Mode Toggle (+ Add vs - Sell)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Single-Mode Inventory Cart",
                                color = Slate900,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${cartState.distinctItemCount} product(s) • ${com.weldstock.inventory.model.formatQty(cartState.totalUnits)} total units",
                                color = Slate600,
                                fontSize = 12.sp
                            )
                            if (!activeDepotName.isNullOrBlank()) {
                                Text(
                                    text = "Target Depot: $activeDepotName",
                                    color = InstamartOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        TextButton(onClick = onClearCart) {
                            Text("Clear All", color = SellCrimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Mode Toggle Switcher: Add to Inventory (+) | Sell / Check Out (-)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MarketBg)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isAdd = activeMode == CartMode.ADD
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isAdd) BrandEmerald else MarketBg)
                                .clickable {
                                    onSwitchModeUniformly(CartMode.ADD)
                                    checkoutError = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Add to Inventory (+)",
                                color = if (isAdd) CardWhite else Slate600,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val isSell = activeMode == CartMode.SELL
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSell) SellCrimson else MarketBg)
                                .clickable {
                                    onSwitchModeUniformly(CartMode.SELL)
                                    checkoutError = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Sell / Check Out (-)",
                                color = if (isSell) CardWhite else Slate600,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Stock Exceeded Warning Banner when in SELL mode
        if (stockViolations.isNotEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SellCrimsonLight)
                        .border(1.dp, SellCrimsonBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    val first = stockViolations.first()
                    Text(
                        text = "Stock Alert: \"${first.product.name}\" requests ${first.quantity} ${first.product.unit}, " +
                            "but only ${first.product.stockQuantity} available. Reduce quantity before checkout.",
                        color = SellCrimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Line Items
        items(cartState.itemList, key = { it.product.productId }) { item ->
            val exceedsStock = activeMode == CartMode.SELL && item.quantity > item.product.stockQuantity + 1e-6
            val projectedStock = if (activeMode == CartMode.ADD) {
                com.weldstock.inventory.model.roundQty(item.product.stockQuantity + item.quantity)
            } else {
                com.weldstock.inventory.model.roundQty(item.product.stockQuantity - item.quantity).coerceAtLeast(0.0)
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (exceedsStock) SellCrimson else CardBorder,
                        RoundedCornerShape(16.dp)
                    ),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.product.name,
                                color = Slate900,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Stock: ${com.weldstock.inventory.model.formatQty(item.product.stockQuantity)} → ${com.weldstock.inventory.model.formatQty(projectedStock)} ${item.product.unit}",
                                color = if (exceedsStock) SellCrimson else BrandEmeraldDark,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = { onRemoveItem(item.product.productId) }) {
                            WeldIconTrash(tint = Slate400, size = 18.dp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap qty to type exact number",
                            color = Slate400,
                            fontSize = 11.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(modeColor.copy(alpha = 0.12f))
                                .border(1.dp, modeColor, RoundedCornerShape(10.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .clickable { onUpdateQuantity(item.product.productId, com.weldstock.inventory.model.roundQty(item.quantity - 1.0)) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("−", color = modeColor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Box(
                                modifier = Modifier
                                    .clickable { onQuantityBadgeClick(item) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${activeMode.symbol}${com.weldstock.inventory.model.formatQty(item.quantity)} ${item.product.unit}",
                                    color = Slate900,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clickable { onUpdateQuantity(item.product.productId, com.weldstock.inventory.model.roundQty(item.quantity + 1.0)) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("+", color = modeColor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }

        // Checkout Documentation Section BEFORE Final Finish Button
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Dispatch / Receipt Documentation",
                        color = Slate900,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    OutlinedTextField(
                        value = billNumber,
                        onValueChange = {
                            billNumber = it
                            checkoutError = null
                        },
                        label = { Text("Bill Number *") },
                        placeholder = { Text("e.g., INV-2026-0412") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = challanNumber,
                        onValueChange = {
                            challanNumber = it
                            checkoutError = null
                        },
                        label = { Text("Challan Number *") },
                        placeholder = { Text("e.g., CH-2026-0198") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it.take(500) },
                        label = { Text("Comment (Optional)") },
                        placeholder = { Text("Party name, site note, or vehicle number") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (checkoutError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(SellCrimsonLight)
                                .border(1.dp, SellCrimsonBorder, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = checkoutError!!,
                                color = SellCrimson,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    val finishLabel = if (activeMode == CartMode.ADD) {
                        "Finish & Add to Inventory (+)"
                    } else {
                        "Finish & Sell / Check Out (-)"
                    }

                    Button(
                        onClick = {
                            when {
                                billNumber.isBlank() -> {
                                    checkoutError = "Bill Number is required before finishing"
                                    return@Button
                                }
                                challanNumber.isBlank() -> {
                                    checkoutError = "Challan Number is required before finishing"
                                    return@Button
                                }
                                stockViolations.isNotEmpty() -> {
                                    checkoutError = "Reduce quantity for ${stockViolations.first().product.name} to <= ${com.weldstock.inventory.model.formatQty(stockViolations.first().product.stockQuantity)}"
                                    return@Button
                                }
                            }
                            isSubmitting = true
                            checkoutError = null
                            scope.launch {
                                val res = repository.submitCheckout(billNumber, challanNumber, comment)
                                isSubmitting = false
                                if (res.isSuccess) {
                                    billNumber = ""
                                    challanNumber = ""
                                    comment = ""
                                    onTransactionSuccess(res.getOrThrow())
                                } else {
                                    checkoutError = res.exceptionOrNull()?.message ?: "Checkout failed"
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(containerColor = modeColor),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text(
                            text = if (isSubmitting) "Submitting..." else finishLabel,
                            color = CardWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionReceiptDialog(
    receipt: TransactionRecord,
    onDismiss: () -> Unit,
    onViewLedger: () -> Unit
) {
    val accent = if (receipt.txnType == CartMode.ADD) BrandEmerald else SellCrimson
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BrandEmeraldLight),
                    contentAlignment = Alignment.Center
                ) {
                    WeldIconCheck(tint = BrandEmerald, size = 18.dp)
                }
                Column {
                    Text(
                        text = "Inventory Updated",
                        color = Slate900,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${receipt.txnCode} • ${receipt.txnType.shortLabel}",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Bill No: ${receipt.billNumber}", color = Slate900, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("Challan No: ${receipt.challanNumber}", color = Slate900, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (!receipt.comment.isNullOrBlank()) {
                    Text("Comment: ${receipt.comment}", color = Slate600, fontSize = 12.sp)
                }
                HorizontalDivider(color = CardBorder)
                receipt.items.forEach { item ->
                    Text(
                        text = "• ${item.productName}: ${receipt.txnType.symbol}${com.weldstock.inventory.model.formatQty(item.quantity)} ${item.unit} (${com.weldstock.inventory.model.formatQty(item.stockBefore)} → ${com.weldstock.inventory.model.formatQty(item.stockAfter)})",
                        color = Slate600,
                        fontSize = 12.sp
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Done", color = Slate600, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            Button(
                onClick = onViewLedger,
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("View Ledger", color = CardWhite, fontWeight = FontWeight.Bold)
            }
        }
    )
}
