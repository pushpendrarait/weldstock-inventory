import Foundation
import SwiftUI
import UIKit

@MainActor
final class AppStore: ObservableObject {
    private enum StorageKeys {
        static let backendUrl = "weldstock_backend_url_v2_firebase"
        static let selectedDepotId = "weldstock_selected_depot_id"
        static let jwtToken = "weldstock_jwt_token"
        static let userProfile = "weldstock_user_profile"
    }

    let apiClient: WeldApiClient
    let cartManager: CartManager

    private let defaults: UserDefaults
    private var toastTask: Task<Void, Never>?
    private var failedImageKeys = Set<String>()
    private var inFlightImageKeys = Set<String>()
    private var imageKeyOrder: [String] = []
    private let maxCachedImages = 80

    @Published var backendUrl: String
    @Published var isBackendConnected: Bool = false
    @Published var healthStatus: HealthStatus?
    @Published var currentUser: UserProfile?
    @Published var depots: [Depot] = []
    @Published var selectedDepot: Depot?
    @Published var categories: [Category] = []
    @Published var products: [Product] = []
    @Published var transactions: [TransactionRecord] = []
    @Published var cartState: CartState = CartState()
    @Published var isCatalogLoading: Bool = false
    @Published var isLedgerLoading: Bool = false
    @Published var catalogError: String?
    @Published var toastMessage: String?
    @Published private(set) var cachedImages: [String: UIImage] = [:]

