import SwiftUI

private enum ActiveWeldSheet: Identifiable {
    case serverSettings
    case depotSelector
    case addProduct
    case editProduct(Product)
    case productDetail(Product)
    case quantityInput(QuantityDialogTarget)
    case receipt(TransactionRecord)

    var id: String {
        switch self {
        case .serverSettings: return "serverSettings"
        case .depotSelector: return "depotSelector"
        case .addProduct: return "addProduct"
        case .editProduct(let p): return "edit_\(p.productId)"
        case .productDetail(let p): return "detail_\(p.productId)"
        case .quantityInput(let t): return "qty_\(t.id)"
        case .receipt(let r): return "receipt_\(r.id)"
        }
    }
}

struct MainTabView: View {
    @EnvironmentObject private var appStore: AppStore

    @State private var selectedTab = 0 // 0: Categories, 1: Cart, 2: Ledger
    @State private var browsingCategoryProducts = false
    @State private var selectedCategoryFilter: String?
    @State private var ledgerDepotFilterId: String?

    @State private var activeSheet: ActiveWeldSheet?
    @State private var pendingDepotSwitch: Depot?
    @State private var deletingProduct: Product?
    @State private var isDeletingProduct = false

    private var categoryById: [String: Category] {
        Dictionary(uniqueKeysWithValues: appStore.categories.map { ($0.categoryId, $0) })
    }

    var body: some View {
        ZStack(alignment: .top) {
            if let user = appStore.currentUser {
                authenticatedShell(user: user)
            } else {
                AuthView {
                    activeSheet = .serverSettings
                }
            }

            // Non-blocking Toast Banner
            WeldToastOverlay(message: appStore.toastMessage)
                .padding(.top, 8)
                .allowsHitTesting(false)
                .animation(.easeInOut(duration: 0.2), value: appStore.toastMessage)

            // Isolated invisible alert hosts so multiple alerts never collide in SwiftUI
            alertHosts
        }
        .sheet(item: $activeSheet) { sheet in
            sheetDestination(for: sheet)
        }
    }

    @ViewBuilder
    private func authenticatedShell(user: UserProfile) -> some View {
        let tabSelection = Binding<Int>(
            get: { selectedTab },
            set: { newTab in
                if newTab == 0 && selectedTab == 0 {
                    browsingCategoryProducts = false
                    selectedCategoryFilter = nil
                } else {
                    selectedTab = newTab
                    if newTab == 2 {
                        Task { await appStore.refreshLedger(depotId: ledgerDepotFilterId) }
                    }
                }
            }
        )

        VStack(spacing: 0) {
            topHeaderBar(user: user)
            DepotSelectorBar(
                selectedDepot: appStore.selectedDepot,
                depotCount: appStore.depots.count
            ) {
                activeSheet = .depotSelector
            }

            TabView(selection: tabSelection) {
                NavigationStack {
                    Group {
                        if browsingCategoryProducts {
                            CategoryProductsView(
                                selectedCategoryId: $selectedCategoryFilter,
                                onBack: {
                                    browsingCategoryProducts = false
                                    selectedCategoryFilter = nil
                                },
                                onOpenAddProduct: { activeSheet = .addProduct },
                                onOpenProductDetail: { prod in
                                    activeSheet = .productDetail(prod)
                                },
                                onQuantityBadgeTap: { prod in
                                    let mode = appStore.cartState.mode ?? .add
                                    activeSheet = .quantityInput(
                                        QuantityDialogTarget(
                                            product: prod,
                                            mode: mode,
                                            initialQty: appStore.cartState.quantityFor(prod.productId)
                                        )
                                    )
                                },
                                onEditProduct: { prod in
                                    activeSheet = .editProduct(prod)
                                },
                                onDeleteProduct: { prod in
                                    deletingProduct = prod
                                }
                            )
                        } else {
                            HomeView(
                                onOpenAddProduct: { activeSheet = .addProduct },
                                onSelectCategory: { cat in
                                    selectedCategoryFilter = cat.categoryId
                                    browsingCategoryProducts = true
                                },
                                onOpenLowStockFilter: {
                                    selectedCategoryFilter = CategoryFilter.lowStockId
                                    browsingCategoryProducts = true
                                },
                                onOpenProductDetail: { prod in
                                    activeSheet = .productDetail(prod)
                                },
                                onQuantityBadgeTap: { prod in
                                    let mode = appStore.cartState.mode ?? .add
                                    activeSheet = .quantityInput(
                                        QuantityDialogTarget(
                                            product: prod,
                                            mode: mode,
                                            initialQty: appStore.cartState.quantityFor(prod.productId)
                                        )
                                    )
                                },
                                onEditProduct: { prod in
                                    activeSheet = .editProduct(prod)
                                },
                                onDeleteProduct: { prod in
                                    deletingProduct = prod
                                }
                            )
                        }
                    }
                    .toolbar(.hidden, for: .navigationBar)
                    .safeAreaInset(edge: .bottom) {
                        StickyCartBar(cartState: appStore.cartState) {
                            selectedTab = 1
                        }
                    }
                }
                .tabItem {
                    Label("Categories", systemImage: "square.grid.2x2.fill")
                }
                .tag(0)

                CartCheckoutView(
                    onBrowseCategories: { selectedTab = 0 },
                    onQuantityBadgeTap: { item in
                        let mode = appStore.cartState.mode ?? .add
                        activeSheet = .quantityInput(
                            QuantityDialogTarget(
                                product: item.product,
                                mode: mode,
                                initialQty: item.quantity
                            )
                        )
                    },
                    onTransactionSuccess: { record in
                        activeSheet = .receipt(record)
                    }
                )
                .tabItem {
                    Label("Cart", systemImage: "cart.fill")
                }
                .badge(cartBadgeText)
                .tag(1)

                LedgerView(selectedDepotFilterId: $ledgerDepotFilterId)
                    .safeAreaInset(edge: .bottom) {
                        StickyCartBar(cartState: appStore.cartState) {
                            selectedTab = 1
                        }
                    }
                    .tabItem {
                        Label("Ledger", systemImage: "doc.text.fill")
                    }
                    .badge(appStore.transactions.count)
                    .tag(2)
            }
            .tint(.brandEmerald)
        }
        .background(Color.marketBg)
    }

