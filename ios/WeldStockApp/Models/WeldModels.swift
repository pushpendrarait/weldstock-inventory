import Foundation

// MARK: - Timestamp & Primitive Decoding Helpers

private enum TimestampParser {
    private static let isoWithFraction: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter
    }()

    private static let isoStandard: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter
    }()

    static func parseMillis(from string: String) -> Int64? {
        let trimmed = string.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let intVal = Int64(trimmed) {
            return intVal
        }
        if let doubleVal = Double(trimmed) {
            return Int64(doubleVal)
        }
        if let date = isoWithFraction.date(from: trimmed) ?? isoStandard.date(from: trimmed) {
            return Int64(date.timeIntervalSince1970 * 1000.0)
        }
        return nil
    }
}

func roundQty(_ raw: Double) -> Double {
    guard raw.isFinite else { return 0.0 }
    return (raw * 10000.0).rounded() / 10000.0
}

func formatQty(_ raw: Double) -> String {
    let r = roundQty(raw)
    let whole = r.rounded()
    if abs(r - whole) < 1e-6, let intVal = Int64(exactly: whole) {
        return String(intVal)
    }
    var str = String(format: "%.4f", r)
    while str.last == "0" { str.removeLast() }
    if str.last == "." { str.removeLast() }
    return str
}

extension KeyedDecodingContainer {
    func decodeFlexibleDouble(forKey key: Key, defaultValue: Double = 0.0) -> Double {
        if let doubleVal = try? decodeIfPresent(Double.self, forKey: key) {
            return roundQty(doubleVal)
        }
        if let intVal = try? decodeIfPresent(Int64.self, forKey: key) {
            return Double(intVal)
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key),
           let parsed = Double(strVal.trimmingCharacters(in: .whitespacesAndNewlines)) {
            return roundQty(parsed)
        }
        return defaultValue
    }

    func decodeFlexibleDoubleIfPresent(forKey key: Key) -> Double? {
        if let doubleVal = try? decodeIfPresent(Double.self, forKey: key) {
            return roundQty(doubleVal)
        }
        if let intVal = try? decodeIfPresent(Int64.self, forKey: key) {
            return Double(intVal)
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key) {
            return Double(strVal.trimmingCharacters(in: .whitespacesAndNewlines)).map(roundQty)
        }
        return nil
    }

    func decodeTimestampMs(forKey key: Key, defaultValue: Int64 = 0) -> (ms: Int64, rawText: String?) {
        if let intVal = try? decodeIfPresent(Int64.self, forKey: key) {
            return (intVal, nil)
        }
        if let doubleVal = try? decodeIfPresent(Double.self, forKey: key) {
            return (Int64(doubleVal), nil)
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key) {
            let trimmed = strVal.trimmingCharacters(in: .whitespacesAndNewlines)
            if let parsed = TimestampParser.parseMillis(from: trimmed) {
                return (parsed, trimmed)
            }
            return (defaultValue, trimmed.isEmpty ? nil : trimmed)
        }
        return (defaultValue, nil)
    }

    func decodeFlexibleInt(forKey key: Key, defaultValue: Int = 0) -> Int {
        if let intVal = try? decodeIfPresent(Int.self, forKey: key) {
            return intVal
        }
        if let int64Val = try? decodeIfPresent(Int64.self, forKey: key) {
            return Int(int64Val)
        }
        if let doubleVal = try? decodeIfPresent(Double.self, forKey: key) {
            return Int(doubleVal)
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key),
           let parsed = Int(strVal.trimmingCharacters(in: .whitespacesAndNewlines)) {
            return parsed
        }
        return defaultValue
    }

    func decodeFlexibleIntIfPresent(forKey key: Key) -> Int? {
        if let intVal = try? decodeIfPresent(Int.self, forKey: key) {
            return intVal
        }
        if let int64Val = try? decodeIfPresent(Int64.self, forKey: key) {
            return Int(int64Val)
        }
        if let doubleVal = try? decodeIfPresent(Double.self, forKey: key) {
            return Int(doubleVal)
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key) {
            return Int(strVal.trimmingCharacters(in: .whitespacesAndNewlines))
        }
        return nil
    }

