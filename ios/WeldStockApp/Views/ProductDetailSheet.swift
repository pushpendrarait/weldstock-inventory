import SwiftUI

struct ProductDetailSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var appStore: AppStore

    let product: Product
    let category: Category?
    let currentCartQuantity: Double
    let activeCartMode: CartMode?
    let isAdmin: Bool

    let onEditProduct: () -> Void
    let onDeleteProduct: () -> Void
    let onStageQuantity: (CartMode, Double) -> Void

    @State private var selectedMode: CartMode
    @State private var qtyText: String
    @State private var errorText: String?

    init(
        product: Product,
        category: Category?,
        currentCartQuantity: Double,
        activeCartMode: CartMode?,
        isAdmin: Bool,
        onEditProduct: @escaping () -> Void,
        onDeleteProduct: @escaping () -> Void,
        onStageQuantity: @escaping (CartMode, Double) -> Void
    ) {
        self.product = product
        self.category = category
        self.currentCartQuantity = currentCartQuantity
        self.activeCartMode = activeCartMode
        self.isAdmin = isAdmin
        self.onEditProduct = onEditProduct
        self.onDeleteProduct = onDeleteProduct
        self.onStageQuantity = onStageQuantity

        let initialMode: CartMode = {
            if let activeCartMode, !(activeCartMode == .sell && product.stockQuantity <= 0) {
                return activeCartMode
            }
            return .add
        }()
        _selectedMode = State(initialValue: initialMode)
        _qtyText = State(initialValue: currentCartQuantity > 0 ? formatQty(currentCartQuantity) : "10")
    }

    var body: some View {
        let accent = Color(hex: category?.accentColorHex ?? "#0C831F", fallback: .brandEmerald)
        let ctaColor: Color = selectedMode == .add ? .brandEmerald : .sellCrimson

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    // Header with Thumbnail & Specs
                    HStack(alignment: .center, spacing: 12) {
                        ProductThumbnailView(
                            product: product,
                            iconKey: category?.iconKey ?? "electrode",
                            accent: accent,
                            size: 78,
                            cornerRadius: 14
                        )

                        VStack(alignment: .leading, spacing: 3) {
                            Text(category?.name ?? product.categoryName)
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(accent)
                            Text(product.name)
                                .font(.system(size: 18, weight: .heavy))
                                .foregroundColor(.slate900)

                            let spec = [product.brand, product.sizeSpec, product.sku]
                                .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
                                .filter { !$0.isEmpty }
                                .joined(separator: " • ")
                            if !spec.isEmpty {
                                Text(spec)
                                    .font(.system(size: 12))
                                    .foregroundColor(.slate600)
                            }
                        }
                    }

                    // Live Stock Banner
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Depot Stock (\(product.depotName ?? appStore.selectedDepot?.name ?? "Active Depot"))")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(.slate600)
                            if abs(product.totalGlobalStock - product.stockQuantity) > 1e-6 {
                                Text("All Depots Total: \(formatQty(product.totalGlobalStock)) \(product.unit)")
                                    .font(.system(size: 10))
                                    .foregroundColor(.slate400)
                            }
                        }

                        Spacer()

                        Text("\(formatQty(product.stockQuantity)) \(product.unit)")
                            .font(.system(size: 16, weight: .heavy))
                            .foregroundColor(product.isLowStock ? .instamartOrange : .brandEmeraldDark)
                    }
                    .padding(12)
                    .background(product.isLowStock ? Color.amberTint : Color.brandEmeraldLight)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(product.isLowStock ? Color.amberBorder : Color.brandEmeraldBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if isAdmin {
                        HStack(spacing: 10) {
                            Button {
                                dismiss()
                                onEditProduct()
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: "pencil")
                                        .font(.system(size: 13, weight: .bold))
                                    Text("Edit Product")
                                        .font(.system(size: 12, weight: .bold))
                                }
                                .foregroundColor(.electricBlue)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(Color.electricBlueTint)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .stroke(Color.electricBlue, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)

                            Button {
                                dismiss()
                                onDeleteProduct()
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: "trash.fill")
                                        .font(.system(size: 13, weight: .bold))
                                    Text("Delete Product")
                                        .font(.system(size: 12, weight: .bold))
                                }
                                .foregroundColor(.sellCrimson)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(Color.sellCrimsonLight)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .stroke(Color.sellCrimson, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    Text("CHOOSE INVENTORY ACTION")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(.slate600)

                    HStack(spacing: 10) {
                        let addActive = selectedMode == .add
                        Button {
                            selectedMode = .add
                            errorText = nil
                        } label: {
                            Text("+ Add Stock")
                                .font(.system(size: 13, weight: .heavy))
                                .foregroundColor(addActive ? .cardWhite : .brandEmeraldDark)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(addActive ? Color.brandEmerald : Color.brandEmeraldLight)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .stroke(Color.brandEmerald, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)

                        let canSell = product.stockQuantity > 0
                        let sellActive = selectedMode == .sell
                        Button {
                            selectedMode = .sell
                            errorText = nil
                        } label: {
                            Text(canSell ? "- Sell / Out" : "Out of Stock")
                                .font(.system(size: 13, weight: .heavy))
                                .foregroundColor(!canSell ? .slate400 : (sellActive ? .cardWhite : .sellCrimson))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(!canSell ? Color.surfaceMuted : (sellActive ? Color.sellCrimson : Color.sellCrimsonLight))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .stroke(canSell ? Color.sellCrimson : Color.cardBorder, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(!canSell)
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Exact Quantity (\(product.unit))")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.slate600)
                        TextField("Enter quantity", text: $qtyText)
                            .keyboardType(.decimalPad)
                            .font(.system(size: 17, weight: .bold))
                            .padding(12)
                            .background(Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .onChange(of: qtyText) { newVal in
                                let filtered = sanitizeDecimalText(newVal, maxLength: 10)
                                if filtered != newVal { qtyText = filtered }
                                errorText = nil
                            }
                    }

                    HStack(spacing: 8) {
                        ForEach([5, 10, 25, 50, 100], id: \.self) { preset in
                            Button {
                                qtyText = String(preset)
                                errorText = nil
                            } label: {
                                Text("\(preset)")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(.slate900)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(Color.surfaceMuted)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                                            .stroke(Color.cardBorder, lineWidth: 1)
                                    )
                                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if let errorText {
                        ErrorBannerView(message: errorText)
                    }

                    Button {
                        guard let rawQty = Double(qtyText), rawQty > 0 else {
                            errorText = "Enter a valid positive quantity"
                            return
                        }
                        let qty = roundQty(rawQty)
                        if selectedMode == .sell && qty > product.stockQuantity + 1e-6 {
                            errorText = "Cannot sell \(formatQty(qty)) \(product.unit); only \(formatQty(product.stockQuantity)) in stock"
                            return
                        }
                        dismiss()
                        onStageQuantity(selectedMode, qty)
                    } label: {
                        Text("Confirm \(selectedMode.shortLabel) Quantity")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.cardWhite)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .background(ctaColor)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
                .padding(18)
            }
            .background(Color.cardWhite)
            .navigationTitle("Product Details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }
}
