package com.weldstock.inventory.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.model.Depot
import com.weldstock.inventory.ui.theme.AmberBorder
import com.weldstock.inventory.ui.theme.AmberTint
import com.weldstock.inventory.ui.theme.BrandEmerald
import com.weldstock.inventory.ui.theme.BrandEmeraldBorder
import com.weldstock.inventory.ui.theme.BrandEmeraldLight
import com.weldstock.inventory.ui.theme.CardBorder
import com.weldstock.inventory.ui.theme.CardWhite
import com.weldstock.inventory.ui.theme.InstamartOrange
import com.weldstock.inventory.ui.theme.SellCrimson
import com.weldstock.inventory.ui.theme.SellCrimsonLight
import com.weldstock.inventory.ui.theme.Slate400
import com.weldstock.inventory.ui.theme.Slate600
import com.weldstock.inventory.ui.theme.Slate900
import com.weldstock.inventory.ui.theme.SurfaceMuted
import kotlinx.coroutines.launch

@Composable
fun DepotSelectorBar(
    selectedDepot: Depot?,
    depotCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        color = CardWhite,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberTint)
                            .border(1.dp, AmberBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        WeldIconDepot(tint = InstamartOrange, size = 18.dp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "ACTIVE DEPOT",
                                color = InstamartOrange,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (selectedDepot != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "• ${selectedDepot.code}",
                                    color = Slate600,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = selectedDepot?.name ?: "Select Warehouse Depot",
                            color = Slate900,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedDepot != null) {
                            Text(
                                text = "${selectedDepot.productCount} SKUs • ${com.weldstock.inventory.model.formatQty(selectedDepot.totalStock)} units in depot",
                                color = Slate600,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BrandEmeraldLight,
                    border = BorderStroke(1.dp, BrandEmeraldBorder)
                ) {
                    Text(
                        text = if (depotCount > 1) "Switch ($depotCount) ▾" else "Depots ▾",
                        color = BrandEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(CardBorder)
            )
        }
    }
}

@Composable
fun DepotSelectorDialog(
    depots: List<Depot>,
    selectedDepot: Depot?,
    isAdmin: Boolean,
    repository: InventoryRepository,
    onSelectDepot: (Depot) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var showCreateForm by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newCode by remember { mutableStateOf("") }
    var newLocation by remember { mutableStateOf("") }
    var isCreating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(22.dp),
            color = CardWhite,
            shadowElevation = 10.dp
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Select Warehouse Depot",
                            color = Slate900,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Stock quantities & transactions are tracked per depot",
                            color = Slate600,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = Slate600, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(depots, key = { it.depotId }) { depot ->
                        val isSelected = selectedDepot?.depotId == depot.depotId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectDepot(depot) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) BrandEmeraldLight else SurfaceMuted,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) BrandEmerald else CardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = depot.name,
                                            color = Slate900,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = CardWhite,
                                            border = BorderStroke(1.dp, CardBorder)
                                        ) {
                                            Text(
                                                text = depot.code,
                                                color = Slate600,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (!depot.location.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = depot.location,
                                            color = Slate600,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${depot.productCount} SKUs • ${com.weldstock.inventory.model.formatQty(depot.totalStock)} units in stock",
                                        color = if (isSelected) BrandEmerald else Slate600,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (isSelected) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = BrandEmerald
                                    ) {
                                        Text(
                                            text = "ACTIVE",
                                            color = CardWhite,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isAdmin) {
                    Spacer(modifier = Modifier.height(12.dp))
                    if (!showCreateForm) {
                        OutlinedButton(
                            onClick = { showCreateForm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BrandEmerald)
                        ) {
                            Text(
                                text = "+ Add New Depot (Admin)",
                                color = BrandEmerald,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceMuted,
                            border = BorderStroke(1.dp, CardBorder)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Create New Depot",
                                    color = Slate900,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = newName,
                                    onValueChange = { newName = it; errorMessage = null },
                                    label = { Text("Depot Name *") },
                                    placeholder = { Text("e.g. Pune Chakan Depot") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newCode,
                                        onValueChange = { newCode = it },
                                        label = { Text("Code (Optional)") },
                                        placeholder = { Text("PUN-04") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.9f)
                                    )
                                    OutlinedTextField(
                                        value = newLocation,
                                        onValueChange = { newLocation = it },
                                        label = { Text("Location / City") },
                                        placeholder = { Text("MIDC Chakan") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.3f)
                                    )
                                }
                                if (errorMessage != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SellCrimsonLight
                                    ) {
                                        Text(
                                            text = errorMessage!!,
                                            color = SellCrimson,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            showCreateForm = false
                                            errorMessage = null
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Cancel", color = Slate600)
                                    }
                                    Button(
                                        onClick = {
                                            if (newName.trim().length < 2) {
                                                errorMessage = "Enter a valid depot name"
                                                return@Button
                                            }
                                            scope.launch {
                                                isCreating = true
                                                val res = repository.createDepot(
                                                    name = newName.trim(),
                                                    code = newCode.trim().ifBlank { null },
                                                    location = newLocation.trim().ifBlank { null }
                                                )
                                                isCreating = false
                                                res.onSuccess { created ->
                                                    onSelectDepot(created)
                                                }.onFailure { err ->
                                                    errorMessage = err.message ?: "Failed to create depot"
                                                }
                                            }
                                        },
                                        enabled = !isCreating,
                                        modifier = Modifier.weight(1.3f),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald)
                                    ) {
                                        if (isCreating) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = CardWhite,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Text("Create & Switch", color = CardWhite, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tip: Login as Admin to add new depots or edit/delete products.",
                        color = Slate400,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