    func decodeFlexibleBool(forKey key: Key, defaultValue: Bool = false) -> Bool {
        if let boolVal = try? decodeIfPresent(Bool.self, forKey: key) {
            return boolVal
        }
        if let intVal = try? decodeIfPresent(Int.self, forKey: key) {
            return intVal != 0
        }
        if let strVal = try? decodeIfPresent(String.self, forKey: key) {
            let lower = strVal.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if lower == "true" || lower == "1" { return true }
            if lower == "false" || lower == "0" { return false }
        }
        return defaultValue
    }

    func decodeNonBlankString(forKey key: Key) -> String? {
        guard let raw = try? decodeIfPresent(String.self, forKey: key) else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }
}

// MARK: - API Response Envelope

struct ApiResponse<T: Decodable>: Decodable {
    let success: Bool?
    let message: String?
    let data: T?
    let code: String?
    let timestamp: Int64?

    enum CodingKeys: String, CodingKey {
        case success, message, data, code, timestamp
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        success = try? container.decodeIfPresent(Bool.self, forKey: .success)
        message = try? container.decodeIfPresent(String.self, forKey: .message)
        data = try? container.decodeIfPresent(T.self, forKey: .data)
        code = try? container.decodeIfPresent(String.self, forKey: .code)
        let ts = container.decodeTimestampMs(forKey: .timestamp, defaultValue: 0)
        timestamp = ts.ms > 0 ? ts.ms : nil
    }
}

// MARK: - Core Domain Models

enum CartMode: String, Codable, CaseIterable, Sendable {
    case add = "ADD"
    case sell = "SELL"

    var apiValue: String { rawValue }

    var shortLabel: String {
        switch self {
        case .add: return "+ ADD"
        case .sell: return "- SELL"
        }
    }

    var fullLabel: String {
        switch self {
        case .add: return "Add to Inventory (+)"
        case .sell: return "Sell / Check Out (-)"
        }
    }

    var symbol: String {
        switch self {
        case .add: return "+"
        case .sell: return "-"
        }
    }

    static func fromApi(_ raw: String?) -> CartMode {
        let normalized = raw?.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() ?? ""
        switch normalized {
        case "SELL", "OUT", "CHECKOUT", "REMOVE":
            return .sell
        default:
            return .add
        }
    }
}

struct UserProfile: Codable, Equatable, Sendable {
    let uid: String
    let username: String
    let fullName: String
    let businessName: String?
    let accountId: String?
    let role: String
    let refreshToken: String?
    let tokenExpiresAtMs: Int64

    var isAdmin: Bool {
        role.localizedCaseInsensitiveContains("ADMIN")
    }

    init(
        uid: String,
        username: String,
        fullName: String,
        businessName: String? = nil,
        accountId: String? = nil,
        role: String = "ROLE_OPERATOR",
        refreshToken: String? = nil,
        tokenExpiresAtMs: Int64 = 0
    ) {
        self.uid = uid
        self.username = username
        self.fullName = fullName
        self.businessName = businessName
        self.accountId = accountId
        self.role = role
        self.refreshToken = refreshToken
        self.tokenExpiresAtMs = tokenExpiresAtMs
    }

    enum CodingKeys: String, CodingKey {
        case uid, id, username, fullName, businessName, accountId, role, refreshToken, tokenExpiresAtMs
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        uid = c.decodeNonBlankString(forKey: .uid) ?? c.decodeNonBlankString(forKey: .id) ?? "usr_remote"
        let uname = c.decodeNonBlankString(forKey: .username) ?? "operator"
        username = uname
        fullName = c.decodeNonBlankString(forKey: .fullName) ?? uname
        businessName = c.decodeNonBlankString(forKey: .businessName)
        accountId = c.decodeNonBlankString(forKey: .accountId)
        role = c.decodeNonBlankString(forKey: .role) ?? "ROLE_OPERATOR"
        refreshToken = c.decodeNonBlankString(forKey: .refreshToken)
        tokenExpiresAtMs = (try? c.decodeIfPresent(Int64.self, forKey: .tokenExpiresAtMs)) ?? 0
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(uid, forKey: .uid)
        try c.encode(username, forKey: .username)
        try c.encode(fullName, forKey: .fullName)
        try c.encodeIfPresent(businessName, forKey: .businessName)
        try c.encodeIfPresent(accountId, forKey: .accountId)
        try c.encode(role, forKey: .role)
        try c.encodeIfPresent(refreshToken, forKey: .refreshToken)
        if tokenExpiresAtMs > 0 {
            try c.encode(tokenExpiresAtMs, forKey: .tokenExpiresAtMs)
        }
    }
}

