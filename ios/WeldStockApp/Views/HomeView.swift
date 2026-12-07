import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var appStore: AppStore

    let onOpenAddProduct: () -> Void
    let onSelectCategory: (Category) -> Void
    let onOpenLowStockFilter: () -> Void
    let onOpenProductDetail: (Product) -> Void
    let onQuantityBadgeTap: (Product) -> Void
    let onEditProduct: (Product) -> Void
    let onDeleteProduct: (Product) -> Void

    @State private var searchQuery = ""

    private let gridColumns = [
        GridItem(.flexible(), spacing: 12),
        GridItem(.flexible(), spacing: 12)
    ]

    private var totalUnits: Double {
        roundQty(appStore.products.reduce(0.0) { $0 + $1.stockQuantity })
    }

    private var lowStockCount: Int {
        appStore.products.filter(\.isLowStock).count
    }

    private var categoryById: [String: Category] {
        Dictionary(uniqueKeysWithValues: appStore.categories.map { ($0.categoryId, $0) })
    }

    private var productsByCategory: [String: [Product]] {
        Dictionary(grouping: appStore.products, by: \.categoryId)
    }

    private var matchingCategories: [Category] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return appStore.categories }
        return appStore.categories.filter {
            $0.name.localizedCaseInsensitiveContains(q) ||
            $0.description.localizedCaseInsensitiveContains(q)
        }
    }

    private var matchingProducts: [Product] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return [] }
        return appStore.products.filter { prod in
            prod.name.localizedCaseInsensitiveContains(q) ||
            (prod.brand?.localizedCaseInsensitiveContains(q) ?? false) ||
            (prod.sizeSpec?.localizedCaseInsensitiveContains(q) ?? false) ||
            (prod.sku?.localizedCaseInsensitiveContains(q) ?? false) ||
            prod.categoryName.localizedCaseInsensitiveContains(q)
        }
    }

    var body: some View {
        let isAdmin = appStore.currentUser?.isAdmin == true
        let cartState = appStore.cartState

        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                // Unified Search Bar
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(.slate600)

                    TextField("Search Mangalam 6013, ESAB, categories...", text: $searchQuery)
                        .font(.system(size: 13))
                        .autocorrectionDisabled(true)

                    if !searchQuery.isEmpty {
                        Button("Clear") {
                            searchQuery = ""
                        }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.brandEmerald)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 11)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                // Prominent + Add New Welding Product CTA Card
                Button(action: onOpenAddProduct) {
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Add New Welding Product")
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(.brandEmeraldDark)
                            Text("Pick existing or new category + optional product photo")
                                .font(.system(size: 12))
                                .foregroundColor(.slate600)
                                .multilineTextAlignment(.leading)
                        }
                        Spacer(minLength: 8)
                        Text("+ Add New")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.cardWhite)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(Color.brandEmerald)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .background(Color.brandEmeraldLight)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(Color.brandEmeraldBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
                .buttonStyle(.plain)

                // Error Banner
                if let err = appStore.catalogError {
                    HStack(spacing: 10) {
                        Text(err)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(.sellCrimson)
                        Spacer()
                        Button("Retry") {
                            Task { await appStore.refreshCatalog() }
                        }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.sellCrimson)
                    }
                    .padding(12)
                    .background(Color.sellCrimsonLight)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(Color.sellCrimsonBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                // 4 KPI Tiles
                HStack(spacing: 8) {
                    kpiTile(label: "Categories", value: "\(appStore.categories.count)", accent: .brandEmerald)
                    kpiTile(label: "Total SKUs", value: "\(appStore.products.count)", accent: .electricBlue)
                    kpiTile(label: "Stock Units", value: formatQty(totalUnits), accent: .slate900)
                    Button(action: onOpenLowStockFilter) {
                        kpiTile(
                            label: "Low Stock",
                            value: "\(lowStockCount)",
                            accent: lowStockCount > 0 ? .instamartOrange : .brandEmerald
                        )
                    }
                    .buttonStyle(.plain)
                }

                if !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    searchResultsContent(cartState: cartState, isAdmin: isAdmin)
                } else {
                    browseCategoriesContent
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 14)
            .padding(.bottom, 24)
        }
        .background(Color.marketBg)
        .refreshable {
            await appStore.refreshCatalog()
        }
    }

    @ViewBuilder
    private func searchResultsContent(cartState: CartState, isAdmin: Bool) -> some View {
        if !matchingCategories.isEmpty {
            sectionHeader(title: "Matching Categories (\(matchingCategories.count))", actionLabel: nil, action: nil)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(matchingCategories) { cat in
                        let accent = Color(hex: cat.accentColorHex, fallback: .brandEmerald)
                        Button {
                            onSelectCategory(cat)
                        } label: {
                            Text(cat.name)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(accent)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(accent.opacity(0.12))
                                .overlay(
                                    Capsule().stroke(accent.opacity(0.45), lineWidth: 1)
                                )
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }

        sectionHeader(title: "Matching Products (\(matchingProducts.count))", actionLabel: "Refresh") {
            Task { await appStore.refreshCatalog() }
        }

        if matchingProducts.isEmpty {
            emptyCard(
                title: "No products match \"\(searchQuery)\"",
                subtitle: "Try searching another electrode gauge or tap \"+ Add New\" to create it."
            )
        } else {
            ForEach(matchingProducts) { prod in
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

    @ViewBuilder
    private var browseCategoriesContent: some View {
        if !appStore.categories.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(appStore.categories) { cat in
                        let accent = Color(hex: cat.accentColorHex, fallback: .brandEmerald)
                        Button {
                            onSelectCategory(cat)
                        } label: {
                            Text(cat.name)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(accent)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(Color.cardWhite)
                                .overlay(
                                    Capsule().stroke(Color.cardBorder, lineWidth: 1)
                                )
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }

        sectionHeader(
            title: "Shop by Welding Category",
            actionLabel: appStore.isCatalogLoading ? "Syncing..." : "Refresh"
        ) {
            Task { await appStore.refreshCatalog() }
        }

        if appStore.isCatalogLoading && appStore.categories.isEmpty {
            HStack {
                Spacer()
                ProgressView()
                    .tint(.brandEmerald)
                    .padding(32)
                Spacer()
            }
        } else if appStore.categories.isEmpty {
            emptyCard(
                title: "No Categories Yet",
                subtitle: "Tap \"+ Add New\" above to create your first welding category and SKU."
            )
        } else {
            LazyVGrid(columns: gridColumns, spacing: 12) {
                ForEach(appStore.categories) { cat in
                    let catProducts = productsByCategory[cat.categoryId] ?? []
                    let skuCount = catProducts.isEmpty ? cat.productCount : catProducts.count
                    let catUnits = roundQty(catProducts.isEmpty ? cat.totalStock : catProducts.reduce(0.0) { $0 + $1.stockQuantity })
                    let catLow = catProducts.isEmpty ? cat.lowStockCount : catProducts.filter(\.isLowStock).count

                    CategoryTileView(
                        category: cat,
                        skuCount: skuCount,
                        totalUnits: catUnits,
                        lowStockCount: catLow
                    ) {
                        onSelectCategory(cat)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func kpiTile(label: String, value: String, accent: Color) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.system(size: 18, weight: .heavy))
                .foregroundColor(accent)
            Text(label)
                .font(.system(size: 10, weight: .semibold))
                .foregroundColor(.slate600)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .padding(.horizontal, 4)
        .background(Color.cardWhite)
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(Color.cardBorder, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    @ViewBuilder
    private func sectionHeader(title: String, actionLabel: String?, action: (() -> Void)?) -> some View {
        HStack {
            Text(title)
                .font(.system(size: 16, weight: .heavy))
                .foregroundColor(.slate900)
            Spacer()
            if let actionLabel, let action {
                Button(action: action) {
                    Text(actionLabel)
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.brandEmerald)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                }
                .buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private func emptyCard(title: String, subtitle: String) -> some View {
        VStack(spacing: 6) {
            Text(title)
                .font(.system(size: 15, weight: .bold))
                .foregroundColor(.slate900)
            Text(subtitle)
                .font(.system(size: 13))
                .foregroundColor(.slate600)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(20)
        .background(Color.cardWhite)
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(Color.cardBorder, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
