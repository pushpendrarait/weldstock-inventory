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
import com.weldstock.inventory.model.Depot
import com.weldstock.inventory.model.TransactionRecord
import com.weldstock.inventory.ui.components.WeldIconSearch
import com.weldstock.inventory.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun LedgerScreen(
    transactions: List<TransactionRecord>,
    isLoading: Boolean,
    hasCartItems: Boolean,
    depots: List<Depot> = emptyList(),
    selectedDepotFilterId: String? = null,
    onSelectDepotFilter: (String?) -> Unit = {},
    onRefresh: (CartMode?, String?, String?) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<CartMode?>(null) }

    val filtered = remember(transactions, typeFilter, selectedDepotFilterId, searchQuery) {
        val q = searchQuery.trim()
        transactions.filter { txn ->
            val matchesType = typeFilter == null || txn.txnType == typeFilter
            val matchesDepot = selectedDepotFilterId == null || txn.depotId == selectedDepotFilterId
            val matchesQuery = q.isEmpty() ||
                txn.billNumber.contains(q, ignoreCase = true) ||
                txn.challanNumber.contains(q, ignoreCase = true) ||
                txn.txnCode.contains(q, ignoreCase = true) ||
                (txn.depotName?.contains(q, ignoreCase = true) == true) ||
                (txn.comment?.contains(q, ignoreCase = true) == true) ||
                txn.items.any { it.productName.contains(q, ignoreCase = true) }
            matchesType && matchesDepot && matchesQuery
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
            bottom = if (hasCartItems) 96.dp else 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Inventory Ledger",
                        color = Slate900,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Committed Bill & Challan stock movements",
                        color = Slate600,
                        fontSize = 12.sp
                    )
                }
                Text(
                    text = if (isLoading) "Syncing..." else "Refresh",
                    color = BrandEmerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onRefresh(typeFilter, searchQuery, selectedDepotFilterId) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Bill No., Challan No., product...", fontSize = 13.sp) },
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

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LedgerFilterChip("All", typeFilter == null) { typeFilter = null }
                    LedgerFilterChip("+ Added", typeFilter == CartMode.ADD) { typeFilter = CartMode.ADD }
                    LedgerFilterChip("- Sold", typeFilter == CartMode.SELL) { typeFilter = CartMode.SELL }
                }
                if (depots.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            LedgerFilterChip("All Depots", selectedDepotFilterId == null) {
                                onSelectDepotFilter(null)
                            }
                        }
                        items(depots, key = { it.depotId }) { depot ->
                            LedgerFilterChip(
                                label = depot.name,
                                selected = selectedDepotFilterId == depot.depotId
                            ) {
                                onSelectDepotFilter(depot.depotId)
                            }
                        }
                    }
                }
            }
        }

        if (isLoading && transactions.isEmpty()) {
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
        } else if (filtered.isEmpty()) {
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
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "No Transactions Found",
                            color = Slate900,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Completed ADD (+) and SELL (-) checkouts will appear here.",
                            color = Slate600,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.txnId.ifEmpty { it.txnCode } }) { txn ->
                LedgerTransactionCard(txn)
            }
        }
    }
}

@Composable
private fun LedgerFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) BrandEmerald else CardWhite)
            .border(1.dp, if (selected) BrandEmerald else CardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) CardWhite else Slate600,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun LedgerTransactionCard(txn: TransactionRecord) {
    val isAdd = txn.txnType == CartMode.ADD
    val badgeColor = if (isAdd) BrandEmerald else SellCrimson
    val badgeBg = if (isAdd) BrandEmeraldLight else SellCrimsonLight
    val badgeBorder = if (isAdd) BrandEmeraldBorder else SellCrimsonBorder

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp)),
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = txn.txnCode.ifBlank { txn.txnId },
                        color = Slate900,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${formatTimestamp(txn.createdAtMs)} • by ${txn.createdByUsername}",
                        color = Slate400,
                        fontSize = 11.sp
                    )
                    if (!txn.depotName.isNullOrBlank()) {
                        Text(
                            text = "Depot: ${txn.depotName}",
                            color = InstamartOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeBg)
                        .border(1.dp, badgeBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${txn.txnType.shortLabel} (${com.weldstock.inventory.model.formatQty(txn.totalUnits)})",
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Bill & Challan Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceMuted)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Bill: ${txn.billNumber}",
                    color = Slate900,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Challan: ${txn.challanNumber}",
                    color = Slate900,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!txn.comment.isNullOrBlank()) {
                Text(
                    text = "Note: ${txn.comment}",
                    color = Slate600,
                    fontSize = 12.sp
                )
            }

            if (txn.items.isNotEmpty()) {
                HorizontalDivider(color = CardBorder)
                txn.items.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${line.productName} (${txn.txnType.symbol}${com.weldstock.inventory.model.formatQty(line.quantity)} ${line.unit})",
                            color = Slate900,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${com.weldstock.inventory.model.formatQty(line.stockBefore)} → ${com.weldstock.inventory.model.formatQty(line.stockAfter)}",
                            color = badgeColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private val istFormatter = DateTimeFormatter.ofPattern("dd MMM, hh:mm a", Locale.ENGLISH)
    .withZone(ZoneId.of("Asia/Kolkata"))

private fun formatTimestamp(epochMs: Long): String {
    return try {
        istFormatter.format(Instant.ofEpochMilli(epochMs))
    } catch (_: Exception) {
        "Just now"
    }
}