struct AuthResult: Decodable, Equatable, Sendable {
    let token: String
    let tokenType: String
    let expiresInSeconds: Int64
    let user: UserProfile

    init(token: String, tokenType: String = "Bearer", expiresInSeconds: Int64 = 86_400, user: UserProfile) {
        self.token = token
        self.tokenType = tokenType
        self.expiresInSeconds = expiresInSeconds
        self.user = user
    }

    enum CodingKeys: String, CodingKey {
        case token, accessToken, tokenType, expiresInSeconds, user
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        token = c.decodeNonBlankString(forKey: .token) ?? c.decodeNonBlankString(forKey: .accessToken) ?? ""
        tokenType = c.decodeNonBlankString(forKey: .tokenType) ?? "Bearer"
        expiresInSeconds = Int64(c.decodeFlexibleInt(forKey: .expiresInSeconds, defaultValue: 86_400))
        user = (try? c.decode(UserProfile.self, forKey: .user)) ?? UserProfile(uid: "usr_remote", username: "operator", fullName: "Operator")
    }
}

struct HealthStatus: Equatable, Sendable {
    let status: String
    let service: String
    let hosting: String
    let runtime: String
    let database: String
    let dbConnected: Bool
    let depotsCount: Int
    let categoriesCount: Int
    let productsCount: Int
    let transactionsCount: Int
    let latencyMs: Int
    let url: String
    var isOnline: Bool
    let message: String?
    let timestamp: Int64
}

struct HealthPayloadDTO: Decodable {
    let status: String?
    let service: String?
    let hosting: String?
    let runtime: String?
    let database: String?
    let dbConnected: Bool?
    let depotsCount: Int?
    let categoriesCount: Int?
    let productsCount: Int?
    let transactionsCount: Int?
    let timestamp: Int64?

    enum CodingKeys: String, CodingKey {
        case status, service, hosting, runtime, database, dbConnected
        case depotsCount, categoriesCount, productsCount, transactionsCount, timestamp
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        status = c.decodeNonBlankString(forKey: .status)
        service = c.decodeNonBlankString(forKey: .service)
        hosting = c.decodeNonBlankString(forKey: .hosting)
        runtime = c.decodeNonBlankString(forKey: .runtime)
        database = c.decodeNonBlankString(forKey: .database)
        dbConnected = (try? c.decodeIfPresent(Bool.self, forKey: .dbConnected)) ?? nil
        depotsCount = c.decodeFlexibleIntIfPresent(forKey: .depotsCount)
        categoriesCount = c.decodeFlexibleIntIfPresent(forKey: .categoriesCount)
        productsCount = c.decodeFlexibleIntIfPresent(forKey: .productsCount)
        transactionsCount = c.decodeFlexibleIntIfPresent(forKey: .transactionsCount)
        let ts = c.decodeTimestampMs(forKey: .timestamp, defaultValue: 0)
        timestamp = ts.ms > 0 ? ts.ms : nil
    }
}

struct Depot: Decodable, Identifiable, Equatable, Hashable, Sendable {
    var id: String { depotId }
    let depotId: String
    let name: String
    let code: String
    let location: String
    let defaultDepot: Bool
    let displayOrder: Int
    let productCount: Int
    let totalStock: Double
    let lowStockCount: Int

    init(
        depotId: String,
        name: String,
        code: String = "",
        location: String = "",
        defaultDepot: Bool = false,
        displayOrder: Int = 0,
        productCount: Int = 0,
        totalStock: Double = 0.0,
        lowStockCount: Int = 0
    ) {
        self.depotId = depotId
        self.name = name
        self.code = code
        self.location = location
        self.defaultDepot = defaultDepot
        self.displayOrder = displayOrder
        self.productCount = productCount
        self.totalStock = roundQty(totalStock)
        self.lowStockCount = lowStockCount
    }

