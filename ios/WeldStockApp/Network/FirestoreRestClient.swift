import Foundation

enum FirestoreField: Equatable, Sendable {
    case null
    case bool(Bool)
    case int(Int64)
    case double(Double)
    case string(String)
    case array([FirestoreField])
    case map([String: FirestoreField])

    static func optionalString(_ raw: String?) -> FirestoreField {
        if let raw, !raw.isEmpty {
            return .string(raw)
        }
        return .null
    }

    func toJsonObject() -> [String: Any] {
        switch self {
        case .null:
            return ["nullValue": NSNull()]
        case .bool(let b):
            return ["booleanValue": b]
        case .int(let i):
            return ["integerValue": String(i)]
        case .double(let d):
            return ["doubleValue": d]
        case .string(let s):
            return ["stringValue": s]
        case .array(let items):
            return ["arrayValue": ["values": items.map { $0.toJsonObject() }]]
        case .map(let fields):
            return ["mapValue": ["fields": Self.encodeFields(fields)]]
        }
    }

    static func encodeFields(_ dict: [String: FirestoreField]) -> [String: Any] {
        var out: [String: Any] = [:]
        out.reserveCapacity(dict.count)
        for (k, v) in dict {
            out[k] = v.toJsonObject()
        }
        return out
    }
}

struct FirestoreDoc: Sendable {
    let name: String
    let docId: String
    let fields: [String: FirestoreValue]
    let updateTime: String?
}

enum FirestoreValue: Equatable, Sendable {
    case null
    case bool(Bool)
    case int(Int64)
    case double(Double)
    case string(String)
    case array([FirestoreValue])
    case map([String: FirestoreValue])

    var stringValue: String? {
        if case .string(let s) = self { return s }
        return nil
    }

    var nonBlankString: String? {
        if case .string(let s) = self {
            let trimmed = s.trimmingCharacters(in: .whitespacesAndNewlines)
            return trimmed.isEmpty ? nil : trimmed
        }
        return nil
    }

    var boolValue: Bool? {
        if case .bool(let b) = self { return b }
        return nil
    }

    var intValue: Int? {
        switch self {
        case .int(let i): return Int(i)
        case .double(let d): return Int(d)
        case .string(let s): return Int(s)
        default: return nil
        }
    }

    var int64Value: Int64? {
        switch self {
        case .int(let i): return i
        case .double(let d): return Int64(d)
        case .string(let s): return Int64(s)
        default: return nil
        }
    }

    var arrayValue: [FirestoreValue]? {
        if case .array(let a) = self { return a }
        return nil
    }

    var mapValue: [String: FirestoreValue]? {
        if case .map(let m) = self { return m }
        return nil
    }

    static func decode(from raw: [String: Any]?) -> FirestoreValue {
        guard let raw else { return .null }
        if raw["nullValue"] != nil { return .null }
        if let s = raw["stringValue"] as? String { return .string(s) }
        if let b = raw["booleanValue"] as? Bool { return .bool(b) }
        if let iv = raw["integerValue"] as? String, let parsed = Int64(iv) { return .int(parsed) }
        if let ivNum = raw["integerValue"] as? NSNumber { return .int(ivNum.int64Value) }
        if let dv = raw["doubleValue"] as? NSNumber { return .double(dv.doubleValue) }
        if let ts = raw["timestampValue"] as? String {
            let f = ISO8601DateFormatter()
            f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            let f2 = ISO8601DateFormatter()
            f2.formatOptions = [.withInternetDateTime]
            if let d = f.date(from: ts) ?? f2.date(from: ts) {
                return .int(Int64(d.timeIntervalSince1970 * 1000.0))
            }
            return .string(ts)
        }
        if let arrObj = raw["arrayValue"] as? [String: Any] {
            let vals = (arrObj["values"] as? [[String: Any]]) ?? []
            return .array(vals.map { decode(from: $0) })
        }
        if let mapObj = raw["mapValue"] as? [String: Any] {
            let rawFields = (mapObj["fields"] as? [String: [String: Any]]) ?? [:]
            var decoded: [String: FirestoreValue] = [:]
            for (k, v) in rawFields {
                decoded[k] = decode(from: v)
            }
            return .map(decoded)
        }
        return .null
    }

    static func decodeDocument(_ docObj: [String: Any]) -> FirestoreDoc {
        let fullName = docObj["name"] as? String ?? ""
        let docId = fullName.split(separator: "/").last.map(String.init) ?? ""
        let rawFields = (docObj["fields"] as? [String: [String: Any]]) ?? [:]
        var fields: [String: FirestoreValue] = [:]
        fields.reserveCapacity(rawFields.count)
        for (k, v) in rawFields {
            fields[k] = decode(from: v)
        }
        return FirestoreDoc(
            name: fullName,
            docId: docId,
            fields: fields,
            updateTime: docObj["updateTime"] as? String
        )
    }
}

final class FirestoreRestClient: @unchecked Sendable {
    static let defaultProjectId = "weldstock-pushp"
    static let defaultApiKey = "AIzaSyAqZlryptrBbHSv1beSLngh619gSIzTQDk"

    private let projectId: String
    private let apiKey: String
    private let session: URLSession
    private let lock = NSLock()

    private var _authToken: String?
    private var _refreshToken: String?
    private var _tokenExpiresAtMs: Int64 = 0
    private var _activeUserId: String?
    private var _activeUser: UserProfile?
    private var _onSessionUpdated: (@Sendable (UserProfile, String) -> Void)?

    private var identityBase: String { "https://identitytoolkit.googleapis.com/v1" }
    private var secureTokenBase: String { "https://securetoken.googleapis.com/v1" }
    private var firestoreRoot: String {
        "https://firestore.googleapis.com/v1/projects/\(projectId)/databases/(default)/documents"
    }

