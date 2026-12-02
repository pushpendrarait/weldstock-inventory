package com.weldstock.inventory.state

import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Product
import org.junit.Assert.*
import org.junit.Test

class CartStateManagerTest {

    private fun sampleProduct(
        id: String = "prod_elec_mangalam_6013",
        name: String = "Mangalam 6013",
        stock: Int = 120
    ) = Product(
        productId = id,
        categoryId = "cat_electrodes",
        categoryName = "Welding Electrodes",
        name = name,
        brand = "Mangalam",
        sizeSpec = "3.15mm x 350mm",
        sku = "MNG-6013-315",
        unit = "Boxes",
        stockQuantity = stock,
        minStockAlert = 20
    )

    @Test
    fun testAddAndIncrementMaintainsSingleMode() {
        val manager = CartStateManager()
        val mangalam = sampleProduct()
        val esab = sampleProduct(id = "prod_esab_6013", name = "ESAB Ferrods E6013", stock = 95)

        val first = manager.addOrIncrement(mangalam, CartMode.ADD, 1)
        assertTrue(first is AddToCartOutcome.Updated)
        assertEquals(CartMode.ADD, manager.state.value.mode)
        assertEquals(1, manager.state.value.quantityFor(mangalam.productId))

        val second = manager.addOrIncrement(mangalam, CartMode.ADD, 4)
        assertEquals(5, (second as AddToCartOutcome.Updated).newQuantity)

        manager.setExactQuantity(esab, CartMode.ADD, 50)
        assertEquals(2, manager.state.value.distinctItemCount)
        assertEquals(55, manager.state.value.totalUnits)
        assertEquals(CartMode.ADD, manager.state.value.mode)
    }

    @Test
    fun testCrossModeAttemptTriggersConflictAndProtectsExistingCart() {
        val manager = CartStateManager()
        val mangalam = sampleProduct(stock = 40)
        val esab = sampleProduct(id = "prod_esab_6013", name = "ESAB Ferrods E6013", stock = 25)

        manager.addOrIncrement(mangalam, CartMode.ADD, 10)
        val conflict = manager.addOrIncrement(esab, CartMode.SELL, 3)

        assertTrue(conflict is AddToCartOutcome.ModeConflict)
        val modeConflict = conflict as AddToCartOutcome.ModeConflict
        assertEquals(CartMode.ADD, modeConflict.currentMode)
        assertEquals(CartMode.SELL, modeConflict.targetMode)

        // Existing cart MUST remain untouched until user confirms switch
        assertEquals(1, manager.state.value.distinctItemCount)
        assertEquals(10, manager.state.value.quantityFor(mangalam.productId))
        assertNotNull(manager.state.value.pendingSwitch)

        // Cancel preserves ADD cart
        manager.dismissPendingSwitch()
        assertNull(manager.state.value.pendingSwitch)
        assertEquals(CartMode.ADD, manager.state.value.mode)
        assertEquals(10, manager.state.value.quantityFor(mangalam.productId))

        // Trigger again and confirm Clear & Switch
        manager.addOrIncrement(esab, CartMode.SELL, 3)
        val switched = manager.confirmClearAndSwitch()
        assertEquals(CartMode.SELL, switched.mode)
        assertEquals(1, switched.distinctItemCount)
        assertEquals(0, switched.quantityFor(mangalam.productId))
        assertEquals(3, switched.quantityFor(esab.productId))
        assertNull(switched.pendingSwitch)
    }

    @Test
    fun testUniformCartModeSwitchDetectsStockViolations() {
        val manager = CartStateManager()
        val lowStockRod = sampleProduct(id = "prod_low", name = "D&H 308L", stock = 8)
        val highStockRod = sampleProduct(id = "prod_high", name = "Mangalam 6013", stock = 100)

        manager.setExactQuantity(lowStockRod, CartMode.ADD, 15)
        manager.setExactQuantity(highStockRod, CartMode.ADD, 10)

        val violations = manager.switchCartModeUniformly(CartMode.SELL)
        assertEquals(CartMode.SELL, manager.state.value.mode)
        assertEquals(1, violations.size)
        assertEquals("prod_low", violations.first().product.productId)

        // Adjusting quantity fixes violation
        manager.updateItemQuantity("prod_low", 5)
        assertTrue(manager.findStockViolations().isEmpty())
    }

    @Test
    fun testRemovingAllItemsResetsModeToNull() {
        val manager = CartStateManager()
        val mangalam = sampleProduct()

        manager.addOrIncrement(mangalam, CartMode.SELL, 2)
        assertEquals(CartMode.SELL, manager.state.value.mode)

        manager.updateItemQuantity(mangalam.productId, 0)
        assertTrue(manager.state.value.isEmpty)
        assertNull(manager.state.value.mode)
    }

    @Test
    fun testRefreshProductsUpdatesStockSnapshotInCart() {
        val manager = CartStateManager()
        val initial = sampleProduct(stock = 50)
        manager.addOrIncrement(initial, CartMode.SELL, 10)

        val updated = sampleProduct(stock = 12)
        manager.refreshProducts(listOf(updated))

        assertEquals(12, manager.state.value.items[initial.productId]?.product?.stockQuantity)
    }
}