    enum CodingKeys: String, CodingKey {
        case depotId, id, name, code, location, defaultDepot, displayOrder
        case productCount, totalStock, lowStockCount
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        depotId = c.decodeNonBlankString(forKey: .depotId) ?? c.decodeNonBlankString(forKey: .id) ?? ""
        name = c.decodeNonBlankString(forKey: .name) ?? "Main Depot"
        code = c.decodeNonBlankString(forKey: .code) ?? ""
        location = c.decodeNonBlankString(forKey: .location) ?? ""
        defaultDepot = c.decodeFlexibleBool(forKey: .defaultDepot, defaultValue: false)
        displayOrder = c.decodeFlexibleInt(forKey: .displayOrder, defaultValue: 0)
        productCount = c.decodeFlexibleInt(forKey: .productCount, defaultValue: 0)
        totalStock = c.decodeFlexibleDouble(forKey: .totalStock, defaultValue: 0.0)
        lowStockCount = c.decodeFlexibleInt(forKey: .lowStockCount, defaultValue: 0)
    }
}

struct Category: Decodable, Identifiable, Equatable, Hashable, Sendable {
    var id: String { categoryId }
    let categoryId: String
    let name: String
    let description: String
    let iconKey: String
    let accentColorHex: String
    let displayOrder: Int
    let productCount: Int
    let lowStockCount: Int
    let totalStock: Double

    init(
        categoryId: String,
        name: String,
        description: String = "",
        iconKey: String = "electrode",
        accentColorHex: String = "#0C831F",
        displayOrder: Int = 0,
        productCount: Int = 0,
        lowStockCount: Int = 0,
        totalStock: Double = 0.0
    ) {
        self.categoryId = categoryId
        self.name = name
        self.description = description
        self.iconKey = iconKey
        self.accentColorHex = accentColorHex
        self.displayOrder = displayOrder
        self.productCount = productCount
        self.lowStockCount = lowStockCount
        self.totalStock = roundQty(totalStock)
    }

    enum CodingKeys: String, CodingKey {
        case categoryId, id, name, description, iconKey, accentColorHex, accentColor
        case displayOrder, productCount, lowStockCount, totalStock, totalUnits
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        categoryId = c.decodeNonBlankString(forKey: .categoryId) ?? c.decodeNonBlankString(forKey: .id) ?? ""
        name = c.decodeNonBlankString(forKey: .name) ?? "General"
        description = c.decodeNonBlankString(forKey: .description) ?? ""
        iconKey = c.decodeNonBlankString(forKey: .iconKey) ?? "electrode"
        accentColorHex = c.decodeNonBlankString(forKey: .accentColorHex)
            ?? c.decodeNonBlankString(forKey: .accentColor)
            ?? "#0C831F"
        displayOrder = c.decodeFlexibleInt(forKey: .displayOrder, defaultValue: 0)
        productCount = c.decodeFlexibleInt(forKey: .productCount, defaultValue: 0)
        lowStockCount = c.decodeFlexibleInt(forKey: .lowStockCount, defaultValue: 0)
        let fallbackUnits = c.decodeFlexibleDouble(forKey: .totalUnits, defaultValue: 0.0)
        totalStock = c.decodeFlexibleDouble(forKey: .totalStock, defaultValue: fallbackUnits)
    }
}

struct Product: Decodable, Identifiable, Equatable, Hashable, Sendable {
    var id: String { productId }
    let productId: String
    let categoryId: String
    let categoryName: String
    let name: String
    let sku: String?
    let brand: String?
    let sizeSpec: String?
    let unit: String
    let stockQuantity: Double
    let totalGlobalStock: Double
    let minStockAlert: Double
    let lowStock: Bool
    let hasImage: Bool
    let imageUrl: String?
    let depotId: String?
    let depotName: String?
    let updatedAt: Int64

    var isOutOfStock: Bool { stockQuantity <= 0.0 }
    var isLowStock: Bool { lowStock || stockQuantity <= minStockAlert }

