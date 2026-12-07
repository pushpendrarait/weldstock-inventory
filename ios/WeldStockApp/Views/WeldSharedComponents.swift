import SwiftUI

struct ErrorBannerView: View {
    let message: String

    var body: some View {
        Text(message)
            .font(.system(size: 12, weight: .semibold))
            .foregroundColor(.sellCrimson)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(10)
            .background(Color.sellCrimsonLight)
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .stroke(Color.sellCrimsonBorder, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

struct ProductThumbnailView: View {
    @EnvironmentObject private var appStore: AppStore
    let product: Product
    let iconKey: String
    let accent: Color
    var size: CGFloat = 76
    var cornerRadius: CGFloat = 12

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .fill(accent.opacity(0.10))

            if let uiImage = appStore.cachedImage(for: product) {
                Image(uiImage: uiImage)
                    .resizable()
                    .scaledToFill()
            } else {
                Image(systemName: CategoryIconHelper.sfSymbolName(for: iconKey))
                    .font(.system(size: size * 0.40, weight: .semibold))
                    .foregroundColor(accent)
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .stroke(Color.cardBorder, lineWidth: 1)
        )
        .task(id: "\(product.productId)_\(product.updatedAt)_\(product.hasImage)") {
            if product.hasImage && appStore.cachedImage(for: product) == nil {
                _ = await appStore.loadProductImage(for: product)
            }
        }
    }
}

func sanitizeDecimalText(_ raw: String, maxLength: Int = 10) -> String {
    var out = ""
    var seenDot = false
    for ch in raw {
        if ch.isNumber {
            out.append(ch)
        } else if ch == "." && !seenDot {
            seenDot = true
            if out.isEmpty { out.append("0") }
            out.append(".")
        }
        if out.count >= maxLength { break }
    }
    return String(out.prefix(maxLength))
}

struct CategoryTileView: View {
    let category: Category
    let skuCount: Int
    let totalUnits: Double
    let lowStockCount: Int
    let onTap: () -> Void

    var body: some View {
        let accent = Color(hex: category.accentColorHex, fallback: .brandEmerald)

        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 10) {
                ZStack(alignment: .topTrailing) {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(accent.opacity(0.11))
                        .frame(height: 68)
                        .overlay(
                            Image(systemName: CategoryIconHelper.sfSymbolName(for: category.iconKey))
                                .font(.system(size: 30, weight: .semibold))
                                .foregroundColor(accent)
                        )

                    if lowStockCount > 0 {
                        Text("\(lowStockCount) Low")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.instamartOrange)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.amberTint)
                            .overlay(
                                RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    .stroke(Color.amberBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .padding(6)
                    }
                }

                Text(category.name)
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.slate900)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, minHeight: 36, alignment: .topLeading)

                HStack {
                    Text("\(skuCount) SKUs")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(.slate600)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(Color.surfaceMuted)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                    Spacer(minLength: 4)

                    Text("\(formatQty(totalUnits)) units")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(accent)
                }
            }
            .padding(12)
            .background(Color.cardWhite)
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(Color.cardBorder, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .shadow(color: Color.black.opacity(0.03), radius: 3, x: 0, y: 1)
        }
        .buttonStyle(.plain)
    }
}

struct StickyCartBar: View {
    let cartState: CartState
    let onOpenCart: () -> Void

    var body: some View {
        if let activeMode = cartState.mode, !cartState.isEmpty {
            let barColor: Color = activeMode == .add ? .brandEmerald : .sellCrimson
            let badgeText = activeMode == .add ? "+ ADD TO INVENTORY" : "- SELL / CHECK OUT"

            Button(action: onOpenCart) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(badgeText)
                            .font(.system(size: 10, weight: .heavy))
                            .foregroundColor(.cardWhite)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.white.opacity(0.22))
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))

                        let itemWord = cartState.distinctItemCount == 1 ? "item" : "items"
                        Text("\(cartState.distinctItemCount) \(itemWord) • \(formatQty(cartState.totalUnits)) units")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.cardWhite)
                    }

                    Spacer()

                    HStack(spacing: 6) {
                        Image(systemName: "cart.fill")
                            .font(.system(size: 14, weight: .bold))
                        Text("Open Cart →")
                            .font(.system(size: 13, weight: .heavy))
                    }
                    .foregroundColor(barColor)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color.cardWhite)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .background(barColor)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .shadow(color: Color.black.opacity(0.16), radius: 8, x: 0, y: 3)
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
    }
}

struct QuantityDialogTarget: Identifiable, Equatable {
    var id: String { "\(product.productId)_\(mode.rawValue)" }
    let product: Product
    let mode: CartMode
    let initialQty: Double
}

struct QuantityInputSheet: View {
    @Environment(\.dismiss) private var dismiss
    let target: QuantityDialogTarget
    let onConfirm: (Double) -> Void

    @State private var qtyText: String
    @State private var validationError: String?

    init(target: QuantityDialogTarget, onConfirm: @escaping (Double) -> Void) {
        self.target = target
        self.onConfirm = onConfirm
        _qtyText = State(initialValue: target.initialQty > 0 ? formatQty(target.initialQty) : "1")
    }

    var body: some View {
        let accent: Color = target.mode == .add ? .brandEmerald : .sellCrimson

        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Set Quantity (\(target.mode.shortLabel))")
                        .font(.system(size: 13, weight: .heavy))
                        .foregroundColor(accent)
                    Text(target.product.name)
                        .font(.system(size: 18, weight: .bold))
                        .foregroundColor(.slate900)
                    Text("Available Stock: \(formatQty(target.product.stockQuantity)) \(target.product.unit)")
                        .font(.system(size: 13))
                        .foregroundColor(.slate600)
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text("Quantity (\(target.product.unit))")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.slate600)
                    TextField("Enter quantity", text: $qtyText)
                        .keyboardType(.decimalPad)
                        .font(.system(size: 18, weight: .bold))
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
                            validationError = nil
                        }
                }

                HStack(spacing: 8) {
                    ForEach([5, 10, 25, 50], id: \.self) { preset in
                        Button {
                            qtyText = String(preset)
                            validationError = nil
                        } label: {
                            Text("\(preset)")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.slate900)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 9)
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

                if let validationError {
                    ErrorBannerView(message: validationError)
                }

                Spacer()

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
                        guard let rawParsed = Double(qtyText), rawParsed > 0 else {
                            validationError = "Enter a valid positive quantity"
                            return
                        }
                        let parsed = roundQty(rawParsed)
                        if target.mode == .sell && parsed > target.product.stockQuantity + 1e-6 {
                            validationError = "Exceeds available stock (\(formatQty(target.product.stockQuantity)) \(target.product.unit))"
                            return
                        }
                        onConfirm(parsed)
                        dismiss()
                    } label: {
                        Text("Apply")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.cardWhite)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                            .background(accent)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(20)
            .background(Color.cardWhite)
            .navigationTitle("Exact Quantity")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }
}

struct WeldToastOverlay: View {
    let message: String?

    var body: some View {
        if let message, !message.isEmpty {
            Text(message)
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.cardWhite)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(Color.slate900.opacity(0.92))
                .clipShape(Capsule())
                .shadow(color: Color.black.opacity(0.18), radius: 6, x: 0, y: 3)
                .padding(.horizontal, 20)
                .transition(.move(edge: .top).combined(with: .opacity))
        }
    }
}
