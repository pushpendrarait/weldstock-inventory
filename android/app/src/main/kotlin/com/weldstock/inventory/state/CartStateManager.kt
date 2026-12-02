package com.weldstock.inventory.state

import com.weldstock.inventory.model.CartItem
import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.PendingCartSwitch
import com.weldstock.inventory.model.Product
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
    val totalUnits: Int get() = items.values.sumOf { it.quantity }
    val isEmpty: Boolean get() = items.isEmpty()

    fun quantityFor(productId: String): Int = items[productId]?.quantity ?: 0
}

sealed interface AddToCartOutcome {
    data class Updated(val mode: CartMode, val newQuantity: Int) : AddToCartOutcome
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
        delta: Int = 1
    ): AddToCartOutcome {
        val safeDelta = delta.coerceIn(1, 99_999)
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
        val existingQty = updatedMap[product.productId]?.quantity ?: 0
        val nextQty = (existingQty + safeDelta).coerceIn(1, 99_999)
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
        exactQuantity: Int
    ): AddToCartOutcome {
        val current = _state.value

        if (exactQuantity <= 0) {
            if (current.mode == targetMode) {
                removeItem(product.productId)
            }
            return AddToCartOutcome.Updated(current.mode ?: targetMode, 0)
        }

        val clampedQty = exactQuantity.coerceIn(1, 99_999)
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
                quantity = pending.quantity.coerceIn(1, 99_999)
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

    fun updateItemQuantity(productId: String, newQuantity: Int) {
        val current = _state.value
        if (!current.items.containsKey(productId)) return

        if (newQuantity <= 0) {
            removeItem(productId)
            return
        }

        val updatedMap = LinkedHashMap(current.items)
        val existing = updatedMap[productId] ?: return
        updatedMap[productId] = existing.copy(quantity = newQuantity.coerceIn(1, 99_999))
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

    /**
     * Switches all existing cart items uniformly between ADD (+) and SELL (-).
     * Returns any items whose quantity exceeds live stock when targetMode == SELL.
     */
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
        return current.items.values.filter { it.quantity > it.product.stockQuantity }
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