    init(
        productId: String,
        categoryId: String,
        categoryName: String = "",
        name: String,
        sku: String? = nil,
        brand: String? = nil,
        sizeSpec: String? = nil,
        unit: String = "Boxes",
        stockQuantity: Double = 0.0,
        totalGlobalStock: Double? = nil,
        minStockAlert: Double = 10.0,
        lowStock: Bool? = nil,
        hasImage: Bool = false,
        imageUrl: String? = nil,
        depotId: String? = nil,
        depotName: String? = nil,
        updatedAt: Int64 = 0
    ) {
        self.productId = productId
        self.categoryId = categoryId
        self.categoryName = categoryName
        self.name = name
        self.sku = sku
        self.brand = brand
        self.sizeSpec = sizeSpec
        self.unit = unit
        self.stockQuantity = roundQty(stockQuantity)
        self.totalGlobalStock = roundQty(totalGlobalStock ?? stockQuantity)
        self.minStockAlert = roundQty(minStockAlert)
        self.lowStock = lowStock ?? (stockQuantity <= minStockAlert)
        self.hasImage = hasImage
        self.imageUrl = imageUrl
        self.depotId = depotId
        self.depotName = depotName
        self.updatedAt = updatedAt
    }

    enum CodingKeys: String, CodingKey {
        case productId, id, categoryId, categoryName, name, sku, brand, sizeSpec, unit
        case stockQuantity, currentStock, totalGlobalStock, minStockAlert, lowStockThreshold
        case lowStock, hasImage, imageUrl, depotId, depotName, updatedAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        productId = c.decodeNonBlankString(forKey: .productId) ?? c.decodeNonBlankString(forKey: .id) ?? ""
        categoryId = c.decodeNonBlankString(forKey: .categoryId) ?? ""
        categoryName = c.decodeNonBlankString(forKey: .categoryName) ?? ""
        name = c.decodeNonBlankString(forKey: .name) ?? "Welding Product"
        sku = c.decodeNonBlankString(forKey: .sku)
        brand = c.decodeNonBlankString(forKey: .brand)
        sizeSpec = c.decodeNonBlankString(forKey: .sizeSpec)
        unit = c.decodeNonBlankString(forKey: .unit) ?? "Boxes"

        let fallbackStock = c.decodeFlexibleDouble(forKey: .currentStock, defaultValue: 0.0)
        let resolvedStock = c.decodeFlexibleDouble(forKey: .stockQuantity, defaultValue: fallbackStock)
        stockQuantity = resolvedStock
        totalGlobalStock = c.decodeFlexibleDouble(forKey: .totalGlobalStock, defaultValue: resolvedStock)

        let fallbackMin = c.decodeFlexibleDouble(forKey: .lowStockThreshold, defaultValue: 10.0)
        let resolvedMin = c.decodeFlexibleDouble(forKey: .minStockAlert, defaultValue: fallbackMin)
        minStockAlert = resolvedMin
        lowStock = c.decodeFlexibleBool(forKey: .lowStock, defaultValue: resolvedStock <= resolvedMin)
        hasImage = c.decodeFlexibleBool(forKey: .hasImage, defaultValue: false)
        imageUrl = c.decodeNonBlankString(forKey: .imageUrl)
        depotId = c.decodeNonBlankString(forKey: .depotId)
        depotName = c.decodeNonBlankString(forKey: .depotName)
        updatedAt = c.decodeTimestampMs(forKey: .updatedAt, defaultValue: 0).ms
    }
}

struct CartItem: Identifiable, Equatable, Sendable {
    var id: String { product.productId }
    var product: Product
    var quantity: Double
}

struct PendingCartSwitch: Equatable, Sendable {
    let product: Product
    let targetMode: CartMode
    let quantity: Double
}

struct TransactionLineItem: Decodable, Identifiable, Equatable, Sendable {
    var id: String { itemId ?? productId }
    let itemId: String?
    let productId: String
    let productName: String
    let categoryName: String?
    let sku: String?
    let unit: String
    let quantity: Double
    let stockBefore: Double
    let stockAfter: Double

