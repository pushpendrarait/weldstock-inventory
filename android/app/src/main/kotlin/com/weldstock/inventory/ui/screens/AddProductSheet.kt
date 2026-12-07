package com.weldstock.inventory.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.weldstock.inventory.data.InventoryRepository
import com.weldstock.inventory.model.Category
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.ui.components.WeldIconCamera
import com.weldstock.inventory.ui.theme.*
import com.weldstock.inventory.util.CompressedImageResult
import com.weldstock.inventory.util.ImageCompressor
import kotlinx.coroutines.launch

@Composable
fun AddProductSheet(
    categories: List<Category>,
    preselectedCategoryId: String?,
    repository: InventoryRepository,
    productToEdit: Product? = null,
    activeDepotName: String? = null,
    onDismiss: () -> Unit,
    onProductCreated: (Product) -> Unit = {},
    onProductUpdated: (Product) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEditMode = productToEdit != null

    var createNewCategory by remember(productToEdit?.productId) { mutableStateOf(categories.isEmpty()) }
    var selectedCategoryId by remember(categories, preselectedCategoryId, productToEdit?.productId) {
        mutableStateOf(
            productToEdit?.categoryId
                ?: preselectedCategoryId?.takeIf { id -> categories.any { it.categoryId == id } }
                ?: categories.firstOrNull()?.categoryId
        )
    }
    var newCategoryName by remember(productToEdit?.productId) { mutableStateOf("") }

    var productName by remember(productToEdit?.productId) { mutableStateOf(productToEdit?.name ?: "") }
    var brand by remember(productToEdit?.productId) { mutableStateOf(productToEdit?.brand ?: "") }
    var sizeSpec by remember(productToEdit?.productId) { mutableStateOf(productToEdit?.sizeSpec ?: "") }
    var sku by remember(productToEdit?.productId) { mutableStateOf(productToEdit?.sku ?: "") }
    var unit by remember(productToEdit?.productId) { mutableStateOf(productToEdit?.unit ?: "Boxes") }
    var openingStockText by remember(productToEdit?.productId) {
        mutableStateOf(com.weldstock.inventory.model.formatQty(productToEdit?.stockQuantity ?: 0.0))
    }
    var minAlertText by remember(productToEdit?.productId) {
        mutableStateOf(com.weldstock.inventory.model.formatQty(productToEdit?.minStockAlert ?: 10.0))
    }

    var compressedImage by remember(productToEdit?.productId) { mutableStateOf<CompressedImageResult?>(null) }
    var previewBitmap by remember(productToEdit?.productId) { mutableStateOf<ImageBitmap?>(null) }
    var removeExistingImage by remember(productToEdit?.productId) { mutableStateOf(false) }
    var isCompressing by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(productToEdit?.productId, productToEdit?.hasImage) {
        val editing = productToEdit
        if (editing != null && editing.hasImage && !removeExistingImage && compressedImage == null) {
            previewBitmap = repository.imageCache.getOrFetch(editing.productId, editing.updatedAtMs)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            isCompressing = true
            formError = null
            scope.launch {
                val res = ImageCompressor.compressUriToJpeg(context, uri)
                isCompressing = false
                if (res.isSuccess) {
                    val img = res.getOrThrow()
                    compressedImage = img
                    removeExistingImage = false
                    previewBitmap = BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size)?.asImageBitmap()
                } else {
                    formError = res.exceptionOrNull()?.message ?: "Could not process selected photo"
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, CardBorder, RoundedCornerShape(22.dp)),
            colors = CardDefaults.cardColors(containerColor = CardWhite)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (isEditMode) "Edit Product" else "Add New Product",
                            color = Slate900,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (productToEdit != null) {
                                "Update SKU details or stock in ${activeDepotName ?: productToEdit.depotName ?: "depot"}"
                            } else {
                                "Select category or create a new one • ${activeDepotName ?: "Active Depot"}"
                            },
                            color = Slate600,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("✕", color = Slate600, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Category Mode Switch (Existing vs New Category)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MarketBg)
                        .padding(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (!createNewCategory) BrandEmerald else MarketBg)
                            .clickable(enabled = categories.isNotEmpty()) {
                                createNewCategory = false
                                formError = null
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Existing Category",
                            color = if (!createNewCategory) CardWhite else Slate600,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (createNewCategory) BrandEmerald else MarketBg)
                            .clickable {
                                createNewCategory = true
                                formError = null
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ New Category",
                            color = if (createNewCategory) CardWhite else Slate600,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (!createNewCategory && categories.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories, key = { it.categoryId }) { cat ->
                            val selected = cat.categoryId == selectedCategoryId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (selected) BrandEmeraldLight else SurfaceMuted)
                                    .border(1.dp, if (selected) BrandEmerald else CardBorder, RoundedCornerShape(18.dp))
                                    .clickable { selectedCategoryId = cat.categoryId }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = cat.name,
                                    color = if (selected) BrandEmeraldDark else Slate600,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = {
                            newCategoryName = it
                            formError = null
                        },
                        label = { Text("New Category Name *") },
                        placeholder = { Text("e.g., Brazing Alloys") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Product Name
                OutlinedTextField(
                    value = productName,
                    onValueChange = {
                        productName = it
                        formError = null
                    },
                    label = { Text("Product Name *") },
                    placeholder = { Text("e.g., Mangalam 6013") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Brand (Optional)") },
                        placeholder = { Text("Mangalam") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text("SKU (Optional)") },
                        placeholder = { Text("MNG-6013-315") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = sizeSpec,
                    onValueChange = { sizeSpec = it },
                    label = { Text("Gauge / Size Spec (Optional)") },
                    placeholder = { Text("e.g., 3.15mm x 350mm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Unit Selector Chips + Custom Input
                Text(
                    text = "UNIT OF MEASURE",
                    color = Slate600,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Boxes", "Spools", "Pieces", "Pairs", "Sets", "Packets", "Rolls", "Tubes")) { u ->
                        val selected = unit.equals(u, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) BrandEmerald else SurfaceMuted)
                                .border(1.dp, if (selected) BrandEmerald else CardBorder, RoundedCornerShape(16.dp))
                                .clickable { unit = u }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = u,
                                color = if (selected) CardWhite else Slate600,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = openingStockText,
                        onValueChange = { openingStockText = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
                        label = {
                            Text(if (isEditMode) "Depot Stock" else "Opening Stock")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minAlertText,
                        onValueChange = { minAlertText = it.filter { c -> c.isDigit() || c == '.' }.take(8) },
                        label = { Text("Low Stock Alert") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Optional Device Image Picker
                Text(
                    text = "PRODUCT PHOTO (OPTIONAL)",
                    color = Slate600,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                if (previewBitmap != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceMuted)
                            .border(1.dp, BrandEmeraldBorder, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            bitmap = previewBitmap!!,
                            contentDescription = "Selected product image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (compressedImage != null) "Compressed JPEG Ready" else "Existing Product Photo",
                                color = BrandEmeraldDark,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (compressedImage != null) {
                                    "${compressedImage!!.width}x${compressedImage!!.height}px • ${compressedImage!!.sizeKb} KB"
                                } else {
                                    "Tap Remove to clear or replace image"
                                },
                                color = Slate600,
                                fontSize = 11.sp
                            )
                        }
                        TextButton(
                            onClick = {
                                compressedImage = null
                                previewBitmap = null
                                removeExistingImage = true
                            }
                        ) {
                            Text("Remove", color = SellCrimson, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceMuted)
                            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                            .clickable(enabled = !isCompressing) {
                                imagePickerLauncher.launch("image/*")
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        WeldIconCamera(tint = BrandEmerald, size = 20.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isCompressing) "Compressing photo..." else "Pick Photo from Device (Optional)",
                            color = BrandEmeraldDark,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (formError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SellCrimsonLight)
                            .border(1.dp, SellCrimsonBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(formError!!, color = SellCrimson, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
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
                        Text("Cancel", color = Slate600, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            if (productName.trim().length < 2) {
                                formError = "Product name must be at least 2 characters (e.g., Mangalam 6013)"
                                return@Button
                            }
                            if (createNewCategory && newCategoryName.isBlank()) {
                                formError = "Enter a new category name or select an existing category"
                                return@Button
                            }
                            if (!createNewCategory && selectedCategoryId.isNullOrBlank()) {
                                formError = "Please select a category"
                                return@Button
                            }
                            isSaving = true
                            formError = null
                            scope.launch {
                                if (productToEdit != null) {
                                    val res = repository.updateProduct(
                                        productId = productToEdit.productId,
                                        categoryId = if (createNewCategory) null else selectedCategoryId,
                                        newCategoryName = if (createNewCategory) newCategoryName else null,
                                        name = productName,
                                        brand = brand,
                                        sizeSpec = sizeSpec,
                                        sku = sku,
                                        unit = unit,
                                        stockQuantity = openingStockText.toDoubleOrNull()?.let { com.weldstock.inventory.model.roundQty(it) } ?: 0.0,
                                        minStockAlert = minAlertText.toDoubleOrNull()?.let { com.weldstock.inventory.model.roundQty(it) } ?: 10.0,
                                        imageBytes = compressedImage?.bytes,
                                        removeImage = removeExistingImage && compressedImage == null
                                    )
                                    isSaving = false
                                    if (res.isSuccess) {
                                        onProductUpdated(res.getOrThrow())
                                    } else {
                                        formError = res.exceptionOrNull()?.message ?: "Failed to update product"
                                    }
                                } else {
                                    val res = repository.createProduct(
                                        categoryId = if (createNewCategory) null else selectedCategoryId,
                                        newCategoryName = if (createNewCategory) newCategoryName else null,
                                        name = productName,
                                        brand = brand,
                                        sizeSpec = sizeSpec,
                                        sku = sku,
                                        unit = unit,
                                        openingStock = openingStockText.toDoubleOrNull()?.let { com.weldstock.inventory.model.roundQty(it) } ?: 0.0,
                                        minStockAlert = minAlertText.toDoubleOrNull()?.let { com.weldstock.inventory.model.roundQty(it) } ?: 10.0,
                                        imageBytes = compressedImage?.bytes
                                    )
                                    isSaving = false
                                    if (res.isSuccess) {
                                        onProductCreated(res.getOrThrow())
                                    } else {
                                        formError = res.exceptionOrNull()?.message ?: "Failed to create product"
                                    }
                                }
                            }
                        },
                        enabled = !isSaving && !isCompressing,
                        modifier = Modifier.weight(1.4f),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = when {
                                isSaving -> "Saving..."
                                isEditMode -> "Update Product"
                                else -> "Save Product"
                            },
                            color = CardWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
