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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.ui.components.WeldIconGear
import com.weldstock.inventory.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    repository: InventoryRepository,
    onOpenServerSettings: () -> Unit
) {
    val isServerOnline by repository.isBackendConnected.collectAsState()
    val backendUrl by repository.backendUrl.collectAsState()
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(0) } // 0: Sign In, 1: Sign Up
    var isSubmitting by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }

    // Login Fields
    var loginUsername by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }

    // Register Fields
    var regFullName by remember { mutableStateOf("") }
    var regBusinessName by remember { mutableStateOf("") }
    var regUsername by remember { mutableStateOf("") }
    var regPassword by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MarketBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Top Header with Server Status & Settings Gear
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardWhite)
                    .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenServerSettings)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isServerOnline) BrandEmerald else InstamartAmber)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isServerOnline) "Cloud API Online" else "Warming / Tap to Check",
                    color = Slate600,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardWhite)
                    .border(1.dp, CardBorder, CircleShape)
                    .clickable(onClick = onOpenServerSettings),
                contentAlignment = Alignment.Center
            ) {
                WeldIconGear(tint = Slate900, size = 20.dp)
            }
        }

        // Brand Hero Banner (BigBasket / Instamart Fresh Industrial Identity)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BrandEmerald),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(InstamartAmber)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "WELDING CONSUMABLES DEPOT",
                        color = Slate900,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "WeldStock Inventory",
                    color = CardWhite,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Category-first electrode, filler wire & safety gear stock control with Bill & Challan ledger.",
                    color = CardWhite.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // Main Auth Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CardBorder, RoundedCornerShape(20.dp)),
            colors = CardDefaults.cardColors(containerColor = CardWhite),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Segmented Login / Sign Up Switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MarketBg)
                        .padding(4.dp)
                ) {
                    listOf("Sign In", "Create Account").forEachIndexed { idx, title ->
                        val active = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) BrandEmerald else MarketBg)
                                .clickable {
                                    selectedTab = idx
                                    authError = null
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                color = if (active) CardWhite else Slate600,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (selectedTab == 0) {
                    OutlinedTextField(
                        value = loginUsername,
                        onValueChange = {
                            loginUsername = it
                            authError = null
                        },
                        label = { Text("Username") },
                        placeholder = { Text("e.g., operator1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = loginPassword,
                        onValueChange = {
                            loginPassword = it
                            authError = null
                        },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) "Hide" else "Show", color = BrandEmerald, fontSize = 12.sp)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (authError != null) {
                        ErrorPill(authError!!)
                    }

                    Button(
                        onClick = {
                            if (loginUsername.isBlank() || loginPassword.isBlank()) {
                                authError = "Please enter username and password"
                                return@Button
                            }
                            isSubmitting = true
                            authError = null
                            scope.launch {
                                val res = repository.login(loginUsername, loginPassword)
                                isSubmitting = false
                                if (res.isFailure) {
                                    authError = res.exceptionOrNull()?.message ?: "Sign in failed"
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (isSubmitting) "Signing In..." else "Sign In",
                            color = CardWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Quick Fill Demo Operator Chip & Admin Note
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceMuted)
                            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "QUICK TEST CREDENTIALS",
                            color = Slate600,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.2f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BrandEmeraldLight)
                                    .border(1.dp, BrandEmeraldBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        loginUsername = "operator1"
                                        loginPassword = "WeldStock@2026"
                                        authError = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Fill Operator (operator1)",
                                    color = BrandEmeraldDark,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(0.9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AmberTint)
                                    .border(1.dp, AmberBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        loginUsername = "admin"
                                        loginPassword = "WeldAdmin@2026"
                                        authError = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Admin (admin)",
                                    color = InstamartOrange,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "Demo operator: operator1 / WeldStock@2026 • Admin: admin / WeldAdmin@2026",
                            color = Slate400,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    // Create Account Form
                    OutlinedTextField(
                        value = regFullName,
                        onValueChange = {
                            regFullName = it
                            authError = null
                        },
                        label = { Text("Full Name *") },
                        placeholder = { Text("e.g., Ramesh Kumar") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = regBusinessName,
                        onValueChange = { regBusinessName = it },
                        label = { Text("Business / Depot Name (Optional)") },
                        placeholder = { Text("e.g., Bharat Welding Hardware") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = regUsername,
                        onValueChange = {
                            regUsername = it
                            authError = null
                        },
                        label = { Text("Username *") },
                        placeholder = { Text("e.g., welder_amit") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = regPassword,
                        onValueChange = {
                            regPassword = it
                            authError = null
                        },
                        label = { Text("Password (min 6 chars) *") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) "Hide" else "Show", color = BrandEmerald, fontSize = 12.sp)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (authError != null) {
                        ErrorPill(authError!!)
                    }

                    Button(
                        onClick = {
                            val cleanName = regFullName.trim()
                            val cleanUser = regUsername.trim()
                            when {
                                cleanName.length < 2 -> authError = "Full Name must be at least 2 characters"
                                cleanUser.length < 3 -> authError = "Username must be at least 3 characters"
                                !cleanUser.matches(Regex("^[a-zA-Z0-9._-]+$")) ->
                                    authError = "Username may only contain letters, numbers, dots, underscores, or hyphens"
                                regPassword.length < 6 -> authError = "Password must be at least 6 characters"
                                else -> {
                                    isSubmitting = true
                                    authError = null
                                    scope.launch {
                                        val res = repository.register(
                                            fullName = regFullName,
                                            businessName = regBusinessName,
                                            username = regUsername,
                                            password = regPassword
                                        )
                                        isSubmitting = false
                                        if (res.isFailure) {
                                            authError = res.exceptionOrNull()?.message ?: "Registration failed"
                                        }
                                    }
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (isSubmitting) "Creating Account..." else "Create Account & Enter",
                            color = CardWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Text(
            text = "API Endpoint: $backendUrl",
            color = Slate400,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun ErrorPill(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SellCrimsonLight)
            .border(1.dp, SellCrimsonBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(
            text = message,
            color = SellCrimson,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
