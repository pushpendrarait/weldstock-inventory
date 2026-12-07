package com.weldstock.inventory.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.state.CartState
import com.weldstock.inventory.ui.theme.*

@Composable
fun StickyCartBar(
    cartState: CartState,
    onOpenCart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeMode = cartState.mode ?: return
    if (cartState.isEmpty) return

    val barColor = if (activeMode == CartMode.ADD) BrandEmerald else SellCrimson
    val modeBadgeText = if (activeMode == CartMode.ADD) "+ ADD TO INVENTORY" else "- SELL / CHECK OUT"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenCart),
        color = barColor,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(CardWhite.copy(alpha = 0.22f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = modeBadgeText,
                        color = CardWhite,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "${cartState.distinctItemCount} ${if (cartState.distinctItemCount == 1) "item" else "items"} • ${com.weldstock.inventory.model.formatQty(cartState.totalUnits)} units",
                    color = CardWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardWhite)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                WeldIconCart(tint = barColor, size = 16.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Open Cart →",
                    color = barColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
