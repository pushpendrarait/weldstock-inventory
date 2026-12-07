import SwiftUI

struct ProductCardView: View {
    let product: Product
    let categoryIconKey: String
    let categoryAccentHex: String
    let cartQuantity: Double
    let activeCartMode: CartMode?
    let isAdmin: Bool

    let onCardTap: () -> Void
    let onAddTap: () -> Void
    let onSellTap: () -> Void
    let onIncrementCart: () -> Void
    let onDecrementCart: () -> Void
    let onQuantityBadgeTap: () -> Void
    let onEditTap: () -> Void
    let onDeleteTap: () -> Void

    var body: some View {
        let accent = Color(hex: categoryAccentHex, fallback: .brandEmerald)
        let inCart = cartQuantity > 0 && activeCartMode != nil
        let borderColor: Color = {
            if inCart, let mode = activeCartMode {
                return mode == .add ? .brandEmerald : .sellCrimson
            }
            return .cardBorder
        }()

        VStack(alignment: .leading, spacing: 10) {
            Button(action: onCardTap) {
                HStack(alignment: .top, spacing: 12) {
                    ProductThumbnailView(
                        product: product,
                        iconKey: categoryIconKey,
                        accent: accent,
                        size: 76,
                        cornerRadius: 12
                    )

                    VStack(alignment: .leading, spacing: 5) {
                        Text(product.name)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.slate900)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        let subtitle = [product.brand, product.sizeSpec]
                            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
                            .filter { !$0.isEmpty }
                            .joined(separator: " • ")
                        if !subtitle.isEmpty {
                            Text(subtitle)
                                .font(.system(size: 12))
                                .foregroundColor(.slate600)
                                .lineLimit(1)
                        }

                        HStack(spacing: 6) {
                            stockBadge

                            if let sku = product.sku, !sku.isEmpty {
                                Text(sku)
                                    .font(.system(size: 10))
                                    .foregroundColor(.slate400)
                                    .lineLimit(1)
                            }
                        }
                    }

                    Spacer(minLength: 0)
                }
            }
            .buttonStyle(.plain)

            // Action Controls Row (+ ADD vs - SELL or inline stepper)
            if inCart, let activeMode = activeCartMode {
                activeCartControls(activeMode: activeMode)
            } else {
                idleActionControls
            }

            if isAdmin {
                HStack(spacing: 8) {
                    Button(action: onEditTap) {
                        HStack(spacing: 5) {
                            Image(systemName: "pencil")
                                .font(.system(size: 12, weight: .bold))
                            Text("Edit")
                                .font(.system(size: 11, weight: .bold))
                        }
                        .foregroundColor(.electricBlue)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 7)
                        .background(Color.electricBlueTint)
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(Color.electricBlue.opacity(0.35), lineWidth: 1)
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button(action: onDeleteTap) {
                        HStack(spacing: 5) {
                            Image(systemName: "trash.fill")
                                .font(.system(size: 12, weight: .bold))
                            Text("Delete")
                                .font(.system(size: 11, weight: .bold))
                        }
                        .foregroundColor(.sellCrimson)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 7)
                        .background(Color.sellCrimsonLight)
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .stroke(Color.sellCrimsonBorder, lineWidth: 1)
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(12)
        .background(Color.cardWhite)
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(borderColor, lineWidth: inCart ? 1.5 : 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .shadow(color: Color.black.opacity(0.03), radius: 2, x: 0, y: 1)
    }

    @ViewBuilder
    private var stockBadge: some View {
        let style: (bg: Color, border: Color, text: Color, label: String) = {
            if product.isOutOfStock {
                return (.sellCrimsonLight, .sellCrimsonBorder, .sellCrimson, "Out of Stock: 0 \(product.unit)")
            } else if product.isLowStock {
                return (.amberTint, .amberBorder, .instamartOrange, "Low Stock: \(formatQty(product.stockQuantity)) \(product.unit)")
            } else {
                return (.brandEmeraldLight, .brandEmeraldBorder, .brandEmeraldDark, "In Stock: \(formatQty(product.stockQuantity)) \(product.unit)")
            }
        }()

        Text(style.label)
            .font(.system(size: 11, weight: .bold))
            .foregroundColor(style.text)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(style.bg)
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .stroke(style.border, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    @ViewBuilder
    private func activeCartControls(activeMode: CartMode) -> some View {
        let activeColor: Color = activeMode == .add ? .brandEmerald : .sellCrimson
        let oppositeIsSell = activeMode == .add
        let canOppositeSell = !oppositeIsSell || !product.isOutOfStock
        let oppositeLabel = oppositeIsSell ? (canOppositeSell ? "- SELL" : "NO STOCK") : "+ ADD"
        let oppositeColor: Color = {
            if !canOppositeSell { return .slate400 }
            return oppositeIsSell ? .sellCrimson : .brandEmerald
        }()
        let oppositeBg: Color = {
            if !canOppositeSell { return .surfaceMuted }
            return oppositeIsSell ? Color.sellCrimsonLight.opacity(0.5) : Color.brandEmeraldLight.opacity(0.5)
        }()

        HStack(spacing: 8) {
            HStack(spacing: 0) {
                Button(action: onDecrementCart) {
                    Text("−")
                        .font(.system(size: 17, weight: .heavy))
                        .foregroundColor(.cardWhite)
                        .frame(width: 36, height: 34)
                }
                .buttonStyle(.plain)

                Spacer(minLength: 4)

                Button(action: onQuantityBadgeTap) {
                    Text("\(activeMode.symbol)\(formatQty(cartQuantity)) \(product.unit)")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.cardWhite)
                        .lineLimit(1)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(Color.white.opacity(0.22))
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                }
                .buttonStyle(.plain)

                Spacer(minLength: 4)

                Button(action: onIncrementCart) {
                    Text("+")
                        .font(.system(size: 17, weight: .heavy))
                        .foregroundColor(.cardWhite)
                        .frame(width: 36, height: 34)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 4)
            .padding(.vertical, 2)
            .background(activeColor)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .frame(maxWidth: .infinity)

            Button {
                if oppositeIsSell {
                    onSellTap()
                } else {
                    onAddTap()
                }
            } label: {
                Text(oppositeLabel)
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(oppositeColor)
                    .frame(width: 88)
                    .padding(.vertical, 10)
                    .background(oppositeBg)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(canOppositeSell ? oppositeColor.opacity(0.55) : Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!canOppositeSell)
        }
    }

    private var idleActionControls: some View {
        let canSell = !product.isOutOfStock

        return HStack(spacing: 10) {
            Button(action: onAddTap) {
                Text("+ ADD")
                    .font(.system(size: 13, weight: .heavy))
                    .foregroundColor(.brandEmerald)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(Color.brandEmeraldLight)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(Color.brandEmerald, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)

            Button(action: onSellTap) {
                Text(canSell ? "- SELL" : "NO STOCK")
                    .font(.system(size: 13, weight: .heavy))
                    .foregroundColor(canSell ? .sellCrimson : .slate400)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(canSell ? Color.sellCrimsonLight : Color.surfaceMuted)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(canSell ? Color.sellCrimson : Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!canSell)
        }
    }
}
