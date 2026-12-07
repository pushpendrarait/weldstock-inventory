import Foundation

struct CartState: Equatable, Sendable {
    var mode: CartMode?
    var itemList: [CartItem]
    var pendingSwitch: PendingCartSwitch?

    init(
        mode: CartMode? = nil,
        itemList: [CartItem] = [],
        pendingSwitch: PendingCartSwitch? = nil
    ) {
        self.mode = mode
        self.itemList = itemList
        self.pendingSwitch = pendingSwitch
    }

    var distinctItemCount: Int { itemList.count }
    var totalUnits: Double { roundQty(itemList.reduce(0.0) { $0 + $1.quantity }) }
    var isEmpty: Bool { itemList.isEmpty }

    func quantityFor(_ productId: String) -> Double {
        itemList.first(where: { $0.product.productId == productId })?.quantity ?? 0.0
    }

    func item(for productId: String) -> CartItem? {
        itemList.first(where: { $0.product.productId == productId })
    }
}

enum AddToCartOutcome: Equatable, Sendable {
    case updated(mode: CartMode, newQuantity: Double)
    case modeConflict(currentMode: CartMode, targetMode: CartMode, pending: PendingCartSwitch)
}

/// Enforces the Single-Mode Cart Invariant:
/// Every item in the cart strictly belongs to either ADD (+) or SELL (-), never both.
final class CartManager: ObservableObject {
    @Published private(set) var state = CartState()

    @discardableResult
    func addOrIncrement(
        product: Product,
        targetMode: CartMode,
        delta: Double = 1.0
    ) -> AddToCartOutcome {
        let safeDelta = min(max(roundQty(delta), 0.0001), 99_999.0)
        let current = state

        if !current.itemList.isEmpty, let currentMode = current.mode, currentMode != targetMode {
            let pending = PendingCartSwitch(
                product: product,
                targetMode: targetMode,
                quantity: safeDelta
            )
            state = CartState(
                mode: currentMode,
                itemList: current.itemList,
                pendingSwitch: pending
            )
            return .modeConflict(currentMode: currentMode, targetMode: targetMode, pending: pending)
        }

        var updatedItems = current.itemList
        let nextQty: Double
        if let index = updatedItems.firstIndex(where: { $0.product.productId == product.productId }) {
            nextQty = min(max(roundQty(updatedItems[index].quantity + safeDelta), 0.0001), 99_999.0)
            updatedItems[index] = CartItem(product: product, quantity: nextQty)
        } else {
            nextQty = safeDelta
            updatedItems.append(CartItem(product: product, quantity: nextQty))
        }

        state = CartState(mode: targetMode, itemList: updatedItems, pendingSwitch: nil)
        return .updated(mode: targetMode, newQuantity: nextQty)
    }

    @discardableResult
    func setExactQuantity(
        product: Product,
        targetMode: CartMode,
        exactQuantity: Double
    ) -> AddToCartOutcome {
        let current = state

        if exactQuantity <= 0.0 {
            if current.mode == targetMode {
                removeItem(productId: product.productId)
            }
            return .updated(mode: current.mode ?? targetMode, newQuantity: 0.0)
        }

        let clampedQty = min(max(roundQty(exactQuantity), 0.0001), 99_999.0)
        if !current.itemList.isEmpty, let currentMode = current.mode, currentMode != targetMode {
            let pending = PendingCartSwitch(
                product: product,
                targetMode: targetMode,
                quantity: clampedQty
            )
            state = CartState(
                mode: currentMode,
                itemList: current.itemList,
                pendingSwitch: pending
            )
            return .modeConflict(currentMode: currentMode, targetMode: targetMode, pending: pending)
        }

        var updatedItems = current.itemList
        if let index = updatedItems.firstIndex(where: { $0.product.productId == product.productId }) {
            updatedItems[index] = CartItem(product: product, quantity: clampedQty)
        } else {
            updatedItems.append(CartItem(product: product, quantity: clampedQty))
        }

        state = CartState(mode: targetMode, itemList: updatedItems, pendingSwitch: nil)
        return .updated(mode: targetMode, newQuantity: clampedQty)
    }

    @discardableResult
    func confirmClearAndSwitch() -> CartState {
        guard let pending = state.pendingSwitch else { return state }
        let clampedQty = min(max(roundQty(pending.quantity), 0.0001), 99_999.0)
        let nextState = CartState(
            mode: pending.targetMode,
            itemList: [CartItem(product: pending.product, quantity: clampedQty)],
            pendingSwitch: nil
        )
        state = nextState
        return nextState
    }

    func dismissPendingSwitch() {
        state = CartState(
            mode: state.mode,
            itemList: state.itemList,
            pendingSwitch: nil
        )
    }

    func updateItemQuantity(productId: String, newQuantity: Double) {
        guard let index = state.itemList.firstIndex(where: { $0.product.productId == productId }) else {
            return
        }
        if newQuantity <= 0.0 {
            removeItem(productId: productId)
            return
        }
        var updatedItems = state.itemList
        let clamped = min(max(roundQty(newQuantity), 0.0001), 99_999.0)
        updatedItems[index].quantity = clamped
        state = CartState(
            mode: state.mode,
            itemList: updatedItems,
            pendingSwitch: state.pendingSwitch
        )
    }

    func removeItem(productId: String) {
        let updatedItems = state.itemList.filter { $0.product.productId != productId }
        state = CartState(
            mode: updatedItems.isEmpty ? nil : state.mode,
            itemList: updatedItems,
            pendingSwitch: nil
        )
    }

    /// Switches all existing cart items uniformly between ADD (+) and SELL (-).
    /// Returns any items whose quantity exceeds live depot stock when targetMode == .sell.
    @discardableResult
    func switchModeUniformly(_ targetMode: CartMode) -> [CartItem] {
        guard !state.itemList.isEmpty else {
            state = CartState(mode: nil, itemList: [], pendingSwitch: nil)
            return []
        }
        state = CartState(
            mode: targetMode,
            itemList: state.itemList,
            pendingSwitch: nil
        )
        return findStockViolations()
    }

    func findStockViolations() -> [CartItem] {
        guard state.mode == .sell else { return [] }
        return state.itemList.filter { $0.quantity > $0.product.stockQuantity + 1e-6 }
    }

    func refreshProducts(_ latestProducts: [Product]) {
        guard !state.itemList.isEmpty else { return }
        let byId = Dictionary(uniqueKeysWithValues: latestProducts.map { ($0.productId, $0) })
        let updated = state.itemList.map { item in
            CartItem(product: byId[item.product.productId] ?? item.product, quantity: item.quantity)
        }
        state = CartState(
            mode: state.mode,
            itemList: updated,
            pendingSwitch: state.pendingSwitch
        )
    }

    func clear() {
        state = CartState()
    }
}
