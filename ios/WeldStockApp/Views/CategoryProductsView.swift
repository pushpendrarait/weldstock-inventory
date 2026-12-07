import SwiftUI

enum CategoryFilter {
    static let lowStockId = "__LOW_STOCK__"
}

struct CategoryProductsView: View {
    @EnvironmentObject private var appStore: AppStore

    @Binding var selectedCategoryId: String?
    let onBack: () -> Void
    let onOpenAddProduct: () -> Void
    let onOpenProductDetail: (Product) -> Void
    let onQuantityBadgeTap: (Product) -> Void
    let onEditProduct: (Product) -> Void
    let onDeleteProduct: (Product) -> Void

    @State private var filterQuery = ""

    private var categoryById: [String: Category] {
        Dictionary(uniqueKeysWithValues: appStore.categories.map { ($0.categoryId, $0) })
    }

    private var isLowStockMode: Bool {
        selectedCategoryId == CategoryFilter.lowStockId
    }

    private var activeCategory: Category? {
        guard let selectedCategoryId, !isLowStockMode else { return nil }
        return categoryById[selectedCategoryId]
    }

    private var filteredProducts: [Product] {
        let base: [Product]
        if isLowStockMode {
            base = appStore.products.filter(\.isLowStock)
        } else if let selectedCategoryId {
            base = appStore.products.filter { $0.categoryId == selectedCategoryId }
        } else {
            base = appStore.products
        }

        let q = filterQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return base }
        return base.filter { prod in
            prod.name.localizedCaseInsensitiveContains(q) ||
            (prod.brand?.localizedCaseInsensitiveContains(q) ?? false) ||
            (prod.sizeSpec?.localizedCaseInsensitiveContains(q) ?? false) ||
            (prod.sku?.localizedCaseInsensitiveContains(q) ?? false)
        }
    }

    var body: some View {
        let isAdmin = appStore.currentUser?.isAdmin == true
        let cartState = appStore.cartState

        VStack(spacing: 0) {
            // Header + Horizontal Category Switcher Chips
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    Button(action: onBack) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.slate900)
                            .frame(width: 38, height: 38)
                            .background(Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(headerTitle)
                            .font(.system(size: 17, weight: .heavy))
                            .foregroundColor(.slate900)
                            .lineLimit(1)
                        Text("\(filteredProducts.count) SKU(s) available")
                            .font(.system(size: 12))
                            .foregroundColor(.slate600)
                    }

                    Spacer()

                    Button(action: onOpenAddProduct) {
                        Text("+ New SKU")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.brandEmeraldDark)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(Color.brandEmeraldLight)
                            .overlay(
                                Capsule().stroke(Color.brandEmeraldBorder, lineWidth: 1)
                            )
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 12)
                .padding(.top, 10)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        filterChip(label: "All", selected: selectedCategoryId == nil) {
                            selectedCategoryId = nil
                        }
                        filterChip(label: "Low Stock", selected: isLowStockMode) {
                            selectedCategoryId = CategoryFilter.lowStockId
                        }
                        ForEach(appStore.categories) { cat in
                            filterChip(label: cat.name, selected: selectedCategoryId == cat.categoryId) {
                                selectedCategoryId = cat.categoryId
                            }
                        }
                    }
                    .padding(.horizontal, 12)
                }
                .padding(.bottom, 10)

                Divider().overlay(Color.cardBorder)
            }
            .background(Color.cardWhite)

            ScrollView {
                LazyVStack(spacing: 12) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(.slate600)
                        TextField("Filter within category...", text: $filterQuery)
                            .font(.system(size: 13))
                            .autocorrectionDisabled(true)
                        if !filterQuery.isEmpty {
                            Button("Clear") { filterQuery = "" }
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.brandEmerald)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(Color.cardWhite)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if filteredProducts.isEmpty {
                        VStack(spacing: 10) {
                            Text("No Products Found")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(.slate900)
                            Text("Add a new welding SKU right into this category.")
                                .font(.system(size: 13))
                                .foregroundColor(.slate600)
                            Button(action: onOpenAddProduct) {
                                Text("+ Add New Product")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundColor(.cardWhite)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 10)
                                    .background(Color.brandEmerald)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(20)
                        .background(Color.cardWhite)
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .stroke(Color.cardBorder, lineWidth: 1)
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    } else {
                        ForEach(filteredProducts) { prod in
                            let cat = categoryById[prod.categoryId]
                            ProductCardView(
                                product: prod,
                                categoryIconKey: cat?.iconKey ?? "electrode",
                                categoryAccentHex: cat?.accentColorHex ?? "#0C831F",
                                cartQuantity: cartState.quantityFor(prod.productId),
                                activeCartMode: cartState.mode,
                                isAdmin: isAdmin,
                                onCardTap: { onOpenProductDetail(prod) },
                                onAddTap: { appStore.handleAddOrSell(product: prod, mode: .add, delta: 1) },
                                onSellTap: { appStore.handleAddOrSell(product: prod, mode: .sell, delta: 1) },
                                onIncrementCart: {
                                    let mode = cartState.mode ?? .add
                                    appStore.handleAddOrSell(product: prod, mode: mode, delta: 1)
                                },
                                onDecrementCart: {
                                    let nextQty = roundQty(cartState.quantityFor(prod.productId) - 1.0)
                                    appStore.updateCartItemQuantity(productId: prod.productId, newQuantity: nextQty)
                                },
                                onQuantityBadgeTap: { onQuantityBadgeTap(prod) },
                                onEditTap: { onEditProduct(prod) },
                                onDeleteTap: { onDeleteProduct(prod) }
                            )
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .background(Color.marketBg)
            .refreshable {
                await appStore.refreshCatalog()
            }
        }
    }

    private var headerTitle: String {
        if isLowStockMode { return "Low Stock Alerts" }
        if let activeCategory { return activeCategory.name }
        return "All Products"
    }

    @ViewBuilder
    private func filterChip(label: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(selected ? .cardWhite : .slate600)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(selected ? Color.brandEmerald : Color.surfaceMuted)
                .overlay(
                    Capsule().stroke(selected ? Color.brandEmerald : Color.cardBorder, lineWidth: 1)
                )
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}
