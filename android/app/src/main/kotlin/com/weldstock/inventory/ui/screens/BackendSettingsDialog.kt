package com.weldstock.inventory.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.network.WeldApiClient
import com.weldstock.inventory.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun BackendSettingsDialog(
    repository: InventoryRepository,
    onDismiss: () -> Unit
) {
    val currentUrl by repository.backendUrl.collectAsState()
    val isConnected by repository.isBackendConnected.collectAsState()
    val healthStatus by repository.healthStatus.collectAsState()

    val scope = rememberCoroutineScope()
    var inputUrl by remember(currentUrl) { mutableStateOf(currentUrl) }
    var isChecking by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        isChecking = true
        repository.checkHealth()
        isChecking = false
    }

    val normalized = WeldApiClient.normalizeBaseUrl(inputUrl)
    val isRenderPreset = normalized == WeldApiClient.RENDER_PROD_URL
    val isEmulatorPreset = normalized == WeldApiClient.EMULATOR_LOCAL_URL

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
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Backend Server Settings",
                            color = Slate900,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Java 21 Render Middleware + Neon PostgreSQL",
                            color = Slate600,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("✕", color = Slate600, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Live Health Card
                val pillColor = when {
                    isChecking -> ElectricBlue
                    isConnected -> BrandEmerald
                    else -> InstamartOrange
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isConnected) BrandEmeraldLight else AmberTint)
                        .border(1.dp, if (isConnected) BrandEmeraldBorder else AmberBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(pillColor)
                            )
                            Text(
                                text = when {
                                    isChecking -> "Pinging /api/v1/health..."
                                    isConnected -> "API Online • ${healthStatus?.latencyMs ?: 0}ms"
                                    else -> "Backend Unreachable / Sleeping"
                                },
                                color = if (isConnected) BrandEmeraldDark else InstamartOrange,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Service: ${healthStatus?.service ?: "weldstock-inventory-api"} | DB: ${healthStatus?.database ?: "Pending"}",
                            color = Slate600,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Text(
                    text = "QUICK PRESETS",
                    color = Slate600,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PresetButton(
                        label = "Render Cloud",
                        selected = isRenderPreset,
                        onClick = { inputUrl = WeldApiClient.RENDER_PROD_URL },
                        modifier = Modifier.weight(1f)
                    )
                    PresetButton(
                        label = "Emulator (10.0.2.2)",
                        selected = isEmulatorPreset,
                        onClick = { inputUrl = WeldApiClient.EMULATOR_LOCAL_URL },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = {
                        inputUrl = it
                        statusBanner = null
                    },
                    label = { Text("Backend Base URL") },
                    placeholder = { Text(WeldApiClient.RENDER_PROD_URL) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (statusBanner != null) {
                    Text(
                        text = statusBanner!!,
                        color = if (isConnected) BrandEmeraldDark else InstamartOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Close", color = Slate600, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            val clean = WeldApiClient.normalizeBaseUrl(inputUrl)
                            if (clean.isEmpty()) {
                                statusBanner = "Enter a valid http:// or https:// base URL"
                                return@Button
                            }
                            inputUrl = clean
                            isChecking = true
                            statusBanner = "Pinging $clean/api/v1/health..."
                            scope.launch {
                                val res = repository.updateBackendUrl(clean)
                                isChecking = false
                                statusBanner = if (res?.isOnline == true) {
                                    "Connected (${res.database}) in ${res.latencyMs}ms"
                                } else {
                                    "Saved URL, but /api/v1/health did not respond yet."
                                }
                            }
                        },
                        enabled = !isChecking,
                        modifier = Modifier.weight(1.4f),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isChecking) "Pinging..." else "Ping & Save",
                            color = CardWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BrandEmeraldLight else SurfaceMuted)
            .border(1.dp, if (selected) BrandEmerald else CardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) BrandEmeraldDark else Slate600,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