    init(
        projectId: String = FirestoreRestClient.defaultProjectId,
        apiKey: String = FirestoreRestClient.defaultApiKey,
        session: URLSession? = nil
    ) {
        self.projectId = projectId
        self.apiKey = apiKey
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.default
            config.timeoutIntervalForRequest = 30
            config.timeoutIntervalForResource = 60
            self.session = URLSession(configuration: config)
        }
    }

    var authToken: String? {
        get { lock.lock(); defer { lock.unlock() }; return _authToken }
        set { lock.lock(); _authToken = newValue; lock.unlock() }
    }

    var activeUserId: String? {
        get { lock.lock(); defer { lock.unlock() }; return _activeUserId }
        set { lock.lock(); _activeUserId = newValue; lock.unlock() }
    }

    var onSessionUpdated: (@Sendable (UserProfile, String) -> Void)? {
        get { lock.lock(); defer { lock.unlock() }; return _onSessionUpdated }
        set { lock.lock(); _onSessionUpdated = newValue; lock.unlock() }
    }

    func restoreSession(user: UserProfile, token: String) {
        lock.lock()
        _authToken = token
        _refreshToken = user.refreshToken
        _tokenExpiresAtMs = user.tokenExpiresAtMs
        _activeUserId = user.uid
        _activeUser = user
        lock.unlock()
    }

    func clearAuth() {
        lock.lock()
        _authToken = nil
        _refreshToken = nil
        _tokenExpiresAtMs = 0
        _activeUserId = nil
        _activeUser = nil
        lock.unlock()
    }

    static func usernameToEmail(_ raw: String) -> String {
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !clean.isEmpty else { return "" }
        return clean.contains("@") ? clean : "\(clean)@weldstock.app"
    }

    static func emailToUsername(_ raw: String) -> String {
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if let idx = clean.firstIndex(of: "@") {
            return String(clean[..<idx])
        }
        return clean
    }

    // MARK: - Health

    func checkHealth() async -> HealthStatus? {
        let started = Date()
        do {
            let data = try await httpRaw(urlStr: "\(firestoreRoot)/system/status", method: "GET", body: nil, bearer: nil)
            let latencyMs = max(1, Int(Date().timeIntervalSince(started) * 1000.0))
            guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return nil
            }
            let doc = FirestoreValue.decodeDocument(json)
            let f = doc.fields
            return HealthStatus(
                status: f["status"]?.nonBlankString ?? "UP",
                service: "firebase-\(projectId)",
                hosting: "Firebase Spark (Google Cloud)",
                runtime: "Cloud Firestore Native + Firebase Auth",
                database: f["database"]?.nonBlankString ?? "Cloud Firestore (Spark)",
                dbConnected: true,
                depotsCount: f["depotsCount"]?.intValue ?? 3,
                categoriesCount: f["categoriesCount"]?.intValue ?? 6,
                productsCount: f["productsCount"]?.intValue ?? 19,
                transactionsCount: f["transactionsCount"]?.intValue ?? 0,
                latencyMs: latencyMs,
                url: "firebase://\(projectId)",
                isOnline: true,
                message: "Firebase Spark connected",
                timestamp: f["updatedAt"]?.int64Value ?? Int64(Date().timeIntervalSince1970 * 1000.0)
            )
        } catch {
            return nil
        }
    }

    // MARK: - Auth

    func login(username: String, password: String) async throws -> AuthResult {
        let email = Self.usernameToEmail(username)
        guard !email.isEmpty, !password.isEmpty else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Username and password are required")
        }
        let body = try JSONSerialization.data(withJSONObject: [
            "email": email,
            "password": password,
            "returnSecureToken": true
        ])
        let data: Data
        do {
            data = try await httpRaw(
                urlStr: "\(identityBase)/accounts:signInWithPassword?key=\(apiKey)",
                method: "POST",
                body: body,
                bearer: nil
            )
        } catch let apiErr as WeldApiError {
            throw mapAuthError(apiErr)
        }

        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let uid = root["localId"] as? String,
              let idToken = root["idToken"] as? String else {
            throw WeldApiError(statusCode: 401, errorCode: "AUTH_ERROR", message: "Invalid Firebase Auth response")
        }

        let rToken = (root["refreshToken"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let expSec = (root["expiresIn"] as? String).flatMap(Int64.init) ?? 3600
        let expMs = nowMs() + expSec * 1000

        storeTokens(idToken: idToken, refreshToken: rToken, expMs: expMs, uid: uid)

        let displayName = (root["displayName"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            ?? Self.emailToUsername(email)
        let profile = try await fetchOrCreateUserProfile(
            uid: uid,
            email: email,
            fallbackName: displayName,
            idToken: idToken,
            refreshToken: rToken,
            expMs: expMs
        )
        lock.lock()
        _activeUser = profile
        lock.unlock()
        return AuthResult(token: idToken, expiresInSeconds: expSec, user: profile)
    }

    func register(
        fullName: String,
        businessName: String?,
        username: String,
        password: String
    ) async throws -> AuthResult {
        let cleanUser = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let validRange = cleanUser.range(of: "^[a-z0-9_.-]{3,32}$", options: .regularExpression)
        guard validRange != nil else {
            throw WeldApiError(
                statusCode: 400,
                errorCode: "VALIDATION_ERROR",
                message: "Username must be 3-32 characters (letters, numbers, ., _, -)"
            )
        }
        let cleanName = fullName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Full name is required")
        }
        guard password.count >= 6 else {
            throw WeldApiError(statusCode: 400, errorCode: "WEAK_PASSWORD", message: "Password must be at least 6 characters")
        }

        let email = Self.usernameToEmail(cleanUser)
        let body = try JSONSerialization.data(withJSONObject: [
            "email": email,
            "password": password,
            "displayName": cleanName,
            "returnSecureToken": true
        ])
        let data: Data
        do {
            data = try await httpRaw(
                urlStr: "\(identityBase)/accounts:signUp?key=\(apiKey)",
                method: "POST",
                body: body,
                bearer: nil
            )
        } catch let apiErr as WeldApiError {
            throw mapAuthError(apiErr)
        }

        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let uid = root["localId"] as? String,
              let idToken = root["idToken"] as? String else {
            throw WeldApiError(statusCode: 500, errorCode: "AUTH_ERROR", message: "Invalid signup response")
        }

        let rToken = (root["refreshToken"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let expSec = (root["expiresIn"] as? String).flatMap(Int64.init) ?? 3600
        let expMs = nowMs() + expSec * 1000
        storeTokens(idToken: idToken, refreshToken: rToken, expMs: expMs, uid: uid)

        let now = nowMs()
        let biz = businessName?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanBiz = (biz?.isEmpty == false) ? biz : nil
        _ = try await patchDoc(
            relativePath: "users/\(uid)",
            fields: [
                "uid": .string(uid),
                "username": .string(cleanUser),
                "email": .string(email),
                "fullName": .string(cleanName),
                "businessName": .optionalString(cleanBiz),
                "role": .string("ROLE_OPERATOR"),
                "active": .bool(true),
                "createdAt": .int(now),
                "updatedAt": .int(now)
            ],
            token: idToken
        )

        let profile = UserProfile(
            uid: uid,
            username: cleanUser,
            fullName: cleanName,
            businessName: cleanBiz,
            role: "ROLE_OPERATOR",
            refreshToken: rToken,
            tokenExpiresAtMs: expMs
        )
        lock.lock()
        _activeUser = profile
        lock.unlock()
        return AuthResult(token: idToken, expiresInSeconds: expSec, user: profile)
    }

    func fetchMe() async throws -> UserProfile {
        guard let uid = activeUserId else {
            throw WeldApiError(statusCode: 401, errorCode: "UNAUTHORIZED", message: "Session expired")
        }
        let token = try await ensureFreshToken()
        guard let doc = try await getDocOrNull(relativePath: "users/\(uid)", token: token) else {
            throw WeldApiError(statusCode: 401, errorCode: "UNAUTHORIZED", message: "User profile not found")
        }
        let snap = currentSessionTokens()
        let profile = mapUserProfile(doc.fields, uid: uid, refreshToken: snap.refreshToken, expMs: snap.expMs)
        lock.lock()
        _activeUser = profile
        lock.unlock()
        return profile
    }

    // MARK: - Depots & Categories

    func fetchDepots() async throws -> [Depot] {
        let token = try await ensureFreshToken()
        let depotDocs = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let prodDocs = try await listCollection("products", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let invDocs = try await listCollection("depot_inventory", token: token)

        var invMap: [String: Int] = [:]
        invMap.reserveCapacity(invDocs.count)
        for inv in invDocs {
            if let dId = inv.fields["depotId"]?.stringValue,
               let pId = inv.fields["productId"]?.stringValue {
                invMap["\(dId)::\(pId)"] = inv.fields["stockQuantity"]?.intValue ?? 0
            }
        }

        return depotDocs.map { doc in
            let dId = doc.fields["depotId"]?.nonBlankString ?? doc.docId
            var totalStock = 0
            var lowCount = 0
            for p in prodDocs {
                let pId = p.fields["productId"]?.nonBlankString ?? p.docId
                let stock = invMap["\(dId)::\(pId)"] ?? 0
                let minAlert = p.fields["minStockAlert"]?.intValue ?? 10
                totalStock += stock
                if stock <= minAlert { lowCount += 1 }
            }
            return Depot(
                depotId: dId,
                name: doc.fields["name"]?.nonBlankString ?? "Main Depot",
                code: doc.fields["code"]?.stringValue ?? "",
                location: doc.fields["location"]?.stringValue ?? "",
                defaultDepot: doc.fields["defaultDepot"]?.boolValue ?? false,
                displayOrder: doc.fields["displayOrder"]?.intValue ?? 0,
                productCount: prodDocs.count,
                totalStock: totalStock,
                lowStockCount: lowCount
            )
        }.sorted { lhs, rhs in
            if lhs.displayOrder != rhs.displayOrder {
                return lhs.displayOrder < rhs.displayOrder
            }
            return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
        }
    }

    func createDepot(name: String, code: String?, location: String?) async throws -> Depot {
        let token = try await ensureFreshToken()
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Depot name is required")
        }
        let existing = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let fallbackCode = String(
            cleanName.uppercased().filter { $0.isLetter || $0.isNumber }.prefix(4)
        ) + "-0\(existing.count + 1)"
        let cleanCode = (code?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap {
            $0.isEmpty ? nil : $0.uppercased()
        } ?? fallbackCode

        if existing.contains(where: { $0.fields["code"]?.stringValue?.caseInsensitiveCompare(cleanCode) == .orderedSame }) {
            throw WeldApiError(statusCode: 409, errorCode: "DEPOT_CODE_EXISTS", message: "Depot code '\(cleanCode)' already exists")
        }

        let now = nowMs()
        let depotId = "depot_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
        let cleanLoc = location?.trimmingCharacters(in: .whitespacesAndNewlines)
        let resolvedLoc = (cleanLoc?.isEmpty == false) ? cleanLoc! : "Maharashtra Industrial Hub"
        let order = existing.count + 1

        let activeProds = try await listCollection("products", token: token)
            .filter { $0.fields["active"]?.boolValue != false }

        var writes: [[String: Any]] = []
        writes.append(buildUpdateWrite(
            relativePath: "depots/\(depotId)",
            fields: [
                "depotId": .string(depotId),
                "name": .string(cleanName),
                "code": .string(cleanCode),
                "location": .string(resolvedLoc),
                "defaultDepot": .bool(false),
                "displayOrder": .int(Int64(order)),
                "active": .bool(true),
                "createdBy": .string(activeUserId ?? "admin"),
                "createdAt": .int(now),
                "updatedAt": .int(now)
            ]
        ))

        for p in activeProds {
            let pId = p.fields["productId"]?.nonBlankString ?? p.docId
            let invId = "\(depotId)__\(pId)"
            let minAlert = p.fields["minStockAlert"]?.intValue ?? 10
            writes.append(buildUpdateWrite(
                relativePath: "depot_inventory/\(invId)",
                fields: [
                    "inventoryId": .string(invId),
                    "depotId": .string(depotId),
                    "productId": .string(pId),
                    "stockQuantity": .int(0),
                    "minStockAlert": .int(Int64(minAlert)),
                    "updatedAt": .int(now)
                ]
            ))
        }

        try await commitWrites(writes, token: token)
        await updateSystemStatusCounts(depotsDelta: 1, token: token)

        return Depot(
            depotId: depotId,
            name: cleanName,
            code: cleanCode,
            location: resolvedLoc,
            defaultDepot: false,
            displayOrder: order,
            productCount: activeProds.count,
            totalStock: 0,
            lowStockCount: activeProds.count
        )
    }

    func fetchCategories(query: String? = nil, depotId: String? = nil) async throws -> [Category] {
        let token = try await ensureFreshToken()
        let cats = try await listCollection("categories", token: token)
        let prods = try await listCollection("products", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let depots = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let resolvedDepotId = resolveDepotId(requested: depotId, depots: depots)
        let invMap = try await loadDepotStockMap(depotId: resolvedDepotId, token: token)

        var stats: [String: (count: Int, units: Int, low: Int)] = [:]
        for p in prods {
            let pId = p.fields["productId"]?.nonBlankString ?? p.docId
            guard let catId = p.fields["categoryId"]?.stringValue else { continue }
            let stock = invMap[pId] ?? 0
            let minAlert = p.fields["minStockAlert"]?.intValue ?? 10
            let prev = stats[catId] ?? (0, 0, 0)
            stats[catId] = (prev.count + 1, prev.units + stock, prev.low + (stock <= minAlert ? 1 : 0))
        }

        let q = query?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filterQ = (q?.isEmpty == false) ? q : nil

        return cats.map { doc in
            let cId = doc.fields["categoryId"]?.nonBlankString ?? doc.docId
            let st = stats[cId] ?? (0, 0, 0)
            return Category(
                categoryId: cId,
                name: doc.fields["name"]?.nonBlankString ?? "General",
                description: doc.fields["description"]?.stringValue ?? "",
                iconKey: doc.fields["iconKey"]?.nonBlankString ?? "electrode",
                accentColorHex: doc.fields["accentColorHex"]?.nonBlankString ?? "#0C831F",
                displayOrder: doc.fields["displayOrder"]?.intValue ?? 0,
                productCount: st.count,
                lowStockCount: st.low,
                totalStock: st.units
            )
        }.filter { cat in
            guard let filterQ else { return true }
            return cat.name.lowercased().contains(filterQ) || cat.description.lowercased().contains(filterQ)
        }.sorted { lhs, rhs in
            if lhs.displayOrder != rhs.displayOrder {
                return lhs.displayOrder < rhs.displayOrder
            }
            return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
        }
    }

    private func ensureCategory(name: String, token: String) async throws -> Category {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Category name must be at least 2 characters")
        }
        let existing = try await listCollection("categories", token: token)
        if let found = existing.first(where: { $0.fields["name"]?.stringValue?.caseInsensitiveCompare(cleanName) == .orderedSame }) {
            return Category(
                categoryId: found.fields["categoryId"]?.nonBlankString ?? found.docId,
                name: found.fields["name"]?.nonBlankString ?? cleanName,
                description: found.fields["description"]?.stringValue ?? "",
                iconKey: found.fields["iconKey"]?.nonBlankString ?? "electrode",
                accentColorHex: found.fields["accentColorHex"]?.nonBlankString ?? "#0C831F",
                displayOrder: found.fields["displayOrder"]?.intValue ?? 0
            )
        }
        let now = nowMs()
        let catId = "cat_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
        let order = existing.count + 1
        _ = try await patchDoc(
            relativePath: "categories/\(catId)",
            fields: [
                "categoryId": .string(catId),
                "name": .string(cleanName),
                "description": .string(""),
                "iconKey": .string("electrode"),
                "accentColorHex": .string("#0C831F"),
                "displayOrder": .int(Int64(order)),
                "createdBy": .string(activeUserId ?? "system"),
                "createdAt": .int(now),
                "updatedAt": .int(now)
            ],
            token: token
        )
        return Category(categoryId: catId, name: cleanName, displayOrder: order)
    }

    // MARK: - Products

    func fetchProducts(
        categoryId: String? = nil,
        query: String? = nil,
        lowStockOnly: Bool = false,
        depotId: String? = nil
    ) async throws -> [Product] {
        let token = try await ensureFreshToken()
        let depots = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let resolvedDepotId = resolveDepotId(requested: depotId, depots: depots)
        let resolvedDepotName = depots.first(where: {
            ($0.fields["depotId"]?.nonBlankString ?? $0.docId) == resolvedDepotId
        })?.fields["name"]?.nonBlankString ?? "Thane Main Depot"

        let invMap = try await loadDepotStockMap(depotId: resolvedDepotId, token: token)
        let q = query?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filterQ = (q?.isEmpty == false) ? q : nil

        return try await listCollection("products", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
            .map { mapProduct($0, invMap: invMap, depotId: resolvedDepotId, depotName: resolvedDepotName) }
            .filter { prod in
                let catMatch = (categoryId?.isEmpty != false) || prod.categoryId == categoryId
                let lowMatch = !lowStockOnly || prod.isLowStock
                let searchMatch: Bool
                if let filterQ {
                    searchMatch = [prod.name, prod.sku, prod.brand, prod.sizeSpec, prod.categoryName]
                        .compactMap { $0 }
                        .contains { $0.lowercased().contains(filterQ) }
                } else {
                    searchMatch = true
                }
                return catMatch && lowMatch && searchMatch
            }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    func createProduct(
        categoryId: String?,
        newCategoryName: String?,
        name: String,
        brand: String? = nil,
        sizeSpec: String? = nil,
        sku: String? = nil,
        unit: String = "Boxes",
        openingStock: Int = 0,
        minStockAlert: Int = 10,
        depotId: String? = nil,
        imageData: Data? = nil,
        imageContentType: String = "image/jpeg"
    ) async throws -> Product {
        let token = try await ensureFreshToken()
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Product name must be at least 2 characters")
        }

        let resolvedCat: Category
        if let newCat = newCategoryName?.trimmingCharacters(in: .whitespacesAndNewlines), !newCat.isEmpty {
            resolvedCat = try await ensureCategory(name: newCat, token: token)
        } else {
            guard let cid = categoryId?.trimmingCharacters(in: .whitespacesAndNewlines), !cid.isEmpty else {
                throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Category is required")
            }
            guard let cDoc = try await getDocOrNull(relativePath: "categories/\(cid)", token: token) else {
                throw WeldApiError(statusCode: 404, errorCode: "CATEGORY_NOT_FOUND", message: "Selected category was not found")
            }
            resolvedCat = Category(categoryId: cid, name: cDoc.fields["name"]?.nonBlankString ?? "Category")
        }

        let now = nowMs()
        let prodId = "prod_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
        let cleanSku = sku?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
            ?? "WS-\(String(now, radix: 36).uppercased().suffix(6))"
        let skuLower = cleanSku.lowercased()

        let activeProds = try await listCollection("products", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        if activeProds.contains(where: {
            $0.fields["skuLower"]?.stringValue == skuLower ||
            $0.fields["sku"]?.stringValue?.caseInsensitiveCompare(cleanSku) == .orderedSame
        }) {
            throw WeldApiError(statusCode: 409, errorCode: "SKU_EXISTS", message: "SKU '\(cleanSku)' already exists")
        }

        let depots = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let resolvedDepotId = resolveDepotId(requested: depotId, depots: depots)
        let resolvedDepotName = depots.first(where: {
            ($0.fields["depotId"]?.nonBlankString ?? $0.docId) == resolvedDepotId
        })?.fields["name"]?.nonBlankString ?? "Thane Main Depot"

        let opening = max(0, openingStock)
        let alert = max(0, minStockAlert)
        let hasImg = (imageData?.isEmpty == false)
        let cleanUnit = unit.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Boxes" : unit.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanBrand = brand?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
        let cleanSpec = sizeSpec?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }

        var writes: [[String: Any]] = []
        writes.append(buildUpdateWrite(
            relativePath: "products/\(prodId)",
            fields: [
                "productId": .string(prodId),
                "categoryId": .string(resolvedCat.categoryId),
                "categoryName": .string(resolvedCat.name),
                "name": .string(cleanName),
                "sku": .string(cleanSku),
                "skuLower": .string(skuLower),
                "brand": .optionalString(cleanBrand),
                "sizeSpec": .optionalString(cleanSpec),
                "unit": .string(cleanUnit),
                "minStockAlert": .int(Int64(alert)),
                "totalGlobalStock": .int(Int64(opening)),
                "hasImage": .bool(hasImg),
                "active": .bool(true),
                "createdBy": .string(activeUserId ?? "operator"),
                "createdAt": .int(now),
                "updatedAt": .int(now)
            ]
        ))

        for d in depots {
            let dId = d.fields["depotId"]?.nonBlankString ?? d.docId
            let invId = "\(dId)__\(prodId)"
            let qty = (dId == resolvedDepotId) ? opening : 0
            writes.append(buildUpdateWrite(
                relativePath: "depot_inventory/\(invId)",
                fields: [
                    "inventoryId": .string(invId),
                    "depotId": .string(dId),
                    "productId": .string(prodId),
                    "stockQuantity": .int(Int64(qty)),
                    "minStockAlert": .int(Int64(alert)),
                    "updatedAt": .int(now)
                ]
            ))
        }

        if hasImg, let imageData {
            let b64 = imageData.base64EncodedString()
            writes.append(buildUpdateWrite(
                relativePath: "product_images/\(prodId)",
                fields: [
                    "productId": .string(prodId),
                    "contentType": .string(imageContentType),
                    "imageBase64": .string(b64),
                    "sizeBytes": .int(Int64(b64.count)),
                    "updatedAt": .int(now)
                ]
            ))
        }

        if opening > 0, let resolvedDepotId {
            let txnId = "txn_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
            let actorName = currentActorUsername()
            writes.append(buildUpdateWrite(
                relativePath: "transactions/\(txnId)",
                fields: [
                    "txnId": .string(txnId),
                    "transactionCode": .string(generateTxnCode(prefix: "OPEN")),
                    "txnType": .string("ADD"),
                    "depotId": .string(resolvedDepotId),
                    "depotName": .string(resolvedDepotName),
                    "billNumber": .string("OPENING"),
                    "challanNumber": .string("INIT"),
                    "comment": .string("Initial opening stock"),
                    "totalItems": .int(1),
                    "totalUnits": .int(Int64(opening)),
                    "createdByUid": .string(activeUserId ?? "operator"),
                    "createdByUsername": .string(actorName),
                    "createdAt": .int(now),
                    "items": .array([
                        .map([
                            "productId": .string(prodId),
                            "productName": .string(cleanName),
                            "categoryName": .string(resolvedCat.name),
                            "sku": .string(cleanSku),
                            "unit": .string(cleanUnit),
                            "quantity": .int(Int64(opening)),
                            "stockBefore": .int(0),
                            "stockAfter": .int(Int64(opening))
                        ])
                    ])
                ]
            ))
        }

        try await commitWrites(writes, token: token)
        await updateSystemStatusCounts(productsDelta: 1, txnsDelta: opening > 0 ? 1 : 0, token: token)

        return Product(
            productId: prodId,
            categoryId: resolvedCat.categoryId,
            categoryName: resolvedCat.name,
            name: cleanName,
            sku: cleanSku,
            brand: cleanBrand,
            sizeSpec: cleanSpec,
            unit: cleanUnit,
            stockQuantity: opening,
            totalGlobalStock: opening,
            minStockAlert: alert,
            lowStock: opening <= alert,
            hasImage: hasImg,
            depotId: resolvedDepotId,
            depotName: resolvedDepotName,
            updatedAt: now
        )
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
        stockQuantity: Int? = nil,
        minStockAlert: Int = 10,
        imageData: Data? = nil,
        imageContentType: String = "image/jpeg",
        removeImage: Bool = false
    ) async throws -> Product {
        let token = try await ensureFreshToken()
        guard let prodDoc = try await getDocOrNull(relativePath: "products/\(productId)", token: token) else {
            throw WeldApiError(statusCode: 404, errorCode: "PRODUCT_NOT_FOUND", message: "Product not found")
        }

        let resolvedCat: Category
        if let newCat = newCategoryName?.trimmingCharacters(in: .whitespacesAndNewlines), !newCat.isEmpty {
            resolvedCat = try await ensureCategory(name: newCat, token: token)
        } else {
            let cid = categoryId?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
                ?? prodDoc.fields["categoryId"]?.stringValue ?? ""
            let cDoc = try await getDocOrNull(relativePath: "categories/\(cid)", token: token)
            resolvedCat = Category(
                categoryId: cid,
                name: cDoc?.fields["name"]?.nonBlankString ?? (prodDoc.fields["categoryName"]?.stringValue ?? "")
            )
        }

        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanSku = sku?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
            ?? (prodDoc.fields["sku"]?.nonBlankString ?? "SKU-\(productId)")
        let skuLower = cleanSku.lowercased()
        let cleanUnit = unit.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Boxes" : unit.trimmingCharacters(in: .whitespacesAndNewlines)
        let alert = max(0, minStockAlert)
        let cleanBrand = brand?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
        let cleanSpec = sizeSpec?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }
        let now = nowMs()

        let depots = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        let resolvedDepotId = resolveDepotId(requested: depotId, depots: depots)
        let resolvedDepotName = depots.first(where: {
            ($0.fields["depotId"]?.nonBlankString ?? $0.docId) == resolvedDepotId
        })?.fields["name"]?.nonBlankString ?? "Thane Main Depot"

        let existingGlobal = prodDoc.fields["totalGlobalStock"]?.intValue ?? 0
        var finalGlobal = existingGlobal
        var currentDepotStock = existingGlobal

        var writes: [[String: Any]] = []
        if let resolvedDepotId {
            let invId = "\(resolvedDepotId)__\(productId)"
            let invDoc = try await getDocOrNull(relativePath: "depot_inventory/\(invId)", token: token)
            let prevDepotQty = invDoc?.fields["stockQuantity"]?.intValue ?? 0
            currentDepotStock = prevDepotQty
            if let stockQuantity {
                let targetQty = max(0, stockQuantity)
                finalGlobal = max(0, existingGlobal + (targetQty - prevDepotQty))
                currentDepotStock = targetQty
                writes.append(buildUpdateWrite(
                    relativePath: "depot_inventory/\(invId)",
                    fields: [
                        "inventoryId": .string(invId),
                        "depotId": .string(resolvedDepotId),
                        "productId": .string(productId),
                        "stockQuantity": .int(Int64(targetQty)),
                        "minStockAlert": .int(Int64(alert)),
                        "updatedAt": .int(now)
                    ]
                ))
            }
        }

        let prevHasImg = prodDoc.fields["hasImage"]?.boolValue ?? false
        let hasNewImg = !removeImage && (imageData?.isEmpty == false)
        let finalHasImg = removeImage ? false : (hasNewImg ? true : prevHasImg)

        let createdBy = prodDoc.fields["createdBy"]?.stringValue ?? (activeUserId ?? "system")
        let createdAt = prodDoc.fields["createdAt"]?.int64Value ?? now

        writes.append(buildUpdateWrite(
            relativePath: "products/\(productId)",
            fields: [
                "productId": .string(productId),
                "categoryId": .string(resolvedCat.categoryId),
                "categoryName": .string(resolvedCat.name),
                "name": .string(cleanName),
                "sku": .string(cleanSku),
                "skuLower": .string(skuLower),
                "brand": .optionalString(cleanBrand),
                "sizeSpec": .optionalString(cleanSpec),
                "unit": .string(cleanUnit),
                "minStockAlert": .int(Int64(alert)),
                "totalGlobalStock": .int(Int64(finalGlobal)),
                "hasImage": .bool(finalHasImg),
                "active": .bool(true),
                "createdBy": .string(createdBy),
                "createdAt": .int(createdAt),
                "updatedAt": .int(now)
            ]
        ))

        if removeImage {
            writes.append(["delete": "projects/\(projectId)/databases/(default)/documents/product_images/\(productId)"])
        } else if hasNewImg, let imageData {
            let b64 = imageData.base64EncodedString()
            writes.append(buildUpdateWrite(
                relativePath: "product_images/\(productId)",
                fields: [
                    "productId": .string(productId),
                    "contentType": .string(imageContentType),
                    "imageBase64": .string(b64),
                    "sizeBytes": .int(Int64(b64.count)),
                    "updatedAt": .int(now)
                ]
            ))
        }

        try await commitWrites(writes, token: token)

        return Product(
            productId: productId,
            categoryId: resolvedCat.categoryId,
            categoryName: resolvedCat.name,
            name: cleanName,
            sku: cleanSku,
            brand: cleanBrand,
            sizeSpec: cleanSpec,
            unit: cleanUnit,
            stockQuantity: currentDepotStock,
            totalGlobalStock: finalGlobal,
            minStockAlert: alert,
            lowStock: currentDepotStock <= alert,
            hasImage: finalHasImg,
            depotId: resolvedDepotId,
            depotName: resolvedDepotName,
            updatedAt: now
        )
    }

    func deleteProduct(productId: String) async throws -> Bool {
        let token = try await ensureFreshToken()
        let txns = try await listCollection("transactions", token: token)
        let hasTxns = txns.contains { tDoc in
            let items = tDoc.fields["items"]?.arrayValue ?? []
            return items.contains { item in
                item.mapValue?["productId"]?.stringValue == productId
            }
        }

        let now = nowMs()
        if hasTxns {
            _ = try await patchDocFieldsMask(
                relativePath: "products/\(productId)",
                fields: ["active": .bool(false), "updatedAt": .int(now)],
                maskPaths: ["active", "updatedAt"],
                token: token
            )
        } else {
            let depots = try await listCollection("depots", token: token)
            var writes: [[String: Any]] = [
                ["delete": "projects/\(projectId)/databases/(default)/documents/products/\(productId)"]
            ]
            for d in depots {
                let dId = d.fields["depotId"]?.nonBlankString ?? d.docId
                writes.append(["delete": "projects/\(projectId)/databases/(default)/documents/depot_inventory/\(dId)__\(productId)"])
            }
            writes.append(["delete": "projects/\(projectId)/databases/(default)/documents/product_images/\(productId)"])
            try await commitWrites(writes, token: token)
        }
        await updateSystemStatusCounts(productsDelta: -1, token: token)
        return true
    }

    func fetchProductImage(productId: String) async -> Data? {
        guard let token = try? await ensureFreshToken() else { return nil }
        guard let doc = try? await getDocOrNull(relativePath: "product_images/\(productId)", token: token),
              let b64 = doc.fields["imageBase64"]?.stringValue else {
            return nil
        }
        return Data(base64Encoded: b64)
    }

    // MARK: - Transactions

    func submitTransaction(
        txnType: CartMode,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        items: [CartItem],
        depotId: String? = nil
    ) async throws -> TransactionRecord {
        let cleanBill = billNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanChallan = challanNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanBill.isEmpty, !cleanChallan.isEmpty else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Bill Number and Challan Number are required")
        }
        guard !items.isEmpty else {
            throw WeldApiError(statusCode: 400, errorCode: "VALIDATION_ERROR", message: "Cart is empty")
        }

        let token = try await ensureFreshToken()
        let depots = try await listCollection("depots", token: token)
            .filter { $0.fields["active"]?.boolValue != false }
        guard let resolvedDepotId = resolveDepotId(requested: depotId, depots: depots) else {
            throw WeldApiError(statusCode: 400, errorCode: "NO_DEPOT", message: "No active depot selected")
        }
        let resolvedDepotName = depots.first(where: {
            ($0.fields["depotId"]?.nonBlankString ?? $0.docId) == resolvedDepotId
        })?.fields["name"]?.nonBlankString ?? "Thane Main Depot"

        let sortedItems = items.sorted { $0.product.productId < $1.product.productId }
        let cleanComment = comment?.trimmingCharacters(in: .whitespacesAndNewlines).flatMap { $0.isEmpty ? nil : $0 }

        for attempt in 0...1 {
            do {
                return try await executeAtomicCommit(
                    token: token,
                    txnType: txnType,
                    depotId: resolvedDepotId,
                    depotName: resolvedDepotName,
                    billNumber: cleanBill,
                    challanNumber: cleanChallan,
                    comment: cleanComment,
                    sortedItems: sortedItems
                )
            } catch let apiErr as WeldApiError {
                if (apiErr.statusCode == 400 || apiErr.statusCode == 409), attempt == 0, !apiErr.isInsufficientStock {
                    continue
                }
                throw apiErr
            }
        }
        throw WeldApiError(statusCode: 500, errorCode: "COMMIT_FAILED", message: "Transaction commit failed")
    }

    private func executeAtomicCommit(
        token: String,
        txnType: CartMode,
        depotId: String,
        depotName: String,
        billNumber: String,
        challanNumber: String,
        comment: String?,
        sortedItems: [CartItem]
    ) async throws -> TransactionRecord {
        var docPaths: [String] = []
        for item in sortedItems {
            let pId = item.product.productId
            docPaths.append("projects/\(projectId)/databases/(default)/documents/depot_inventory/\(depotId)__\(pId)")
            docPaths.append("projects/\(projectId)/databases/(default)/documents/products/\(pId)")
        }

        let batchBody = try JSONSerialization.data(withJSONObject: ["documents": docPaths])
        let batchData = try await httpRaw(
            urlStr: "\(firestoreRoot):batchGet",
            method: "POST",
            body: batchBody,
            bearer: token
        )
        let batchEntries = (try JSONSerialization.jsonObject(with: batchData) as? [[String: Any]]) ?? []
        var foundByPath: [String: FirestoreDoc] = [:]
        for entry in batchEntries {
            if let foundObj = entry["found"] as? [String: Any] {
                let doc = FirestoreValue.decodeDocument(foundObj)
                foundByPath[doc.name] = doc
            }
        }

        let now = nowMs()
        let txnId = "txn_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
        let txnCode = generateTxnCode(prefix: "WS")
        var writes: [[String: Any]] = []
        var lineItems: [TransactionLineItem] = []
        var fsLineItems: [FirestoreField] = []
        var totalUnits = 0

        for item in sortedItems {
            let pId = item.product.productId
            let invPath = "projects/\(projectId)/databases/(default)/documents/depot_inventory/\(depotId)__\(pId)"
            let prodPath = "projects/\(projectId)/databases/(default)/documents/products/\(pId)"
            let invDoc = foundByPath[invPath]
            guard let prodDoc = foundByPath[prodPath] else {
                throw WeldApiError(statusCode: 404, errorCode: "PRODUCT_NOT_FOUND", message: "Product \(item.product.name) not found")
            }

            let pf = prodDoc.fields
            let prodName = pf["name"]?.nonBlankString ?? item.product.name
            let stockBefore = invDoc?.fields["stockQuantity"]?.intValue ?? 0
            let qty = item.quantity

            if txnType == .sell && stockBefore < qty {
                throw WeldApiError(
                    statusCode: 409,
                    errorCode: "INSUFFICIENT_STOCK",
                    message: "Insufficient stock in \(depotName) for \(prodName): requested \(qty), available \(stockBefore)",
                    productId: pId,
                    productName: prodName,
                    requestedQty: qty,
                    availableQty: stockBefore
                )
            }

            let stockAfter = (txnType == .add) ? (stockBefore + qty) : (stockBefore - qty)
            let delta = stockAfter - stockBefore
            let prevGlobal = pf["totalGlobalStock"]?.intValue ?? 0
            let nextGlobal = max(0, prevGlobal + delta)
            let minAlert = pf["minStockAlert"]?.intValue ?? item.product.minStockAlert
            let hasImg = pf["hasImage"]?.boolValue ?? item.product.hasImage
            let catName = pf["categoryName"]?.nonBlankString ?? item.product.categoryName
            let sku = pf["sku"]?.nonBlankString ?? item.product.sku
            let unit = pf["unit"]?.nonBlankString ?? item.product.unit

            var invWrite = buildUpdateWrite(
                relativePath: "depot_inventory/\(depotId)__\(pId)",
                fields: [
                    "inventoryId": .string("\(depotId)__\(pId)"),
                    "depotId": .string(depotId),
                    "productId": .string(pId),
                    "stockQuantity": .int(Int64(stockAfter)),
                    "minStockAlert": .int(Int64(minAlert)),
                    "updatedAt": .int(now)
                ]
            )
            if let ut = invDoc?.updateTime {
                invWrite["currentDocument"] = ["updateTime": ut]
            } else {
                invWrite["currentDocument"] = ["exists": false]
            }
            writes.append(invWrite)

            var prodWrite: [String: Any] = [
                "update": [
                    "name": prodPath,
                    "fields": FirestoreField.encodeFields([
                        "totalGlobalStock": .int(Int64(nextGlobal)),
                        "hasImage": .bool(hasImg),
                        "updatedAt": .int(now)
                    ])
                ],
                "updateMask": ["fieldPaths": ["totalGlobalStock", "hasImage", "updatedAt"]]
            ]
            if let ut = prodDoc.updateTime {
                prodWrite["currentDocument"] = ["updateTime": ut]
            }
            writes.append(prodWrite)

            totalUnits += qty
            lineItems.append(TransactionLineItem(
                productId: pId,
                productName: prodName,
                categoryName: catName,
                sku: sku,
                unit: unit,
                quantity: qty,
                stockBefore: stockBefore,
                stockAfter: stockAfter
            ))
            fsLineItems.append(.map([
                "productId": .string(pId),
                "productName": .string(prodName),
                "categoryName": .optionalString(catName),
                "sku": .optionalString(sku),
                "unit": .string(unit),
                "quantity": .int(Int64(qty)),
                "stockBefore": .int(Int64(stockBefore)),
                "stockAfter": .int(Int64(stockAfter))
            ]))
        }

        let actorUid = activeUserId ?? "operator"
        let actorUsername = currentActorUsername()

        writes.append(buildUpdateWrite(
            relativePath: "transactions/\(txnId)",
            fields: [
                "txnId": .string(txnId),
                "transactionCode": .string(txnCode),
                "txnType": .string(txnType.apiValue),
                "depotId": .string(depotId),
                "depotName": .string(depotName),
                "billNumber": .string(billNumber),
                "challanNumber": .string(challanNumber),
                "comment": .optionalString(comment),
                "totalItems": .int(Int64(lineItems.count)),
                "totalUnits": .int(Int64(totalUnits)),
                "createdByUid": .string(actorUid),
                "createdByUsername": .string(actorUsername),
                "createdAt": .int(now),
                "items": .array(fsLineItems)
            ]
        ))

        let logId = "log_\(String(now, radix: 36))_\(UUID().uuidString.prefix(4).lowercased())"
        writes.append(buildUpdateWrite(
            relativePath: "audit_logs/\(logId)",
            fields: [
                "logId": .string(logId),
                "action": .string("TRANSACTION_\(txnType.apiValue)"),
                "actorUid": .string(actorUid),
                "actorUsername": .string(actorUsername),
                "entityType": .string("TRANSACTION"),
                "entityId": .string(txnId),
                "details": .string("\(txnType.apiValue) \(totalUnits) units in \(depotName) (\(txnCode))"),
                "createdAt": .int(now)
            ]
        ))

        try await commitWrites(writes, token: token)
        await updateSystemStatusCounts(txnsDelta: 1, token: token)

        return TransactionRecord(
            txnId: txnId,
            txnCode: txnCode,
            txnType: txnType,
            billNumber: billNumber,
            challanNumber: challanNumber,
            comment: comment,
            depotId: depotId,
            depotName: depotName,
            totalItems: lineItems.count,
            totalUnits: totalUnits,
            createdByUsername: actorUsername,
            createdAt: now,
            items: lineItems
        )
    }

    func fetchTransactions(
        typeFilter: CartMode? = nil,
        query: String? = nil,
        depotId: String? = nil,
        limit: Int = 50
    ) async throws -> [TransactionRecord] {
        let token = try await ensureFreshToken()
        let q = query?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filterQ = (q?.isEmpty == false) ? q : nil

        let docs = try await listCollection("transactions", token: token)
        return docs.map { doc -> TransactionRecord in
            let f = doc.fields
            let rawItems = f["items"]?.arrayValue ?? []
            let lineItems: [TransactionLineItem] = rawItems.compactMap { entry in
                guard let m = entry.mapValue else { return nil }
                return TransactionLineItem(
                    productId: m["productId"]?.stringValue ?? "",
                    productName: m["productName"]?.nonBlankString ?? "Item",
                    categoryName: m["categoryName"]?.nonBlankString,
                    sku: m["sku"]?.nonBlankString,
                    unit: m["unit"]?.nonBlankString ?? "Boxes",
                    quantity: m["quantity"]?.intValue ?? 0,
                    stockBefore: m["stockBefore"]?.intValue ?? 0,
                    stockAfter: m["stockAfter"]?.intValue ?? 0
                )
            }
            let tId = f["txnId"]?.nonBlankString ?? doc.docId
            return TransactionRecord(
                txnId: tId,
                txnCode: f["transactionCode"]?.nonBlankString ?? tId,
                txnType: CartMode.fromApi(f["txnType"]?.stringValue),
                billNumber: f["billNumber"]?.stringValue ?? "",
                challanNumber: f["challanNumber"]?.stringValue ?? "",
                comment: f["comment"]?.nonBlankString,
                depotId: f["depotId"]?.nonBlankString,
                depotName: f["depotName"]?.nonBlankString,
                totalItems: f["totalItems"]?.intValue ?? lineItems.count,
                totalUnits: f["totalUnits"]?.intValue ?? lineItems.reduce(0) { $0 + $1.quantity },
                createdByUsername: f["createdByUsername"]?.nonBlankString ?? "operator",
                createdAt: f["createdAt"]?.int64Value ?? 0,
                items: lineItems
            )
        }.filter { tx in
            let depotMatch = (depotId?.isEmpty != false) || tx.depotId == depotId
            let typeMatch = (typeFilter == nil) || tx.txnType == typeFilter
            let qMatch: Bool
            if let filterQ {
                qMatch = [tx.txnCode, tx.billNumber, tx.challanNumber, tx.comment, tx.createdByUsername, tx.depotName]
                    .compactMap { $0 }
                    .contains { $0.lowercased().contains(filterQ) } ||
                    tx.items.contains { $0.productName.lowercased().contains(filterQ) }
            } else {
                qMatch = true
            }
            return depotMatch && typeMatch && qMatch
        }
        .sorted { $0.createdAt > $1.createdAt }
        .prefix(limit)
        .map { $0 }
    }

    // MARK: - Private Helpers

    private func currentSessionTokens() -> (token: String?, refreshToken: String?, expMs: Int64, uid: String?, user: UserProfile?) {
        lock.lock()
        defer { lock.unlock() }
        return (_authToken, _refreshToken, _tokenExpiresAtMs, _activeUserId, _activeUser)
    }

    private func currentActorUsername() -> String {
        lock.lock()
        defer { lock.unlock() }
        return _activeUser?.username ?? "operator"
    }

    private func storeTokens(idToken: String, refreshToken: String?, expMs: Int64, uid: String?) {
        lock.lock()
        _authToken = idToken
        _refreshToken = refreshToken
        _tokenExpiresAtMs = expMs
        if let uid { _activeUserId = uid }
        lock.unlock()
    }

    private func ensureFreshToken() async throws -> String {
        let snap = currentSessionTokens()
        if let rToken = snap.refreshToken,
           !rToken.isEmpty,
           (snap.token == nil || (snap.expMs > 0 && nowMs() >= snap.expMs - 60_000)) {
            if let refreshed = try? await refreshIdToken(using: rToken) {
                return refreshed
            }
        }
        if let token = currentSessionTokens().token, !token.isEmpty {
            return token
        }
        throw WeldApiError(statusCode: 401, errorCode: "UNAUTHORIZED", message: "Please sign in first.")
    }

    private func refreshIdToken(using rToken: String) async throws -> String {
        let escaped = rToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? rToken
        let body = Data("grant_type=refresh_token&refresh_token=\(escaped)".utf8)
        let data = try await httpRaw(
            urlStr: "\(secureTokenBase)/token?key=\(apiKey)",
            method: "POST",
            body: body,
            bearer: nil,
            contentType: "application/x-www-form-urlencoded"
        )
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let newId = root["id_token"] as? String else {
            throw WeldApiError(statusCode: 401, errorCode: "TOKEN_REFRESH_FAILED", message: "Session refresh failed")
        }
        let nextRefresh = (root["refresh_token"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? rToken
        let expSec = (root["expires_in"] as? String).flatMap(Int64.init) ?? 3600
        let expMs = nowMs() + expSec * 1000

        var updatedUser: UserProfile?
        var callback: (@Sendable (UserProfile, String) -> Void)?
        lock.lock()
        _authToken = newId
        _refreshToken = nextRefresh
        _tokenExpiresAtMs = expMs
        if let prev = _activeUser {
            let nextProfile = UserProfile(
                uid: prev.uid,
                username: prev.username,
                fullName: prev.fullName,
                businessName: prev.businessName,
                role: prev.role,
                refreshToken: nextRefresh,
                tokenExpiresAtMs: expMs
            )
            _activeUser = nextProfile
            updatedUser = nextProfile
        }
        callback = _onSessionUpdated
        lock.unlock()

        if let updatedUser, let callback {
            callback(updatedUser, newId)
        }
        return newId
    }

    private func fetchOrCreateUserProfile(
        uid: String,
        email: String,
        fallbackName: String,
        idToken: String,
        refreshToken: String?,
        expMs: Int64
    ) async throws -> UserProfile {
        if let doc = try await getDocOrNull(relativePath: "users/\(uid)", token: idToken) {
            return mapUserProfile(doc.fields, uid: uid, refreshToken: refreshToken, expMs: expMs)
        }
        let now = nowMs()
        let uname = Self.emailToUsername(email)
        let fields: [String: FirestoreField] = [
            "uid": .string(uid),
            "username": .string(uname),
            "email": .string(email),
            "fullName": .string(fallbackName),
            "businessName": .string("WeldStock Depot"),
            "role": .string("ROLE_OPERATOR"),
            "active": .bool(true),
            "createdAt": .int(now),
            "updatedAt": .int(now)
        ]
        let doc = try await patchDoc(relativePath: "users/\(uid)", fields: fields, token: idToken)
        return mapUserProfile(doc.fields, uid: uid, refreshToken: refreshToken, expMs: expMs)
    }

    private func mapUserProfile(
        _ f: [String: FirestoreValue],
        uid: String,
        refreshToken: String?,
        expMs: Int64
    ) -> UserProfile {
        let uname = f["username"]?.nonBlankString ?? "operator"
        return UserProfile(
            uid: f["uid"]?.nonBlankString ?? uid,
            username: uname,
            fullName: f["fullName"]?.nonBlankString ?? uname,
            businessName: f["businessName"]?.nonBlankString,
            role: f["role"]?.nonBlankString ?? "ROLE_OPERATOR",
            refreshToken: refreshToken,
            tokenExpiresAtMs: expMs
        )
    }

    private func mapProduct(
        _ doc: FirestoreDoc,
        invMap: [String: Int],
        depotId: String?,
        depotName: String?
    ) -> Product {
        let f = doc.fields
        let pId = f["productId"]?.nonBlankString ?? doc.docId
        let stock = invMap[pId] ?? 0
        let minAlert = f["minStockAlert"]?.intValue ?? 10
        let global = f["totalGlobalStock"]?.intValue ?? stock
        return Product(
            productId: pId,
            categoryId: f["categoryId"]?.stringValue ?? "",
            categoryName: f["categoryName"]?.stringValue ?? "",
            name: f["name"]?.nonBlankString ?? "Welding Product",
            sku: f["sku"]?.nonBlankString,
            brand: f["brand"]?.nonBlankString,
            sizeSpec: f["sizeSpec"]?.nonBlankString,
            unit: f["unit"]?.nonBlankString ?? "Boxes",
            stockQuantity: stock,
            totalGlobalStock: global,
            minStockAlert: minAlert,
            lowStock: stock <= minAlert,
            hasImage: f["hasImage"]?.boolValue ?? false,
            imageUrl: nil,
            depotId: depotId,
            depotName: depotName,
            updatedAt: f["updatedAt"]?.int64Value ?? 0
        )
    }

    private func resolveDepotId(requested: String?, depots: [FirestoreDoc]) -> String? {
        if let requested, !requested.isEmpty,
           depots.contains(where: { ($0.fields["depotId"]?.nonBlankString ?? $0.docId) == requested }) {
            return requested
        }
        let def = depots.first(where: { $0.fields["defaultDepot"]?.boolValue == true }) ?? depots.first
        return def.map { $0.fields["depotId"]?.nonBlankString ?? $0.docId }
    }

    private func loadDepotStockMap(depotId: String?, token: String) async throws -> [String: Int] {
        guard let depotId, !depotId.isEmpty else { return [:] }
        let docs = try await listCollection("depot_inventory", token: token)
        var out: [String: Int] = [:]
        out.reserveCapacity(docs.count)
        for doc in docs {
            if doc.fields["depotId"]?.stringValue == depotId,
               let pId = doc.fields["productId"]?.stringValue {
                out[pId] = doc.fields["stockQuantity"]?.intValue ?? 0
            }
        }
        return out
    }

    private func updateSystemStatusCounts(
        productsDelta: Int = 0,
        depotsDelta: Int = 0,
        txnsDelta: Int = 0,
        token: String
    ) async {
        do {
            let prev = try await getDocOrNull(relativePath: "system/status", token: token)?.fields ?? [:]
            let dCount = max(0, (prev["depotsCount"]?.intValue ?? 3) + depotsDelta)
            let cCount = prev["categoriesCount"]?.intValue ?? 6
            let pCount = max(0, (prev["productsCount"]?.intValue ?? 19) + productsDelta)
            let tCount = max(0, (prev["transactionsCount"]?.intValue ?? 0) + txnsDelta)
            _ = try await patchDoc(
                relativePath: "system/status",
                fields: [
                    "status": .string("UP"),
                    "database": .string("Cloud Firestore (Spark)"),
                    "depotsCount": .int(Int64(dCount)),
                    "categoriesCount": .int(Int64(cCount)),
                    "productsCount": .int(Int64(pCount)),
                    "transactionsCount": .int(Int64(tCount)),
                    "updatedAt": .int(nowMs())
                ],
                token: token
            )
        } catch {
        }
    }

    private func listCollection(_ collectionName: String, token: String) async throws -> [FirestoreDoc] {
        var docs: [FirestoreDoc] = []
        var pageToken: String? = nil
        while true {
            var qs = "?pageSize=200"
            if let pageToken, !pageToken.isEmpty {
                let enc = pageToken.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? pageToken
                qs += "&pageToken=\(enc)"
            }
            let data = try await httpAuthorized(urlStr: "\(firestoreRoot)/\(collectionName)\(qs)", method: "GET", body: nil, token: token)
            guard let parsed = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { break }
            let rawDocs = (parsed["documents"] as? [[String: Any]]) ?? []
            for d in rawDocs {
                docs.append(FirestoreValue.decodeDocument(d))
            }
            let next = (parsed["nextPageToken"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            if next == nil { break }
            pageToken = next
        }
        return docs
    }

    private func getDocOrNull(relativePath: String, token: String) async throws -> FirestoreDoc? {
        do {
            let data = try await httpAuthorized(urlStr: "\(firestoreRoot)/\(relativePath)", method: "GET", body: nil, token: token)
            guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
            return FirestoreValue.decodeDocument(json)
        } catch let apiErr as WeldApiError where apiErr.statusCode == 404 {
            return nil
        }
    }

    private func patchDoc(relativePath: String, fields: [String: FirestoreField], token: String) async throws -> FirestoreDoc {
        let body = try JSONSerialization.data(withJSONObject: ["fields": FirestoreField.encodeFields(fields)])
        let data = try await httpAuthorized(urlStr: "\(firestoreRoot)/\(relativePath)", method: "PATCH", body: body, token: token)
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw WeldApiError(statusCode: 500, message: "Invalid Firestore response")
        }
        return FirestoreValue.decodeDocument(json)
    }

    private func patchDocFieldsMask(
        relativePath: String,
        fields: [String: FirestoreField],
        maskPaths: [String],
        token: String
    ) async throws -> FirestoreDoc {
        let qs = maskPaths.map { "updateMask.fieldPaths=\($0)" }.joined(separator: "&")
        let body = try JSONSerialization.data(withJSONObject: ["fields": FirestoreField.encodeFields(fields)])
        let data = try await httpAuthorized(urlStr: "\(firestoreRoot)/\(relativePath)?\(qs)", method: "PATCH", body: body, token: token)
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw WeldApiError(statusCode: 500, message: "Invalid Firestore response")
        }
        return FirestoreValue.decodeDocument(json)
    }

    private func buildUpdateWrite(relativePath: String, fields: [String: FirestoreField]) -> [String: Any] {
        [
            "update": [
                "name": "projects/\(projectId)/databases/(default)/documents/\(relativePath)",
                "fields": FirestoreField.encodeFields(fields)
            ]
        ]
    }

    private func commitWrites(_ writes: [[String: Any]], token: String) async throws {
        guard !writes.isEmpty else { return }
        var idx = 0
        while idx < writes.count {
            let end = min(idx + 450, writes.count)
            let chunk = Array(writes[idx..<end])
            let body = try JSONSerialization.data(withJSONObject: ["writes": chunk])
            _ = try await httpAuthorized(urlStr: "\(firestoreRoot):commit", method: "POST", body: body, token: token)
            idx = end
        }
    }

    private func generateTxnCode(prefix: String) -> String {
        let fmt = DateFormatter()
        fmt.dateFormat = "yyyyMMdd"
        fmt.timeZone = TimeZone(secondsFromGMT: 0)
        let dateStr = fmt.string(from: Date())
        let suffix = UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(4).uppercased()
        return "\(prefix)-\(dateStr)-\(suffix)"
    }

    private func nowMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000.0)
    }

    private func httpAuthorized(urlStr: String, method: String, body: Data?, token: String) async throws -> Data {
        do {
            return try await httpRaw(urlStr: urlStr, method: method, body: body, bearer: token)
        } catch let apiErr as WeldApiError where apiErr.statusCode == 401 {
            if let rToken = currentSessionTokens().refreshToken, !rToken.isEmpty {
                let fresh = try await refreshIdToken(using: rToken)
                return try await httpRaw(urlStr: urlStr, method: method, body: body, bearer: fresh)
            }
            throw apiErr
        }
    }

    private func httpRaw(
        urlStr: String,
        method: String,
        body: Data?,
        bearer: String?,
        contentType: String = "application/json; charset=utf-8"
    ) async throws -> Data {
        guard let url = URL(string: urlStr) else {
            throw WeldApiError(statusCode: 0, message: "Invalid Firebase URL")
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.timeoutInterval = 30
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body, method == "POST" || method == "PUT" || method == "PATCH" {
            request.httpBody = body
            request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        if let bearer, !bearer.isEmpty {
            request.setValue("Bearer \(bearer)", forHTTPHeaderField: "Authorization")
        }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw WeldApiError(statusCode: 0, message: "Unexpected network response")
        }
        guard (200...299).contains(http.statusCode) else {
            throw parseGoogleError(statusCode: http.statusCode, data: data)
        }
        return data
    }

    private func parseGoogleError(statusCode: Int, data: Data) -> WeldApiError {
        if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let err = obj["error"] as? [String: Any] {
            let rawMsg = (err["message"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                ?? "Firebase request failed with HTTP \(statusCode)"
            let statusStr = err["status"] as? String
            let normalizedStatus = (statusCode == 403 && rawMsg.localizedCaseInsensitiveContains("UNAUTHENTICATED"))
                ? 401
                : statusCode
            let friendly = (normalizedStatus == 403 || rawMsg.localizedCaseInsensitiveContains("PERMISSION_DENIED"))
                ? "Permission denied by Cloud Firestore rules (Admin access may be required)."
                : rawMsg
            return WeldApiError(statusCode: normalizedStatus, errorCode: statusStr ?? rawMsg, message: friendly)
        }
        return WeldApiError.parse(statusCode: statusCode, data: data)
    }

    private func mapAuthError(_ ex: WeldApiError) -> WeldApiError {
        let up = ex.message.uppercased()
        if up.contains("INVALID_LOGIN_CREDENTIALS") || up.contains("INVALID_PASSWORD") || up.contains("EMAIL_NOT_FOUND") {
            return WeldApiError(statusCode: 401, errorCode: "INVALID_CREDENTIALS", message: "Invalid username or password.")
        }
        if up.contains("EMAIL_EXISTS") {
            return WeldApiError(statusCode: 409, errorCode: "USERNAME_EXISTS", message: "This username is already registered.")
        }
        if up.contains("WEAK_PASSWORD") {
            return WeldApiError(statusCode: 400, errorCode: "WEAK_PASSWORD", message: "Password must be at least 6 characters.")
        }
        if up.contains("TOO_MANY_ATTEMPTS") {
            return WeldApiError(statusCode: 429, errorCode: "RATE_LIMITED", message: "Too many attempts. Please wait a moment.")
        }
        return ex
    }
}
