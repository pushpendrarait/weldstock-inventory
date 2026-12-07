import Foundation

final class WeldApiClient: @unchecked Sendable {
    static let firebaseSparkUrl = "firebase://weldstock-pushp"
    static let renderProdUrl = "https://weldstock-backend.onrender.com"
    static let simulatorLocalUrl = "http://localhost:8080"
    static let requestTimeoutSeconds: TimeInterval = 60
    static let resourceTimeoutSeconds: TimeInterval = 90

    private let lock = NSLock()
    private var _baseUrl: String
    private var _authToken: String?
    private var _activeUserId: String?
    private let session: URLSession
    private let decoder = JSONDecoder()
    private let encoder = JSONEncoder()
    let firestoreClient = FirestoreRestClient()

    var baseUrl: String {
        get {
            lock.lock()
            defer { lock.unlock() }
            return _baseUrl
        }
        set {
            let norm = Self.normalizeBaseUrl(newValue)
            guard !norm.isEmpty else { return }
            lock.lock()
            _baseUrl = norm
            lock.unlock()
        }
    }

    var isFirebaseMode: Bool {
        baseUrl.lowercased().hasPrefix("firebase://")
    }

    var authToken: String? {
        get {
            lock.lock()
            defer { lock.unlock() }
            return _authToken
        }
        set {
            lock.lock()
            _authToken = newValue
            lock.unlock()
            firestoreClient.authToken = newValue
        }
    }

    var activeUserId: String? {
        get {
            lock.lock()
            defer { lock.unlock() }
            return _activeUserId
        }
        set {
            lock.lock()
            _activeUserId = newValue
            lock.unlock()
            firestoreClient.activeUserId = newValue
        }
    }

    var onSessionUpdated: (@Sendable (UserProfile, String) -> Void)? {
        get { firestoreClient.onSessionUpdated }
        set { firestoreClient.onSessionUpdated = newValue }
    }

    func restoreSession(user: UserProfile, token: String) {
        authToken = token
        activeUserId = user.uid
        firestoreClient.restoreSession(user: user, token: token)
    }

    init(baseUrl: String = WeldApiClient.firebaseSparkUrl, session: URLSession? = nil) {
        let normalized = Self.normalizeBaseUrl(baseUrl)
        self._baseUrl = normalized.isEmpty ? Self.firebaseSparkUrl : normalized

        if let provided = session {
            self.session = provided
        } else {
            let config = URLSessionConfiguration.default
            config.timeoutIntervalForRequest = Self.requestTimeoutSeconds
            config.timeoutIntervalForResource = Self.resourceTimeoutSeconds
            config.waitsForConnectivity = false
            self.session = URLSession(configuration: config)
        }
    }

    /// Strips trailing slashes and trailing `/api/v1` segment (case-insensitive)
    /// so callers can store either root origin or `/api/v1`-suffixed URLs safely.
    static func normalizeBaseUrl(_ raw: String?) -> String {
        guard let raw else { return "" }
        var cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return "" }