    init(
        itemId: String? = nil,
        productId: String,
        productName: String,
        categoryName: String? = nil,
        sku: String? = nil,
        unit: String = "Boxes",
        quantity: Double,
        stockBefore: Double,
        stockAfter: Double
    ) {
        self.itemId = itemId
        self.productId = productId
        self.productName = productName
        self.categoryName = categoryName
        self.sku = sku
        self.unit = unit
        self.quantity = roundQty(quantity)
        self.stockBefore = roundQty(stockBefore)
        self.stockAfter = roundQty(stockAfter)
    }

    enum CodingKeys: String, CodingKey {
        case itemId, productId, productName, categoryName, sku, unit, quantity, stockBefore, stockAfter
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        itemId = c.decodeNonBlankString(forKey: .itemId)
        productId = c.decodeNonBlankString(forKey: .productId) ?? ""
        productName = c.decodeNonBlankString(forKey: .productName) ?? "Item"
        categoryName = c.decodeNonBlankString(forKey: .categoryName)
        sku = c.decodeNonBlankString(forKey: .sku)
        unit = c.decodeNonBlankString(forKey: .unit) ?? "Boxes"
        quantity = c.decodeFlexibleDouble(forKey: .quantity, defaultValue: 0.0)
        stockBefore = c.decodeFlexibleDouble(forKey: .stockBefore, defaultValue: 0.0)
        stockAfter = c.decodeFlexibleDouble(forKey: .stockAfter, defaultValue: 0.0)
    }
}

struct TransactionRecord: Decodable, Identifiable, Equatable, Sendable {
    var id: String { txnId.isEmpty ? txnCode : txnId }
    let txnId: String
    let txnCode: String
    let txnType: CartMode
    let billNumber: String
    let challanNumber: String
    let comment: String?
    let depotId: String?
    let depotName: String?
    let totalItems: Int
    let totalUnits: Double
    let createdByUid: String?
    let createdByUsername: String
    let createdAt: Int64
    let createdAtText: String?
    let items: [TransactionLineItem]

    init(
        txnId: String,
        txnCode: String,
        txnType: CartMode,
        billNumber: String,
        challanNumber: String,
        comment: String? = nil,
        depotId: String? = nil,
        depotName: String? = nil,
        totalItems: Int,
        totalUnits: Double,
        createdByUid: String? = nil,
        createdByUsername: String,
        createdAt: Int64,
        createdAtText: String? = nil,
        items: [TransactionLineItem] = []
    ) {
        self.txnId = txnId
        self.txnCode = txnCode
        self.txnType = txnType
        self.billNumber = billNumber
        self.challanNumber = challanNumber
        self.comment = comment
        self.depotId = depotId
        self.depotName = depotName
        self.totalItems = totalItems
        self.totalUnits = roundQty(totalUnits)
        self.createdByUid = createdByUid
        self.createdByUsername = createdByUsername
        self.createdAt = createdAt
        self.createdAtText = createdAtText
        self.items = items
    }

    enum CodingKeys: String, CodingKey {
        case txnId, id, transactionCode, txnCode, txnType, actionType
        case billNumber, challanNumber, comment, commentText
        case depotId, depotName, totalItems, totalUnits, totalQuantity
        case createdByUid, createdByUsername, createdAt, items
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let resolvedId = c.decodeNonBlankString(forKey: .txnId) ?? c.decodeNonBlankString(forKey: .id) ?? ""
        txnId = resolvedId
        txnCode = c.decodeNonBlankString(forKey: .transactionCode)
            ?? c.decodeNonBlankString(forKey: .txnCode)
            ?? resolvedId
        let rawType = c.decodeNonBlankString(forKey: .txnType) ?? c.decodeNonBlankString(forKey: .actionType)
        txnType = CartMode.fromApi(rawType)
        billNumber = c.decodeNonBlankString(forKey: .billNumber) ?? ""
        challanNumber = c.decodeNonBlankString(forKey: .challanNumber) ?? ""
        comment = c.decodeNonBlankString(forKey: .comment) ?? c.decodeNonBlankString(forKey: .commentText)
        depotId = c.decodeNonBlankString(forKey: .depotId)
        depotName = c.decodeNonBlankString(forKey: .depotName)
        let decodedItems = (try? c.decodeIfPresent([TransactionLineItem].self, forKey: .items)) ?? []
        items = decodedItems
        totalItems = c.decodeFlexibleInt(forKey: .totalItems, defaultValue: decodedItems.count)
        let sumUnits = roundQty(decodedItems.reduce(0.0) { $0 + $1.quantity })
        let fallbackUnits = c.decodeFlexibleDouble(forKey: .totalQuantity, defaultValue: sumUnits)
        totalUnits = c.decodeFlexibleDouble(forKey: .totalUnits, defaultValue: fallbackUnits)
        createdByUid = c.decodeNonBlankString(forKey: .createdByUid)
        createdByUsername = c.decodeNonBlankString(forKey: .createdByUsername) ?? "operator"
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000.0)
        let parsedTime = c.decodeTimestampMs(forKey: .createdAt, defaultValue: nowMs)
        createdAt = parsedTime.ms
        createdAtText = parsedTime.rawText
    }
}

