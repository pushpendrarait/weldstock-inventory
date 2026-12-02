package com.weldstock.inventory.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.PendingCartSwitch
import com.weldstock.inventory.ui.theme.*

@Composable
fun ModeConflictDialog(
    currentMode: CartMode,
    currentItemCount: Int,
    pending: PendingCartSwitch,
    onKeepCurrent: () -> Unit,
    onSwitchAndClear: () -> Unit
) {
    val confirmColor = if (pending.targetMode == CartMode.ADD) BrandEmerald else SellCrimson
    AlertDialog(
        onDismissRequest = onKeepCurrent,
        containerColor = CardWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Switch Cart Mode?",
                color = Slate900,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Text(
                text = "Cart is currently in ${currentMode.shortLabel} mode with $currentItemCount item(s). " +
                    "Mixed ADD (+) and SELL (-) transactions are not permitted.\n\n" +
                    "Clear existing cart and start a ${pending.targetMode.shortLabel} cart with \"${pending.product.name}\"?",
                color = Slate600,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        dismissButton = {
            OutlinedButton(
                onClick = onKeepCurrent,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Cancel", color = Slate600, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            Button(
                onClick = onSwitchAndClear,
                colors = ButtonDefaults.buttonColors(containerColor = confirmColor),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Switch & Clear", color = CardWhite, fontWeight = FontWeight.Bold)
            }
        }
    )
}
