import PhotosUI
import SwiftUI

struct AddEditProductSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var appStore: AppStore

    let categories: [Category]
    let preselectedCategoryId: String?
    let productToEdit: Product?
    let activeDepotName: String?
    let onSaved: (Product, Bool) -> Void

    @State private var createNewCategory: Bool
    @State private var selectedCategoryId: String?
    @State private var newCategoryName = ""

    @State private var productName: String
    @State private var brand: String
    @State private var sizeSpec: String
    @State private var sku: String
    @State private var unit: String
    @State private var stockText: String
    @State private var minAlertText: String

    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var compressedImageData: Data?
    @State private var compressedDimensions: (width: Int, height: Int)?
    @State private var previewImage: UIImage?
    @State private var removeExistingImage = false
    @State private var isCompressing = false
    @State private var isSaving = false
    @State private var formError: String?

    private let unitOptions = ["Boxes", "Spools", "Pieces", "Pairs", "Sets", "Packets", "Rolls", "Tubes"]

    init(
        categories: [Category],
        preselectedCategoryId: String?,
        productToEdit: Product? = nil,
        activeDepotName: String? = nil,
        onSaved: @escaping (Product, Bool) -> Void
    ) {
        self.categories = categories
        self.preselectedCategoryId = preselectedCategoryId
        self.productToEdit = productToEdit
        self.activeDepotName = activeDepotName
        self.onSaved = onSaved

        _createNewCategory = State(initialValue: categories.isEmpty)
        let resolvedCategoryId = productToEdit?.categoryId
            ?? preselectedCategoryId.flatMap { id in categories.contains(where: { $0.categoryId == id }) ? id : nil }
            ?? categories.first?.categoryId
        _selectedCategoryId = State(initialValue: resolvedCategoryId)

        _productName = State(initialValue: productToEdit?.name ?? "")
        _brand = State(initialValue: productToEdit?.brand ?? "")
        _sizeSpec = State(initialValue: productToEdit?.sizeSpec ?? "")
        _sku = State(initialValue: productToEdit?.sku ?? "")
        _unit = State(initialValue: productToEdit?.unit ?? "Boxes")
        _stockText = State(initialValue: formatQty(productToEdit?.stockQuantity ?? 0.0))
        _minAlertText = State(initialValue: formatQty(productToEdit?.minStockAlert ?? 10.0))
    }

    private var isEditMode: Bool { productToEdit != nil }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(
                        isEditMode
                        ? "Update SKU details or stock in \(activeDepotName ?? productToEdit?.depotName ?? "depot")"
                        : "Select category or create a new one • \(activeDepotName ?? "Active Depot")"
                    )
                    .font(.system(size: 12))
                    .foregroundColor(.slate600)

                    // Category Mode Switch (Existing vs + New Category)
                    HStack(spacing: 4) {
                        Button {
                            guard !categories.isEmpty else { return }
                            createNewCategory = false
                            formError = nil
                        } label: {
                            Text("Existing Category")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(!createNewCategory ? .cardWhite : .slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 9)
                                .background(!createNewCategory ? Color.brandEmerald : Color.marketBg)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(categories.isEmpty)

                        Button {
                            createNewCategory = true
                            formError = nil
                        } label: {
                            Text("+ New Category")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(createNewCategory ? .cardWhite : .slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 9)
                                .background(createNewCategory ? Color.brandEmerald : Color.marketBg)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(4)
                    .background(Color.marketBg)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if !createNewCategory && !categories.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(categories) { cat in
                                    let selected = cat.categoryId == selectedCategoryId
                                    Button {
                                        selectedCategoryId = cat.categoryId
                                        formError = nil
                                    } label: {
                                        Text(cat.name)
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundColor(selected ? .brandEmeraldDark : .slate600)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 7)
                                            .background(selected ? Color.brandEmeraldLight : Color.surfaceMuted)
                                            .overlay(
                                                Capsule().stroke(selected ? Color.brandEmerald : Color.cardBorder, lineWidth: 1)
                                            )
                                            .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    } else {
                        fieldBlock(label: "New Category Name *", placeholder: "e.g., Brazing Alloys", text: $newCategoryName)
                    }

                    fieldBlock(label: "Product Name *", placeholder: "e.g., Mangalam 6013", text: $productName)

                    HStack(spacing: 10) {
                        fieldBlock(label: "Brand (Optional)", placeholder: "Mangalam", text: $brand)
                        fieldBlock(label: "SKU (Optional)", placeholder: "MNG-6013-315", text: $sku)
                    }

                    fieldBlock(label: "Gauge / Size Spec (Optional)", placeholder: "e.g., 3.15mm x 350mm", text: $sizeSpec)

                    // Unit Selector Chips
                    VStack(alignment: .leading, spacing: 6) {
                        Text("UNIT OF MEASURE")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.slate600)

                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(unitOptions, id: \.self) { option in
                                    let selected = unit.caseInsensitiveCompare(option) == .orderedSame
                                    Button {
                                        unit = option
                                    } label: {
                                        Text(option)
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundColor(selected ? .cardWhite : .slate600)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 7)
                                            .background(selected ? Color.brandEmerald : Color.surfaceMuted)
                                            .overlay(
                                                Capsule().stroke(selected ? Color.brandEmerald : Color.cardBorder, lineWidth: 1)
                                            )
                                            .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }

                    HStack(spacing: 10) {
                        numericBlock(
                            label: isEditMode ? "Depot Stock" : "Opening Stock",
                            text: $stockText,
                            maxDigits: 5
                        )
                        numericBlock(
                            label: "Low Stock Alert",
                            text: $minAlertText,
                            maxDigits: 4
                        )
                    }

                    // Optional Photo Picker
                    VStack(alignment: .leading, spacing: 6) {
                        Text("PRODUCT PHOTO (OPTIONAL)")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.slate600)

                        if let previewImage {
                            HStack(spacing: 12) {
                                Image(uiImage: previewImage)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 64, height: 64)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(compressedImageData != nil ? "Compressed JPEG Ready" : "Existing Product Photo")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(.brandEmeraldDark)

                                    if let data = compressedImageData, let dims = compressedDimensions {
                                        let kb = max(1, data.count / 1024)
                                        Text("\(dims.width)x\(dims.height)px • \(kb) KB")
                                            .font(.system(size: 11))
                                            .foregroundColor(.slate600)
                                    } else {
                                        Text("Tap Remove to clear or replace image")
                                            .font(.system(size: 11))
                                            .foregroundColor(.slate600)
                                    }
                                }

                                Spacer()

                                Button("Remove") {
                                    compressedImageData = nil
                                    compressedDimensions = nil
                                    self.previewImage = nil
                                    selectedPhotoItem = nil
                                    removeExistingImage = true
                                }
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.sellCrimson)
                            }
                            .padding(10)
                            .background(Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(Color.brandEmeraldBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        } else {
                            PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                                HStack(spacing: 8) {
                                    if isCompressing {
                                        ProgressView().tint(.brandEmerald)
                                    } else {
                                        Image(systemName: "camera.fill")
                                            .font(.system(size: 16, weight: .semibold))
                                            .foregroundColor(.brandEmerald)
                                    }
                                    Text(isCompressing ? "Compressing photo..." : "Pick Photo from Device (Optional)")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(.brandEmeraldDark)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(14)
                                .background(Color.surfaceMuted)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .stroke(Color.cardBorder, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                            }
                            .disabled(isCompressing)
                        }
                    }

                    if let formError {
                        ErrorBannerView(message: formError)
                    }

                    HStack(spacing: 10) {
                        Button {
                            dismiss()
                        } label: {
                            Text("Cancel")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 13)
                                .background(Color.cardWhite)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .stroke(Color.cardBorder, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)

                        Button {
                            saveProduct()
                        } label: {
                            HStack(spacing: 6) {
                                if isSaving {
                                    ProgressView().tint(.cardWhite)
                                }
                                Text(isSaving ? "Saving..." : (isEditMode ? "Update Product" : "Save Product"))
                                    .font(.system(size: 14, weight: .bold))
                                    .foregroundColor(.cardWhite)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                            .background(Color.brandEmerald)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(isSaving || isCompressing)
                    }
                    .padding(.top, 4)
                }
                .padding(18)
            }
            .background(Color.cardWhite)
            .navigationTitle(isEditMode ? "Edit Product" : "Add New Product")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
        .task {
            if let editing = productToEdit,
               editing.hasImage,
               !removeExistingImage,
               compressedImageData == nil {
                if let existing = await appStore.loadProductImage(for: editing) {
                    previewImage = existing
                }
            }
        }
        .onChange(of: selectedPhotoItem) { newItem in
            guard let newItem else { return }
            isCompressing = true
            formError = nil
            Task {
                defer { isCompressing = false }
                guard let rawData = try? await newItem.loadTransferable(type: Data.self),
                      let uiImage = UIImage(data: rawData),
                      let compressed = AppStore.compressImageToJPEG(uiImage, maxEdge: 800, initialQuality: 0.78) else {
                    formError = "Could not process selected photo"
                    return
                }
                compressedImageData = compressed.data
                compressedDimensions = (compressed.width, compressed.height)
                previewImage = UIImage(data: compressed.data) ?? uiImage
                removeExistingImage = false
            }
        }
    }

    @ViewBuilder
    private func fieldBlock(label: String, placeholder: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.slate600)
            TextField(placeholder, text: text)
                .padding(11)
                .background(Color.surfaceMuted)
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .onChange(of: text.wrappedValue) { _ in formError = nil }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func numericBlock(label: String, text: Binding<String>, maxDigits: Int) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.slate600)
            TextField("0", text: text)
                .keyboardType(.decimalPad)
                .padding(11)
                .background(Color.surfaceMuted)
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .onChange(of: text.wrappedValue) { newVal in
                    let filtered = sanitizeDecimalText(newVal, maxLength: max(maxDigits, 10))
                    if filtered != newVal { text.wrappedValue = filtered }
                    formError = nil
                }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func saveProduct() {
        let cleanName = productName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            formError = "Product name must be at least 2 characters (e.g., Mangalam 6013)"
            return
        }
        let cleanNewCat = newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines)
        if createNewCategory && cleanNewCat.isEmpty {
            formError = "Enter a new category name or select an existing category"
            return
        }
        if !createNewCategory && (selectedCategoryId ?? "").isEmpty {
            formError = "Please select a category"
            return
        }

        isSaving = true
        formError = nil

        Task {
            do {
                if let editing = productToEdit {
                    let updated = try await appStore.updateProduct(
                        productId: editing.productId,
                        categoryId: createNewCategory ? nil : selectedCategoryId,
                        newCategoryName: createNewCategory ? cleanNewCat : nil,
                        name: cleanName,
                        brand: brand,
                        sizeSpec: sizeSpec,
                        sku: sku,
                        unit: unit,
                        stockQuantity: roundQty(Double(stockText) ?? 0.0),
                        minStockAlert: roundQty(Double(minAlertText) ?? 10.0),
                        imageData: compressedImageData,
                        removeImage: removeExistingImage && compressedImageData == nil
                    )
                    isSaving = false
                    dismiss()
                    onSaved(updated, true)
                } else {
                    let created = try await appStore.createProduct(
                        categoryId: createNewCategory ? nil : selectedCategoryId,
                        newCategoryName: createNewCategory ? cleanNewCat : nil,
                        name: cleanName,
                        brand: brand,
                        sizeSpec: sizeSpec,
                        sku: sku,
                        unit: unit,
                        openingStock: roundQty(Double(stockText) ?? 0.0),
                        minStockAlert: roundQty(Double(minAlertText) ?? 10.0),
                        imageData: compressedImageData
                    )
                    isSaving = false
                    dismiss()
                    onSaved(created, false)
                }
            } catch {
                isSaving = false
                formError = error.localizedDescription
            }
        }
    }
}