// MARK: - API Errors (including 409 INSUFFICIENT_STOCK)

struct WeldApiError: Error, LocalizedError, Equatable, Sendable {
    let statusCode: Int
    let errorCode: String?
    let message: String
    let productId: String?
    let productName: String?
    let requestedQty: Double?
    let availableQty: Double?

    var isInsufficientStock: Bool {
        statusCode == 409 && (
            errorCode == "INSUFFICIENT_STOCK" ||
            message.localizedCaseInsensitiveContains("Insufficient")
        )
    }

    var isUnauthorized: Bool {
        statusCode == 401
    }

    var errorDescription: String? {
        if isInsufficientStock, let name = productName, let req = requestedQty, let avail = availableQty {
            return "Insufficient stock for \(name): requested \(formatQty(req)), available \(formatQty(avail))"
        }
        return message
    }

    init(
        statusCode: Int,
        errorCode: String? = nil,
        message: String,
        productId: String? = nil,
        productName: String? = nil,
        requestedQty: Double? = nil,
        availableQty: Double? = nil
    ) {
        self.statusCode = statusCode
        self.errorCode = errorCode
        self.message = message
        self.productId = productId
        self.productName = productName
        self.requestedQty = requestedQty
        self.availableQty = availableQty
    }

    private struct ErrorDetailsDTO: Decodable {
        let code: String?
        let productId: String?
        let productName: String?
        let requestedQty: Double?
        let availableQty: Double?

        enum CodingKeys: String, CodingKey {
            case code, productId, productName, requestedQty, availableQty
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            code = c.decodeNonBlankString(forKey: .code)
            productId = c.decodeNonBlankString(forKey: .productId)
            productName = c.decodeNonBlankString(forKey: .productName)
            requestedQty = c.decodeFlexibleDoubleIfPresent(forKey: .requestedQty)
            availableQty = c.decodeFlexibleDoubleIfPresent(forKey: .availableQty)
        }
    }

    private struct ErrorBodyDTO: Decodable {
        let code: String?
        let message: String?
        let details: ErrorDetailsDTO?
        let data: ErrorDetailsDTO?

        enum CodingKeys: String, CodingKey {
            case code, message, details, data
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            code = c.decodeNonBlankString(forKey: .code)
            message = c.decodeNonBlankString(forKey: .message)
            details = try? c.decodeIfPresent(ErrorDetailsDTO.self, forKey: .details)
            data = try? c.decodeIfPresent(ErrorDetailsDTO.self, forKey: .data)
        }
    }

    static func parse(statusCode: Int, data: Data) -> WeldApiError {
        if let decoded = try? JSONDecoder().decode(ErrorBodyDTO.self, from: data) {
            let details = decoded.details ?? decoded.data
            let code = decoded.code ?? details?.code
            let msg = decoded.message ?? "Request failed with HTTP \(statusCode)"
            return WeldApiError(
                statusCode: statusCode,
                errorCode: code,
                message: msg,
                productId: details?.productId,
                productName: details?.productName,
                requestedQty: details?.requestedQty,
                availableQty: details?.availableQty
            )
        }
        let rawText = String(data: data, encoding: .utf8)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let fallbackMessage = rawText.isEmpty ? "HTTP \(statusCode) error" : "HTTP \(statusCode): \(rawText)"
        return WeldApiError(statusCode: statusCode, message: fallbackMessage)
    }
}
