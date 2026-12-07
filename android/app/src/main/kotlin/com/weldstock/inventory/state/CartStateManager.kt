package com.weldstock.inventory.state

import com.weldstock.inventory.model.CartItem
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.PendingCartSwitch
import com.weldstock.inventory.model.Product
import com.weldstock.inventory.model.roundQty
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CartState(
    val mode: CartMode? = null,
    val items: Map<String, CartItem> = emptyMap(),
    val pendingSwitch: PendingCartSwitch? = null
) {
    val itemList: List<CartItem> get() = items.values.toList()
    val distinctItemCount: Int get() = items.size
    val totalUnits: Double get() = roundQty(items.values.sumOf { it.quantity })
    val isEmpty: Boolean get() = items.isEmpty()

    fun quantityFor(productId: String): Double = items[productId]?.quantity ?: 0.0
}

sealed interface AddToCartOutcome {
    data class Updated(val mode: CartMode, val newQuantity: Double) : AddToCartOutcome
    data class ModeConflict(
        val currentMode: CartMode,
        val targetMode: CartMode,
        val pending: PendingCartSwitch
    ) : AddToCartOutcome
}

/**
 * Enforces the Single-Mode Cart Invariant (WL-05):
 * Every item in the cart strictly belongs to either ADD (+) or SELL (-), never both.
 */
class CartStateManager {

    private val _state = MutableStateFlow(CartState())
    val state: StateFlow<CartState> = _state.asStateFlow()

    fun addOrIncrement(
        product: Product,
        targetMode: CartMode,
        delta: Double = 1.0
    ): AddToCartOutcome {
        val safeDelta = roundQty(delta).coerceIn(0.0001, 99_999.0)
        val current = _state.value

        if (current.items.isNotEmpty() && current.mode != null && current.mode != targetMode) {
            val pending = PendingCartSwitch(
                product = product,
                targetMode = targetMode,
                quantity = safeDelta
            )
            _state.value = current.copy(pendingSwitch = pending)
            return AddToCartOutcome.ModeConflict(current.mode, targetMode, pending)
        }

        val updatedMap = LinkedHashMap(current.items)
        val existingQty = updatedMap[product.productId]?.quantity ?: 0.0
        val nextQty = roundQty(existingQty + safeDelta).coerceIn(0.0001, 99_999.0)
        updatedMap[product.productId] = CartItem(product = product, quantity = nextQty)

        _state.value = CartState(
            mode = targetMode,
            items = updatedMap,
            pendingSwitch = null
        )
        return AddToCartOutcome.Updated(targetMode, nextQty)
    }

    fun setExactQuantity(
        product: Product,
        targetMode: CartMode,
        exactQuantity: Double
    ): AddToCartOutcome {
        val current = _state.value

        if (exactQuantity <= 0.0) {
            if (current.mode == targetMode) {
                removeItem(product.productId)
            }
            return AddToCartOutcome.Updated(current.mode ?: targetMode, 0.0)
        }

        val clampedQty = roundQty(exactQuantity).coerceIn(0.0001, 99_999.0)
        if (current.items.isNotEmpty() && current.mode != null && current.mode != targetMode) {
            val pending = PendingCartSwitch(
                product = product,
                targetMode = targetMode,
                quantity = clampedQty
            )
            _state.value = current.copy(pendingSwitch = pending)
            return AddToCartOutcome.ModeConflict(current.mode, targetMode, pending)
        }

        val updatedMap = LinkedHashMap(current.items)
        updatedMap[product.productId] = CartItem(product = product, quantity = clampedQty)
        _state.value = CartState(
            mode = targetMode,
            items = updatedMap,
            pendingSwitch = null
        )
        return AddToCartOutcome.Updated(targetMode, clampedQty)
    }

    fun confirmClearAndSwitch(): CartState {
        val current = _state.value
        val pending = current.pendingSwitch ?: return current
        val nextMap = linkedMapOf(
            pending.product.productId to CartItem(
                product = pending.product,
                quantity = roundQty(pending.quantity).coerceIn(0.0001, 99_999.0)
            )
        )
        val nextState = CartState(
            mode = pending.targetMode,
            items = nextMap,
            pendingSwitch = null
        )
        _state.value = nextState
        return nextState
    }

    fun dismissPendingSwitch() {
        _state.value = _state.value.copy(pendingSwitch = null)
    }

    fun updateItemQuantity(productId: String, newQuantity: Double) {
        val current = _state.value
        if (!current.items.containsKey(productId)) return

        if (newQuantity <= 0.0) {
            removeItem(productId)
            return
        }

        val updatedMap = LinkedHashMap(current.items)
        val existing = updatedMap[productId] ?: return
        updatedMap[productId] = existing.copy(quantity = roundQty(newQuantity).coerceIn(0.0001, 99_999.0))
        _state.value = current.copy(items = updatedMap)
    }

    fun removeItem(productId: String) {
        val current = _state.value
        if (!current.items.containsKey(productId)) return
        val updatedMap = LinkedHashMap(current.items)
        updatedMap.remove(productId)
        _state.value = CartState(
            mode = if (updatedMap.isEmpty()) null else current.mode,
            items = updatedMap,
            pendingSwitch = null
        )
    }

    fun switchCartModeUniformly(targetMode: CartMode): List<CartItem> {
        val current = _state.value
        if (current.items.isEmpty()) {
            _state.value = CartState(mode = null, items = emptyMap(), pendingSwitch = null)
            return emptyList()
        }
        _state.value = current.copy(mode = targetMode, pendingSwitch = null)
        return findStockViolations()
    }

    fun findStockViolations(): List<CartItem> {
        val current = _state.value
        if (current.mode != CartMode.SELL) return emptyList()
        return current.items.values.filter { it.quantity > it.product.stockQuantity + 1e-6 }
    }

    fun refreshProducts(latestProducts: List<Product>) {
        val current = _state.value
        if (current.items.isEmpty()) return
        val byId = latestProducts.associateBy { it.productId }
        val updatedMap = LinkedHashMap<String, CartItem>()
        current.items.forEach { (id, item) ->
            updatedMap[id] = item.copy(product = byId[id] ?: item.product)
        }
        _state.value = current.copy(items = updatedMap)
    }

    fun clear() {
        _state.value = CartState()
    }
}