    init(
        defaults: UserDefaults = .standard,
        apiClient: WeldApiClient? = nil,
        cartManager: CartManager = CartManager()
    ) {
        self.defaults = defaults
        let savedUrl = WeldApiClient.normalizeBaseUrl(defaults.string(forKey: StorageKeys.backendUrl))
        let initialUrl = savedUrl.isEmpty ? WeldApiClient.firebaseSparkUrl : savedUrl
        self.apiClient = apiClient ?? WeldApiClient(baseUrl: initialUrl)
        self.cartManager = cartManager
        self.backendUrl = self.apiClient.baseUrl
        self.cartState = cartManager.state

        if let token = defaults.string(forKey: StorageKeys.jwtToken),
           !token.isEmpty,
           let userData = defaults.data(forKey: StorageKeys.userProfile),
           let savedUser = try? JSONDecoder().decode(UserProfile.self, from: userData) {
            self.apiClient.restoreSession(user: savedUser, token: token)
            self.currentUser = savedUser
        }

        self.apiClient.onSessionUpdated = { [weak self] refreshedUser, freshToken in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.persistSession(user: refreshedUser, token: freshToken)
                self.currentUser = refreshedUser
            }
        }
    }

    // MARK: - Session & Backend Health

    func initializeSession() async {
        await checkHealth()

        guard currentUser != nil else { return }
        do {
            let freshProfile = try await apiClient.fetchMe()
            let merged = UserProfile(
                uid: freshProfile.uid,
                username: freshProfile.username,
                fullName: freshProfile.fullName,
                businessName: freshProfile.businessName,
                role: freshProfile.role,
                refreshToken: freshProfile.refreshToken ?? currentUser?.refreshToken,
                tokenExpiresAtMs: freshProfile.tokenExpiresAtMs > 0
                    ? freshProfile.tokenExpiresAtMs
                    : (currentUser?.tokenExpiresAtMs ?? 0)
            )
            persistSession(user: merged, token: apiClient.authToken)
            currentUser = merged
            await refreshCatalog()
            await refreshLedger()
        } catch let apiErr as WeldApiError where apiErr.isUnauthorized {
            logout()
        } catch {
            // Keep cached session if server is still waking up; user can retry catalog
            await refreshCatalog()
            await refreshLedger()
        }
    }

    @discardableResult
    func checkHealth(customUrl: String? = nil) async -> HealthStatus? {
        if let customUrl {
            let clean = WeldApiClient.normalizeBaseUrl(customUrl)
            if !clean.isEmpty {
                apiClient.baseUrl = clean
                backendUrl = clean
                defaults.set(clean, forKey: StorageKeys.backendUrl)
            }
        }
        let status = await apiClient.checkHealth(customUrl: apiClient.baseUrl)
        healthStatus = status
        isBackendConnected = status?.isOnline == true
        return status
    }

    @discardableResult
    func updateBackendUrl(_ newUrl: String) async -> HealthStatus? {
        let clean = WeldApiClient.normalizeBaseUrl(newUrl)
        guard !clean.isEmpty else { return nil }
        apiClient.baseUrl = clean
        backendUrl = clean
        defaults.set(clean, forKey: StorageKeys.backendUrl)
        clearImageCache()
        return await checkHealth(customUrl: clean)
    }

    // MARK: - Auth

    @discardableResult
    func login(username: String, password: String) async throws -> AuthResult {
        let result = try await apiClient.login(username: username, password: password)
        persistSession(user: result.user, token: result.token)
        isBackendConnected = true
        currentUser = result.user
        await refreshCatalog()
        await refreshLedger()
        return result
    }

    @discardableResult
    func register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ) async throws -> AuthResult {
        let result = try await apiClient.register(
            fullName: fullName,
            businessName: businessName,
            username: username,
            password: password
        )
        persistSession(user: result.user, token: result.token)
        isBackendConnected = true
        currentUser = result.user
        await refreshCatalog()
        await refreshLedger()
        return result
    }

    func logout() {
        apiClient.clearAuth()
        clearPersistedSession()
        cartManager.clear()
        cartState = cartManager.state
        clearImageCache()
        currentUser = nil
        depots = []
        selectedDepot = nil
        categories = []
        products = []
        transactions = []
        catalogError = nil
    }

    private func persistSession(user: UserProfile, token: String?) {
        if let token, !token.isEmpty {
            defaults.set(token, forKey: StorageKeys.jwtToken)
        }
        if let encoded = try? JSONEncoder().encode(user) {
            defaults.set(encoded, forKey: StorageKeys.userProfile)
        }
    }

    private func clearPersistedSession() {
        defaults.removeObject(forKey: StorageKeys.jwtToken)
        defaults.removeObject(forKey: StorageKeys.userProfile)
    }

    // MARK: - Depots & Catalog

    func refreshCatalog(depotIdOverride: String? = nil) async {
        isCatalogLoading = true
        catalogError = nil
        defer { isCatalogLoading = false }

        do {
            let fetchedDepots = try await apiClient.fetchDepots()
            let desiredDepotId = depotIdOverride
                ?? selectedDepot?.depotId
                ?? defaults.string(forKey: StorageKeys.selectedDepotId)

            depots = fetchedDepots
            let matchedDepot = fetchedDepots.first(where: { $0.depotId == desiredDepotId })
                ?? fetchedDepots.first(where: { $0.defaultDepot })
                ?? fetchedDepots.first

            selectedDepot = matchedDepot
            if let resolvedId = matchedDepot?.depotId {
                defaults.set(resolvedId, forKey: StorageKeys.selectedDepotId)
            }
            isBackendConnected = true

            let activeDepotId = matchedDepot?.depotId
            async let categoriesTask = apiClient.fetchCategories(depotId: activeDepotId)
            async let productsTask = apiClient.fetchProducts(depotId: activeDepotId)

            let (fetchedCategories, fetchedProducts) = try await (categoriesTask, productsTask)
            categories = fetchedCategories
            products = fetchedProducts
            cartManager.refreshProducts(fetchedProducts)
            cartState = cartManager.state
        } catch let apiErr as WeldApiError where apiErr.isUnauthorized {
            logout()
        } catch {
            catalogError = error.localizedDescription
        }
    }

    func selectDepot(_ depot: Depot, clearCart: Bool = true) async {
        if clearCart {
            cartManager.clear()
            cartState = cartManager.state
        }
        selectedDepot = depot
        defaults.set(depot.depotId, forKey: StorageKeys.selectedDepotId)
        await refreshCatalog(depotIdOverride: depot.depotId)
    }

    @discardableResult
    func createDepot(name: String, code: String?, location: String?) async throws -> Depot {
        let created = try await apiClient.createDepot(name: name, code: code, location: location)
        await refreshCatalog(depotIdOverride: created.depotId)
        return created
    }

    // MARK: - Products CRUD

    @discardableResult
    func createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String?,
        sizeSpec: String?,
        sku: String?,
        unit: String,
        openingStock: Double,
        minStockAlert: Double,
        imageData: Data?
    ) async throws -> Product {
        let activeDepotId = selectedDepot?.depotId
        let created = try await apiClient.createProduct(
            categoryId: categoryId,
            newCategoryName: newCategoryName,
            name: name,
            brand: brand,
            sizeSpec: sizeSpec,
            sku: sku,
            unit: unit,
            openingStock: openingStock,
            minStockAlert: minStockAlert,
            depotId: activeDepotId,
            imageData: imageData,
            imageContentType: "image/jpeg"
        )
        if let imageData, created.hasImage, let preview = UIImage(data: imageData) {
            storeCachedImage(preview, productId: created.productId, updatedAt: created.updatedAt)
        }
        await refreshCatalog(depotIdOverride: activeDepotId)
        if openingStock > 0.0 {
            await refreshLedger()
        }
        return created
    }

    @discardableResult
    func updateProduct(
        productId: String,
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String?,
        sizeSpec: String?,
        sku: String?,
        unit: String,
        stockQuantity: Double?,
        minStockAlert: Double,
        imageData: Data?,
        removeImage: Bool
    ) async throws -> Product {
        let activeDepotId = selectedDepot?.depotId
        let updated = try await apiClient.updateProduct(
            productId: productId,
            categoryId: categoryId,
            newCategoryName: newCategoryName,
            name: name,
            brand: brand,
            sizeSpec: sizeSpec,
            sku: sku,
            unit: unit,
            depotId: activeDepotId,
            stockQuantity: stockQuantity,
            minStockAlert: minStockAlert,
            imageData: imageData,
            imageContentType: "image/jpeg",
            removeImage: removeImage
        )
        if removeImage {
            evictCachedImages(for: productId)
        } else if let imageData, updated.hasImage, let preview = UIImage(data: imageData) {
            evictCachedImages(for: productId)
            storeCachedImage(preview, productId: updated.productId, updatedAt: updated.updatedAt)
        }
        cartManager.removeItem(productId: productId)
        cartState = cartManager.state
        await refreshCatalog(depotIdOverride: activeDepotId)
        return updated
    }

    @discardableResult
    func deleteProduct(productId: String) async throws -> Bool {
        let activeDepotId = selectedDepot?.depotId
        let deleted = try await apiClient.deleteProduct(productId: productId)
        if deleted {
            cartManager.removeItem(productId: productId)
            cartState = cartManager.state
            evictCachedImages(for: productId)
            await refreshCatalog(depotIdOverride: activeDepotId)
        }
        return deleted
    }

    // MARK: - Transactions & Ledger

    func refreshLedger(
        typeFilter: CartMode? = nil,
        query: String? = nil,
        depotId: String? = nil
    ) async {
        isLedgerLoading = true
        defer { isLedgerLoading = false }

        do {
            transactions = try await apiClient.fetchTransactions(
                typeFilter: typeFilter,
                query: query,
                depotId: depotId
            )
        } catch let apiErr as WeldApiError where apiErr.isUnauthorized {
            logout()
        } catch {
            // Keep previously loaded ledger items if transient error occurs
        }
    }

    func submitCheckout(
        billNumber: String,
        challanNumber: String,
        comment: String?
    ) async throws -> TransactionRecord {
        guard let activeMode = cartState.mode, !cartState.itemList.isEmpty else {
            throw WeldApiError(statusCode: 400, message: "Your cart is empty")
        }

        let activeDepotId = selectedDepot?.depotId
        do {
            let record = try await apiClient.submitTransaction(
                txnType: activeMode,
                billNumber: billNumber,
                challanNumber: challanNumber,
                comment: comment,
                items: cartState.itemList,
                depotId: activeDepotId
            )
            cartManager.clear()
            cartState = cartManager.state
            await refreshCatalog(depotIdOverride: activeDepotId)
            await refreshLedger()
            return record
        } catch let apiErr as WeldApiError where apiErr.isInsufficientStock {
            await refreshCatalog(depotIdOverride: activeDepotId)
            throw apiErr
        } catch let apiErr as WeldApiError where apiErr.isUnauthorized {
            logout()
            throw apiErr
        }
    }

    // MARK: - Cart Management (Single-Mode Invariant)

    func handleAddOrSell(product: Product, mode: CartMode, delta: Double = 1.0) {
        if mode == .sell {
            if product.stockQuantity <= 0.0 {
                showToast("\(product.name) is out of stock")
                return
            }
            let currentInCart = (cartState.mode == .sell) ? cartState.quantityFor(product.productId) : 0.0
            if currentInCart + delta > product.stockQuantity + 1e-6 {
                showToast("Max available stock is \(formatQty(product.stockQuantity)) \(product.unit)")
                return
            }
        }

        let outcome = cartManager.addOrIncrement(product: product, targetMode: mode, delta: delta)
        cartState = cartManager.state
        if case let .updated(_, newQuantity) = outcome {
            showToast("\(product.name): \(mode.symbol)\(formatQty(newQuantity)) \(product.unit) in cart")
        }
    }

    func handleExactQty(product: Product, mode: CartMode, quantity: Double) {
        if mode == .sell && quantity > product.stockQuantity + 1e-6 {
            showToast("Max available stock is \(formatQty(product.stockQuantity)) \(product.unit)")
            return
        }
        let outcome = cartManager.setExactQuantity(product: product, targetMode: mode, exactQuantity: quantity)
        cartState = cartManager.state
        if case let .updated(_, newQty) = outcome {
            if newQty <= 0.0 {
                showToast("Removed \(product.name) from cart")
            } else {
                showToast("\(product.name) set to \(mode.symbol)\(formatQty(newQty)) \(product.unit)")
            }
        }
    }

    func updateCartItemQuantity(productId: String, newQuantity: Double) {
        if let item = cartState.item(for: productId),
           cartState.mode == .sell,
           newQuantity > item.product.stockQuantity + 1e-6 {
            showToast("Max available stock is \(formatQty(item.product.stockQuantity)) \(item.product.unit)")
            return
        }
        cartManager.updateItemQuantity(productId: productId, newQuantity: newQuantity)
        cartState = cartManager.state
    }

    func removeCartItem(productId: String) {
        cartManager.removeItem(productId: productId)
        cartState = cartManager.state
    }

    func switchCartModeUniformly(_ targetMode: CartMode) {
        let violations = cartManager.switchModeUniformly(targetMode)
        cartState = cartManager.state
        if !violations.isEmpty {
            showToast("\(violations.count) item(s) exceed available stock for SELL")
        }
    }

    func confirmCartSwitch() {
        guard let pending = cartState.pendingSwitch else { return }
        if pending.targetMode == .sell && pending.quantity > pending.product.stockQuantity + 1e-6 {
            cartManager.dismissPendingSwitch()
            cartState = cartManager.state
            showToast("\(pending.product.name) has only \(formatQty(pending.product.stockQuantity)) \(pending.product.unit) in stock")
            return
        }
        cartManager.confirmClearAndSwitch()
        cartState = cartManager.state
        showToast("Switched cart to \(pending.targetMode.shortLabel)")
    }

    func dismissCartSwitch() {
        cartManager.dismissPendingSwitch()
        cartState = cartManager.state
    }

    func clearCart() {
        cartManager.clear()
        cartState = cartManager.state
    }

    // MARK: - Toast Notifications

    func showToast(_ message: String) {
        toastTask?.cancel()
        toastMessage = message
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_600_000_000)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                if self?.toastMessage == message {
                    self?.toastMessage = nil
                }
            }
        }
    }

    // MARK: - Product Image Cache & JPEG Compressor

    private func imageCacheKey(productId: String, updatedAt: Int64) -> String {
        "\(productId)_\(updatedAt)"
    }

    func cachedImage(for product: Product) -> UIImage? {
        guard product.hasImage else { return nil }
        return cachedImages[imageCacheKey(productId: product.productId, updatedAt: product.updatedAt)]
    }

    func loadProductImage(for product: Product) async -> UIImage? {
        guard product.hasImage else { return nil }
        let key = imageCacheKey(productId: product.productId, updatedAt: product.updatedAt)
        if let cached = cachedImages[key] {
            return cached
        }
        if failedImageKeys.contains(key) || inFlightImageKeys.contains(key) {
            return nil
        }

        inFlightImageKeys.insert(key)
        defer { inFlightImageKeys.remove(key) }

        guard let data = await apiClient.fetchProductImage(productId: product.productId),
              let image = UIImage(data: data) else {
            failedImageKeys.insert(key)
            return nil
        }

        storeCachedImage(image, productId: product.productId, updatedAt: product.updatedAt)
        return image
    }

    private func storeCachedImage(_ image: UIImage, productId: String, updatedAt: Int64) {
        let key = imageCacheKey(productId: productId, updatedAt: updatedAt)
        failedImageKeys.remove(key)
        cachedImages[key] = image
        imageKeyOrder.removeAll(where: { $0 == key })
        imageKeyOrder.append(key)

        while imageKeyOrder.count > maxCachedImages {
            let evicted = imageKeyOrder.removeFirst()
            cachedImages.removeValue(forKey: evicted)
        }
    }

    private func evictCachedImages(for productId: String) {
        let prefix = "\(productId)_"
        cachedImages.keys.filter { $0.hasPrefix(prefix) }.forEach { cachedImages.removeValue(forKey: $0) }
        imageKeyOrder.removeAll { $0.hasPrefix(prefix) }
        failedImageKeys = failedImageKeys.filter { !$0.hasPrefix(prefix) }
    }

    func clearImageCache() {
        cachedImages.removeAll()
        imageKeyOrder.removeAll()
        failedImageKeys.removeAll()
        inFlightImageKeys.removeAll()
    }

    static func compressImageToJPEG(
        _ image: UIImage,
        maxEdge: CGFloat = 800,
        initialQuality: CGFloat = 0.78,
        maxBytes: Int = 400_000
    ) -> (data: Data, width: Int, height: Int)? {
        let originalSize = image.size
        guard originalSize.width > 0, originalSize.height > 0 else { return nil }

        let longest = max(originalSize.width, originalSize.height)
        let scaleFactor = longest > maxEdge ? (maxEdge / longest) : 1.0
        let targetSize = CGSize(
            width: max(1, (originalSize.width * scaleFactor).rounded()),
            height: max(1, (originalSize.height * scaleFactor).rounded())
        )

        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { _ in
            UIColor.white.setFill()
            UIRectFill(CGRect(origin: .zero, size: targetSize))
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }

        var quality = initialQuality
        guard var jpeg = rendered.jpegData(compressionQuality: quality) else { return nil }
        while jpeg.count > maxBytes && quality > 0.40 {
            quality -= 0.10
            if let smaller = rendered.jpegData(compressionQuality: quality) {
                jpeg = smaller
            } else {
                break
            }
        }
        return (jpeg, Int(targetSize.width), Int(targetSize.height))
    }
}
