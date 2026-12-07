package com.weldstock.inventory.state

import com.weldstock.inventory.model.CartMode
import com.weldstock.inventory.model.Product
import org.junit.Assert.*
import org.junit.Test

class CartStateManagerTest {

    private fun sampleProduct(
        id: String = "prod_elec_mangalam_6013",
        name: String = "Mangalam 6013",
        stock: Double = 120.0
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
        minStockAlert = 20.0
    )

    @Test
    fun testAddAndIncrementMaintainsSingleMode() {
        val manager = CartStateManager()
        val mangalam = sampleProduct()
        val esab = sampleProduct(id = "prod_esab_6013", name = "ESAB Ferrods E6013", stock = 95.0)

        val first = manager.addOrIncrement(mangalam, CartMode.ADD, 1.0)
        assertTrue(first is AddToCartOutcome.Updated)
        assertEquals(CartMode.ADD, manager.state.value.mode)
        assertEquals(1.0, manager.state.value.quantityFor(mangalam.productId), 1e-6)

        val second = manager.addOrIncrement(mangalam, CartMode.ADD, 4.0)
        assertEquals(5.0, (second as AddToCartOutcome.Updated).newQuantity, 1e-6)

        manager.setExactQuantity(esab, CartMode.ADD, 50.62)
        assertEquals(2, manager.state.value.distinctItemCount)
        assertEquals(55.62, manager.state.value.totalUnits, 1e-6)
        assertEquals(CartMode.ADD, manager.state.value.mode)
    }

    @Test
    fun testCrossModeAttemptTriggersConflictAndProtectsExistingCart() {
        val manager = CartStateManager()
        val mangalam = sampleProduct(stock = 40.0)
        val esab = sampleProduct(id = "prod_esab_6013", name = "ESAB Ferrods E6013", stock = 25.0)

        manager.addOrIncrement(mangalam, CartMode.ADD, 10.0)
        val conflict = manager.addOrIncrement(esab, CartMode.SELL, 3.0)

        assertTrue(conflict is AddToCartOutcome.ModeConflict)
        val modeConflict = conflict as AddToCartOutcome.ModeConflict
        assertEquals(CartMode.ADD, modeConflict.currentMode)
        assertEquals(CartMode.SELL, modeConflict.targetMode)

        // Existing cart MUST remain untouched until user confirms switch
        assertEquals(1, manager.state.value.distinctItemCount)
        assertEquals(10.0, manager.state.value.quantityFor(mangalam.productId), 1e-6)
        assertNotNull(manager.state.value.pendingSwitch)

        // Cancel preserves ADD cart
        manager.dismissPendingSwitch()
        assertNull(manager.state.value.pendingSwitch)
        assertEquals(CartMode.ADD, manager.state.value.mode)
        assertEquals(10.0, manager.state.value.quantityFor(mangalam.productId), 1e-6)

        // Trigger again and confirm Clear & Switch
        manager.addOrIncrement(esab, CartMode.SELL, 3.0)
        val switched = manager.confirmClearAndSwitch()
        assertEquals(CartMode.SELL, switched.mode)
        assertEquals(1, switched.distinctItemCount)
        assertEquals(0.0, switched.quantityFor(mangalam.productId), 1e-6)
        assertEquals(3.0, switched.quantityFor(esab.productId), 1e-6)
        assertNull(switched.pendingSwitch)
    }

    @Test
    fun testUniformCartModeSwitchDetectsStockViolations() {
        val manager = CartStateManager()
        val lowStockRod = sampleProduct(id = "prod_low", name = "High-Tide 3.15MM", stock = 8.62)
        val highStockRod = sampleProduct(id = "prod_high", name = "Mangalam 6013", stock = 100.0)

        manager.setExactQuantity(lowStockRod, CartMode.ADD, 15.0)
        manager.setExactQuantity(highStockRod, CartMode.ADD, 10.0)

        val violations = manager.switchCartModeUniformly(CartMode.SELL)
        assertEquals(CartMode.SELL, manager.state.value.mode)
        assertEquals(1, violations.size)
        assertEquals("prod_low", violations.first().product.productId)

        // Adjusting decimal quantity fixes violation
        manager.updateItemQuantity("prod_low", 5.62)
        assertTrue(manager.findStockViolations().isEmpty())
    }

    @Test
    fun testRemovingAllItemsResetsModeToNull() {
        val manager = CartStateManager()
        val mangalam = sampleProduct()

        manager.addOrIncrement(mangalam, CartMode.SELL, 2.0)
        assertEquals(CartMode.SELL, manager.state.value.mode)

        manager.updateItemQuantity(mangalam.productId, 0.0)
        assertTrue(manager.state.value.isEmpty)
        assertNull(manager.state.value.mode)
    }

    @Test
    fun testRefreshProductsUpdatesStockSnapshotInCart() {
        val manager = CartStateManager()
        val initial = sampleProduct(stock = 50.0)
        manager.addOrIncrement(initial, CartMode.SELL, 10.0)

        val updated = sampleProduct(stock = 139.62)
        manager.refreshProducts(listOf(updated))

        assertEquals(139.62, manager.state.value.items[initial.productId]!!.product.stockQuantity, 1e-6)
    }
}