        while cleaned.hasSuffix("/") {
            cleaned.removeLast()
        }
        if cleaned.lowercased().hasSuffix("/api/v1") {
            cleaned = String(cleaned.dropLast("/api/v1".count))
        }
        while cleaned.hasSuffix("/") {
            cleaned.removeLast()
        }
        return cleaned
    }

    func clearAuth() {
        lock.lock()
        _authToken = nil
        _activeUserId = nil
        lock.unlock()
        firestoreClient.clearAuth()
    }

    // MARK: - Health Endpoint

    func checkHealth(customUrl: String? = nil) async -> HealthStatus? {
        let targetBase = Self.normalizeBaseUrl(customUrl ?? baseUrl)
        guard !targetBase.isEmpty else { return nil }
        if targetBase.lowercased().hasPrefix("firebase://") {
            return await firestoreClient.checkHealth()
        }
        guard let url = buildURL(path: "/api/v1/health", baseOverride: targetBase) else { return nil }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.timeoutInterval = Self.requestTimeoutSeconds

        let startedAt = Date()
        do {
            let (data, response) = try await session.data(for: request)
            let latencyMs = max(0, Int(Date().timeIntervalSince(startedAt) * 1000.0))
            guard let http = response as? HTTPURLResponse else { return nil }

            if (200...299).contains(http.statusCode) {
                return try? parseHealthData(data, url: targetBase, latencyMs: latencyMs)
            }
            if http.statusCode == 503, var parsed = try? parseHealthData(data, url: targetBase, latencyMs: latencyMs) {
                parsed.isOnline = false
                return parsed
            }
            return nil
        } catch {
            return nil
        }
    }

    // MARK: - Authentication APIs

    private struct LoginPayload: Encodable {
        let username: String
        let password: String
    }

    private struct RegisterPayload: Encodable {
        let username: String
        let password: String
        let fullName: String
        let businessName: String?
    }

    func login(username: String, password: String) async throws -> AuthResult {
        if isFirebaseMode {
            let result = try await firestoreClient.login(username: username, password: password)
            authToken = result.token
            activeUserId = result.user.uid
            return result
        }
        let body = try encoder.encode(
            LoginPayload(
                username: username.trimmingCharacters(in: .whitespacesAndNewlines),
                password: password
            )
        )
        let data = try await performRequest(path: "/api/v1/auth/login", method: "POST", body: body)
        return try parseAndStoreAuth(from: data)
    }

    func register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ) async throws -> AuthResult {
        if isFirebaseMode {
            let result = try await firestoreClient.register(
                fullName: fullName,
                businessName: businessName,
                username: username,
                password: password
            )
            authToken = result.token
            activeUserId = result.user.uid
            return result
        }
        let cleanBusiness = businessName?.trimmingCharacters(in: .whitespacesAndNewlines)
        let body = try encoder.encode(
            RegisterPayload(
                username: username.trimmingCharacters(in: .whitespacesAndNewlines),
                password: password,
                fullName: fullName.trimmingCharacters(in: .whitespacesAndNewlines),
                businessName: (cleanBusiness?.isEmpty == false) ? cleanBusiness : nil
            )
        )
        let data = try await performRequest(path: "/api/v1/auth/register", method: "POST", body: body)
        return try parseAndStoreAuth(from: data)
    }

    private struct MeNestedWrapper: Decodable {
        let user: UserProfile?
    }

    func fetchMe() async throws -> UserProfile {
        if isFirebaseMode {
            return try await firestoreClient.fetchMe()
        }
        let data = try await performRequest(path: "/api/v1/auth/me", method: "GET")
        if let envelope = try? decoder.decode(ApiResponse<UserProfile>.self, from: data),
           let profile = envelope.data {
            return profile
        }
        if let nested = try? decoder.decode(ApiResponse<MeNestedWrapper>.self, from: data),
           let profile = nested.data?.user {
            return profile
        }
        return try decoder.decode(UserProfile.self, from: data)
    }

    // MARK: - Depots APIs

    private struct CreateDepotPayload: Encodable {
        let name: String
        let code: String?
        let location: String?
    }

    func fetchDepots() async throws -> [Depot] {
        if isFirebaseMode {
            return try await firestoreClient.fetchDepots()
        }
        let data = try await performRequest(path: "/api/v1/depots", method: "GET")
        return try decodeArray(Depot.self, from: data)
    }

    func createDepot(name: String, code: String? = nil, location: String? = nil) async throws -> Depot {
        if isFirebaseMode {
            return try await firestoreClient.createDepot(name: name, code: code, location: location)
        }
        let cleanCode = code?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanLocation = location?.trimmingCharacters(in: .whitespacesAndNewlines)
        let body = try encoder.encode(
            CreateDepotPayload(
                name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                code: (cleanCode?.isEmpty == false) ? cleanCode : nil,
                location: (cleanLocation?.isEmpty == false) ? cleanLocation : nil
            )
        )
        let data = try await performRequest(path: "/api/v1/depots", method: "POST", body: body)
        return try decodeObject(Depot.self, from: data)
    }

    // MARK: - Categories & Products APIs

    func fetchCategories(query: String? = nil, depotId: String? = nil) async throws -> [Category] {
        if isFirebaseMode {
            return try await firestoreClient.fetchCategories(query: query, depotId: depotId)
        }
        var items: [URLQueryItem] = []
        if let q = query?.trimmingCharacters(in: .whitespacesAndNewlines), !q.isEmpty {
            items.append(URLQueryItem(name: "q", value: q))
        }
        if let d = depotId?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty {
            items.append(URLQueryItem(name: "depotId", value: d))
        }
        let data = try await performRequest(path: "/api/v1/categories", queryItems: items, method: "GET")
        return try decodeArray(Category.self, from: data)
    }

    func fetchProducts(
        categoryId: String? = nil,
        query: String? = nil,
        lowStockOnly: Bool = false,
        depotId: String? = nil
    ) async throws -> [Product] {
        if isFirebaseMode {
            return try await firestoreClient.fetchProducts(
                categoryId: categoryId,
                query: query,
                lowStockOnly: lowStockOnly,
                depotId: depotId
            )
        }
        var items: [URLQueryItem] = []
        if let cid = categoryId?.trimmingCharacters(in: .whitespacesAndNewlines), !cid.isEmpty {
            items.append(URLQueryItem(name: "categoryId", value: cid))
        }
        if let q = query?.trimmingCharacters(in: .whitespacesAndNewlines), !q.isEmpty {
            items.append(URLQueryItem(name: "q", value: q))
        }
        if lowStockOnly {
            items.append(URLQueryItem(name: "lowStockOnly", value: "true"))
        }
        if let d = depotId?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty {
            items.append(URLQueryItem(name: "depotId", value: d))
        }
        let data = try await performRequest(path: "/api/v1/products", queryItems: items, method: "GET")
        return try decodeArray(Product.self, from: data)
    }

    private struct CreateProductPayload: Encodable {
        let categoryId: String?
        let newCategoryName: String?
        let name: String
        let sku: String?
        let brand: String?
        let sizeSpec: String?
        let unit: String
        let openingStock: Double
        let minStockAlert: Double
        let depotId: String?
        let imageBase64: String?
        let imageContentType: String?
    }

    func createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String? = nil,
        sizeSpec: String? = nil,
        sku: String? = nil,
        unit: String = "Boxes",
        openingStock: Double = 0.0,
        minStockAlert: Double = 10.0,
        depotId: String? = nil,
        imageData: Data? = nil,
        imageContentType: String = "image/jpeg"
    ) async throws -> Product {
        if isFirebaseMode {
            return try await firestoreClient.createProduct(
                categoryId: categoryId,
                newCategoryName: newCategoryName,
                name: name,
                brand: brand,
                sizeSpec: sizeSpec,
                sku: sku,
                unit: unit,
                openingStock: openingStock,
                minStockAlert: minStockAlert,
                depotId: depotId,
                imageData: imageData,
                imageContentType: imageContentType
            )
        }
        let cleanNewCat = nonBlank(newCategoryName)
        let cleanCatId = cleanNewCat == nil ? nonBlank(categoryId) : nil
        let cleanUnit = nonBlank(unit) ?? "Boxes"
        let hasImageBytes = (imageData?.isEmpty == false)

        let payload = CreateProductPayload(
            categoryId: cleanCatId,
            newCategoryName: cleanNewCat,
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            sku: nonBlank(sku),
            brand: nonBlank(brand),
            sizeSpec: nonBlank(sizeSpec),
            unit: cleanUnit,
            openingStock: max(0.0, roundQty(openingStock)),
            minStockAlert: max(0.0, roundQty(minStockAlert)),
            depotId: nonBlank(depotId),
            imageBase64: hasImageBytes ? imageData?.base64EncodedString() : nil,
            imageContentType: hasImageBytes ? imageContentType : nil
        )
        let body = try encoder.encode(payload)
        let data = try await performRequest(path: "/api/v1/products", method: "POST", body: body)
        return try decodeObject(Product.self, from: data)
    }

    private struct UpdateProductPayload: Encodable {
        let categoryId: String?
        let newCategoryName: String?
        let name: String
        let sku: String?
        let brand: String?
        let sizeSpec: String?
        let unit: String
        let stockQuantity: Double?
        let minStockAlert: Double
        let depotId: String?
        let imageBase64: String?
        let imageContentType: String?
        let removeImage: Bool
    }

    func updateProduct(
        productId: String,
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String? = nil,
        sizeSpec: String? = nil,
        sku: String? = nil,
        unit: String = "Boxes",
        depotId: String? = nil,
        stockQuantity: Double? = nil,
        minStockAlert: Double = 10.0,
        imageData: Data? = nil,
        imageContentType: String = "image/jpeg",
        removeImage: Bool = false
    ) async throws -> Product {
        if isFirebaseMode {
            return try await firestoreClient.updateProduct(
                productId: productId,
                categoryId: categoryId,
                newCategoryName: newCategoryName,
                name: name,
                brand: brand,
                sizeSpec: sizeSpec,
                sku: sku,
                unit: unit,
                depotId: depotId,
                stockQuantity: stockQuantity,
                minStockAlert: minStockAlert,
                imageData: imageData,
                imageContentType: imageContentType,
                removeImage: removeImage
            )
        }
        let cleanNewCat = nonBlank(newCategoryName)
        let cleanCatId = cleanNewCat == nil ? nonBlank(categoryId) : nil
        let cleanUnit = nonBlank(unit) ?? "Boxes"
        let shouldUploadImage = !removeImage && (imageData?.isEmpty == false)

        let payload = UpdateProductPayload(
            categoryId: cleanCatId,
            newCategoryName: cleanNewCat,
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            sku: nonBlank(sku),
            brand: nonBlank(brand),
            sizeSpec: nonBlank(sizeSpec),
            unit: cleanUnit,
            stockQuantity: stockQuantity.map { max(0.0, roundQty($0)) },
            minStockAlert: max(0.0, roundQty(minStockAlert)),
            depotId: nonBlank(depotId),
            imageBase64: shouldUploadImage ? imageData?.base64EncodedString() : nil,
            imageContentType: shouldUploadImage ? imageContentType : nil,
            removeImage: removeImage
        )
        let encodedId = encodePathComponent(productId)
        let body = try encoder.encode(payload)
        let data = try await performRequest(path: "/api/v1/products/\(encodedId)", method: "PUT", body: body)
        return try decodeObject(Product.self, from: data)
    }

    private struct DeleteProductResult: Decodable {
        let deleted: Bool?
    }

    func deleteProduct(productId: String) async throws -> Bool {
        if isFirebaseMode {
            return try await firestoreClient.deleteProduct(productId: productId)
        }
        let encodedId = encodePathComponent(productId)
        let data = try await performRequest(path: "/api/v1/products/\(encodedId)", method: "DELETE")
        if let result = try? decodeObject(DeleteProductResult.self, from: data) {
            return result.deleted ?? true
        }
        return true
    }

    func fetchProductImage(productId: String) async -> Data? {
        if isFirebaseMode {
            return await firestoreClient.fetchProductImage(productId: productId)
        }
        let encodedId = encodePathComponent(productId)
        guard let url = buildURL(path: "/api/v1/products/\(encodedId)/image") else { return nil }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.timeoutInterval = Self.requestTimeoutSeconds
        if let token = authToken, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse,
                  (200...299).contains(http.statusCode),
                  !data.isEmpty else {
                return nil
            }
            return data
        } catch {
            return nil
        }
    }

    // MARK: - Transactions & Ledger APIs

    private struct TransactionItemPayload: Encodable {
        let productId: String
        let quantity: Double
    }

    private struct CreateTransactionPayload: Encodable {
        let txnType: String
        let billNumber: String
        let challanNumber: String
        let comment: String?
        let depotId: String?
        let items: [TransactionItemPayload]
    }

    func submitTransaction(
        txnType: CartMode,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        items: [CartItem],
        depotId: String? = nil
    ) async throws -> TransactionRecord {
        if isFirebaseMode {
            return try await firestoreClient.submitTransaction(
                txnType: txnType,
                billNumber: billNumber,
                challanNumber: challanNumber,
                comment: comment,
                items: items,
                depotId: depotId
            )
        }
        let payload = CreateTransactionPayload(
            txnType: txnType.apiValue,
            billNumber: billNumber.trimmingCharacters(in: .whitespacesAndNewlines),
            challanNumber: challanNumber.trimmingCharacters(in: .whitespacesAndNewlines),
            comment: nonBlank(comment),
            depotId: nonBlank(depotId),
            items: items.map { TransactionItemPayload(productId: $0.product.productId, quantity: $0.quantity) }
        )
        let body = try encoder.encode(payload)
        let data = try await performRequest(path: "/api/v1/transactions", method: "POST", body: body)
        return try decodeObject(TransactionRecord.self, from: data)
    }

    func fetchTransactions(
        typeFilter: CartMode? = nil,
        query: String? = nil,
        depotId: String? = nil,
        limit: Int = 1000
    ) async throws -> [TransactionRecord] {
        if isFirebaseMode {
            return try await firestoreClient.fetchTransactions(
                typeFilter: typeFilter,
                query: query,
                depotId: depotId,
                limit: limit
            )
        }
        var items: [URLQueryItem] = [
            URLQueryItem(name: "limit", value: String(limit))
        ]
        if let typeFilter {
            items.append(URLQueryItem(name: "type", value: typeFilter.apiValue))
        }
        if let q = query?.trimmingCharacters(in: .whitespacesAndNewlines), !q.isEmpty {
            items.append(URLQueryItem(name: "q", value: q))
        }
        if let d = depotId?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty {
            items.append(URLQueryItem(name: "depotId", value: d))
        }
        let data = try await performRequest(path: "/api/v1/transactions", queryItems: items, method: "GET")
        return try decodeArray(TransactionRecord.self, from: data)
    }

    // MARK: - Internal Parsers (also used in Unit Tests)

    func parseHealthData(
        _ data: Data,
        url: String = WeldApiClient.renderProdUrl,
        latencyMs: Int = 0
    ) throws -> HealthStatus {
        let envelope = try? decoder.decode(ApiResponse<HealthPayloadDTO>.self, from: data)
        let dto: HealthPayloadDTO
        if let wrapped = envelope?.data {
            dto = wrapped
        } else {
            dto = try decoder.decode(HealthPayloadDTO.self, from: data)
        }

        let cleanUrl = Self.normalizeBaseUrl(url)
        let isLocal = cleanUrl.contains("localhost") || cleanUrl.contains("127.0.0.1")
        let rawStatus = dto.status ?? ((envelope?.success ?? true) ? "UP" : "DOWN")
        let dbField = dto.database ?? "Neon PostgreSQL"
        let dbConnected = dto.dbConnected ?? (
            dbField.caseInsensitiveCompare("UP") == .orderedSame ||
            rawStatus.caseInsensitiveCompare("UP") == .orderedSame
        )
        let isOnline = rawStatus.caseInsensitiveCompare("UP") == .orderedSame || (envelope?.success == true && dbConnected)

        return HealthStatus(
            status: rawStatus,
            service: dto.service ?? "weldstock-backend",
            hosting: dto.hosting ?? (isLocal ? "Localhost Dev (8080)" : "Render"),
            runtime: dto.runtime ?? "Java 21 LTS + Spring Boot 3.2.3",
            database: dbField,
            dbConnected: dbConnected,
            depotsCount: dto.depotsCount ?? 0,
            categoriesCount: dto.categoriesCount ?? 0,
            productsCount: dto.productsCount ?? 0,
            transactionsCount: dto.transactionsCount ?? 0,
            latencyMs: latencyMs,
            url: cleanUrl,
            isOnline: isOnline,
            message: envelope?.message,
            timestamp: dto.timestamp ?? envelope?.timestamp ?? Int64(Date().timeIntervalSince1970 * 1000.0)
        )
    }

    func parseAndStoreAuth(from data: Data) throws -> AuthResult {
        let auth = try decodeObject(AuthResult.self, from: data)
        if !auth.token.isEmpty {
            authToken = auth.token
        }
        activeUserId = auth.user.uid
        return auth
    }

    func parseDepot(from data: Data) throws -> Depot {
        try decodeObject(Depot.self, from: data)
    }

    func parseCategory(from data: Data) throws -> Category {
        try decodeObject(Category.self, from: data)
    }

    func parseProduct(from data: Data) throws -> Product {
        try decodeObject(Product.self, from: data)
    }

    func parseTransaction(from data: Data) throws -> TransactionRecord {
        try decodeObject(TransactionRecord.self, from: data)
    }

    func parseApiError(statusCode: Int, data: Data) -> WeldApiError {
        WeldApiError.parse(statusCode: statusCode, data: data)
    }

    // MARK: - HTTP Transport & Envelope Unwrapping

    private func buildURL(path: String, queryItems: [URLQueryItem] = [], baseOverride: String? = nil) -> URL? {
        let root = Self.normalizeBaseUrl(baseOverride ?? baseUrl)
        guard !root.isEmpty else { return nil }
        let normalizedPath = path.hasPrefix("/") ? path : "/\(path)"
        var components = URLComponents(string: "\(root)\(normalizedPath)")
        if !queryItems.isEmpty {
            components?.queryItems = queryItems
        }
        return components?.url
    }

    private func performRequest(
        path: String,
        queryItems: [URLQueryItem] = [],
        method: String,
        body: Data? = nil
    ) async throws -> Data {
        guard let url = buildURL(path: path, queryItems: queryItems) else {
            throw WeldApiError(statusCode: 0, message: "Invalid backend server URL")
        }

        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = Self.requestTimeoutSeconds
        request.setValue("application/json", forHTTPHeaderField: "Accept")

        if let body, method == "POST" || method == "PUT" || method == "PATCH" {
            request.httpBody = body
            request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        }

        if let token = authToken, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        let (data, response): (Data, URLResponse)
        do {
            (data, response) = try await session.data(for: request)
        } catch let urlErr as URLError {
            if urlErr.code == .timedOut {
                throw WeldApiError(
                    statusCode: 0,
                    errorCode: "TIMEOUT",
                    message: "Server timed out (Render Free Tier may still be waking up). Please retry."
                )
            }
            throw WeldApiError(statusCode: 0, message: urlErr.localizedDescription)
        } catch {
            throw WeldApiError(statusCode: 0, message: error.localizedDescription)
        }

        guard let http = response as? HTTPURLResponse else {
            throw WeldApiError(statusCode: 0, message: "Unexpected non-HTTP response")
        }

        guard (200...299).contains(http.statusCode) else {
            throw WeldApiError.parse(statusCode: http.statusCode, data: data)
        }
        return data
    }

    private struct EnvelopeStatusProbe: Decodable {
        let success: Bool?
    }

    private func ensureSuccessEnvelope(_ data: Data) throws {
        if let probe = try? decoder.decode(EnvelopeStatusProbe.self, from: data),
           probe.success == false {
            throw WeldApiError.parse(statusCode: 400, data: data)
        }
    }

    private func decodeObject<T: Decodable>(_ type: T.Type, from data: Data) throws -> T {
        try ensureSuccessEnvelope(data)
        if let envelope = try? decoder.decode(ApiResponse<T>.self, from: data),
           let unwrapped = envelope.data {
            return unwrapped
        }
        return try decoder.decode(T.self, from: data)
    }

    private func decodeArray<T: Decodable>(_ type: T.Type, from data: Data) throws -> [T] {
        try ensureSuccessEnvelope(data)
        if let envelope = try? decoder.decode(ApiResponse<[T]>.self, from: data),
           let unwrapped = envelope.data {
            return unwrapped
        }
        return try decoder.decode([T].self, from: data)
    }

    private func encodePathComponent(_ raw: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/")
        return raw.addingPercentEncoding(withAllowedCharacters: allowed) ?? raw
    }

    private func nonBlank(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}
