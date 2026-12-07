package com.weldstock.inventory.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.formatQty
import com.weldstock.inventory.model.roundQty
import com.weldstock.inventory.ui.theme.*

@Composable
fun QuantityInputDialog(
    product: Product,
    mode: CartMode,
    initialQuantity: Double,
    onDismiss: () -> Unit,
    onConfirmQuantity: (Double) -> Unit
) {
    var qtyText by remember(product.productId, initialQuantity) {
        mutableStateOf(formatQty(initialQuantity.coerceAtLeast(1.0)))
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val accent = if (mode == CartMode.ADD) BrandEmerald else SellCrimson

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Set Quantity (${mode.shortLabel})",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = product.name,
                    color = Slate900,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Available Stock: ${formatQty(product.stockQuantity)} ${product.unit}",
                    color = Slate600,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { raw ->
                        qtyText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        validationError = null
                    },
                    label = { Text("Quantity (${product.unit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick Bulk Tap Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 25, 50).forEach { preset ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceMuted)
                                .border(1.dp, CardBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    qtyText = preset.toString()
                                    validationError = null
                                }
                                .padding(vertical = 8.dp),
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

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = SellCrimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Cancel", color = Slate600, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = qtyText.toDoubleOrNull()?.let { roundQty(it) }
                    if (parsed == null || parsed <= 0.0) {
                        validationError = "Enter a valid positive quantity"
                        return@Button
                    }
                    if (mode == CartMode.SELL && parsed > product.stockQuantity + 1e-6) {
                        validationError = "Exceeds available stock (${formatQty(product.stockQuantity)} ${product.unit})"
                        return@Button
                    }
                    onConfirmQuantity(parsed)
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Apply", color = CardWhite, fontWeight = FontWeight.Bold)
            }
        }
    )
}