    private var cartBadgeText: String? {
        guard !appStore.cartState.isEmpty else { return nil }
        return "\(appStore.cartState.mode?.symbol ?? "")\(appStore.cartState.distinctItemCount)"
    }

    @ViewBuilder
    private func topHeaderBar(user: UserProfile) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 0) {
                        Text("WeldStock ")
                            .font(.system(size: 18, weight: .heavy))
                            .foregroundColor(.slate900)
                        Text("Depot")
                            .font(.system(size: 18, weight: .heavy))
                            .foregroundColor(.brandEmerald)
                    }

                    HStack(spacing: 6) {
                        Text("\(user.username)\(user.isAdmin ? " • ADMIN" : "")")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.brandEmeraldDark)
                            .lineLimit(1)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.brandEmeraldLight)
                            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))

                        Button {
                            activeSheet = .serverSettings
                        } label: {
                            HStack(spacing: 4) {
                                Circle()
                                    .fill(appStore.isBackendConnected ? Color.brandEmerald : Color.instamartAmber)
                                    .frame(width: 7, height: 7)
                                Text(appStore.isBackendConnected ? "Live" : "Check")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundColor(.slate600)
                            }
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.surfaceMuted)
                            .overlay(
                                Capsule().stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }

                Spacer(minLength: 6)

                Button {
                    activeSheet = .addProduct
                } label: {
                    Text("+ Add Product")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.cardWhite)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(Color.brandEmerald)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                Button {
                    browsingCategoryProducts = false
                    selectedCategoryFilter = nil
                    ledgerDepotFilterId = nil
                    selectedTab = 0
                    appStore.logout()
                } label: {
                    Image(systemName: "rectangle.portrait.and.arrow.right")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(.sellCrimson)
                        .frame(width: 36, height: 36)
                        .background(Color.sellCrimsonLight)
                        .overlay(
                            Circle().stroke(Color.sellCrimsonBorder, lineWidth: 1)
                        )
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Sign Out")
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(Color.cardWhite)

            Divider().overlay(Color.cardBorder)
        }
    }

    @ViewBuilder
    private func sheetDestination(for sheet: ActiveWeldSheet) -> some View {
        switch sheet {
        case .serverSettings:
            BackendSettingsSheet()
                .environmentObject(appStore)

        case .depotSelector:
            DepotSelectorSheet(isAdmin: appStore.currentUser?.isAdmin == true) { chosen in
                guard chosen.depotId != appStore.selectedDepot?.depotId else { return }
                if !appStore.cartState.isEmpty {
                    pendingDepotSwitch = chosen
                } else {
                    Task {
                        await appStore.selectDepot(chosen, clearCart: true)
                        appStore.showToast("Switched depot to \(chosen.name)")
                    }
                }
            }
            .environmentObject(appStore)

        case .addProduct:
            AddEditProductSheet(
                categories: appStore.categories,
                preselectedCategoryId: selectedCategoryFilter == CategoryFilter.lowStockId ? nil : selectedCategoryFilter,
                productToEdit: nil,
                activeDepotName: appStore.selectedDepot?.name
            ) { created, _ in
                selectedCategoryFilter = created.categoryId
                browsingCategoryProducts = true
                selectedTab = 0
                appStore.showToast("Added \"\(created.name)\" (\(formatQty(created.stockQuantity)) \(created.unit))")
            }
            .environmentObject(appStore)

        case .editProduct(let prod):
            AddEditProductSheet(
                categories: appStore.categories,
                preselectedCategoryId: prod.categoryId,
                productToEdit: prod,
                activeDepotName: appStore.selectedDepot?.name
            ) { updated, _ in
                appStore.showToast("Updated \"\(updated.name)\" (\(formatQty(updated.stockQuantity)) \(updated.unit))")
            }
            .environmentObject(appStore)

        case .productDetail(let prod):
            ProductDetailSheet(
                product: prod,
                category: categoryById[prod.categoryId],
                currentCartQuantity: appStore.cartState.quantityFor(prod.productId),
                activeCartMode: appStore.cartState.mode,
                isAdmin: appStore.currentUser?.isAdmin == true,
                onEditProduct: {
                    presentSheetAfterDismiss(.editProduct(prod))
                },
                onDeleteProduct: {
                    Task {
                        try? await Task.sleep(nanoseconds: 250_000_000)
                        deletingProduct = prod
                    }
                },
                onStageQuantity: { mode, qty in
                    appStore.handleExactQty(product: prod, mode: mode, quantity: qty)
                }
            )
            .environmentObject(appStore)

        case .quantityInput(let target):
            QuantityInputSheet(target: target) { newQty in
                appStore.handleExactQty(product: target.product, mode: target.mode, quantity: newQty)
            }

        case .receipt(let record):
            TransactionReceiptSheet(receipt: record) {
                selectedTab = 2
            }
        }
    }

    private func presentSheetAfterDismiss(_ next: ActiveWeldSheet) {
        activeSheet = nil
        Task {
            try? await Task.sleep(nanoseconds: 250_000_000)
            activeSheet = next
        }
    }

    @ViewBuilder
    private var alertHosts: some View {
        // 1. Single-Mode Cart Conflict Guard
        Color.clear
            .frame(width: 0, height: 0)
            .alert(
                "Switch Cart Mode?",
                isPresented: Binding(
                    get: { appStore.cartState.pendingSwitch != nil },
                    set: { if !$0 { appStore.dismissCartSwitch() } }
                )
            ) {
                Button("Keep Cart", role: .cancel) {
                    appStore.dismissCartSwitch()
                }
                Button("Switch & Clear", role: .destructive) {
                    appStore.confirmCartSwitch()
                }
            } message: {
                if let pending = appStore.cartState.pendingSwitch,
                   let currentMode = appStore.cartState.mode {
                    Text(
                        "Cart is currently in \(currentMode.shortLabel) mode with \(appStore.cartState.distinctItemCount) item(s). " +
                        "Mixed ADD (+) and SELL (-) transactions are not permitted.\n\n" +
                        "Clear existing cart and start a \(pending.targetMode.shortLabel) cart with \"\(pending.product.name)\"?"
                    )
                }
            }

        // 2. Depot Switch Cart Protection
        Color.clear
            .frame(width: 0, height: 0)
            .alert(
                "Switch Warehouse Depot?",
                isPresented: Binding(
                    get: { pendingDepotSwitch != nil },
                    set: { if !$0 { pendingDepotSwitch = nil } }
                )
            ) {
                Button("Keep Cart", role: .cancel) {
                    pendingDepotSwitch = nil
                }
                Button("Switch & Clear Cart", role: .destructive) {
                    if let targetDepot = pendingDepotSwitch {
                        pendingDepotSwitch = nil
                        Task {
                            await appStore.selectDepot(targetDepot, clearCart: true)
                            appStore.showToast("Switched depot to \(targetDepot.name)")
                        }
                    }
                }
            } message: {
                if let targetDepot = pendingDepotSwitch {
                    Text(
                        "You have \(appStore.cartState.distinctItemCount) product(s) staged for \(appStore.selectedDepot?.name ?? "current depot"). " +
                        "Switching to \(targetDepot.name) will clear your current cart."
                    )
                }
            }

        // 3. Admin Delete Product Confirmation
        Color.clear
            .frame(width: 0, height: 0)
            .alert(
                "Delete Product?",
                isPresented: Binding(
                    get: { deletingProduct != nil },
                    set: { if !$0 && !isDeletingProduct { deletingProduct = nil } }
                )
            ) {
                Button("Cancel", role: .cancel) {
                    deletingProduct = nil
                }
                Button(isDeletingProduct ? "Deleting..." : "Delete", role: .destructive) {
                    if let target = deletingProduct {
                        performDeleteProduct(target)
                    }
                }
            } message: {
                if let target = deletingProduct {
                    Text(
                        "Are you sure you want to delete \"\(target.name)\"? Products with transaction history are archived cleanly; unused products are permanently removed across depots."
                    )
                }
            }
    }

    private func performDeleteProduct(_ target: Product) {
        isDeletingProduct = true
        Task {
            do {
                _ = try await appStore.deleteProduct(productId: target.productId)
                isDeletingProduct = false
                deletingProduct = nil
                appStore.showToast("Removed \"\(target.name)\"")
            } catch {
                isDeletingProduct = false
                deletingProduct = nil
                appStore.showToast(error.localizedDescription)
            }
        }
    }
}
