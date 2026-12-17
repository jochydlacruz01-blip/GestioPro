package com.gestiopro.app

import com.gestiopro.app.data.local.ProductEntity
import com.gestiopro.app.data.local.ServiceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TransactionCartTest {
    private fun product(stockMilliUnits: Long = 10_000L) = ProductEntity(
        id = "product-1",
        sku = "SKU-1",
        name = "Producto de prueba",
        costCents = 10_000L,
        priceCents = 20_000L,
        stockMilliUnits = stockMilliUnits,
        updatedAt = "2026-12-06"
    )

    @Test
    fun transactionEditorSwitchesToTwoColumnsAtTabletBreakpoint() {
        assertEquals(false, transactionEditorUsesSideBySideLayout(839))
        assertEquals(true, transactionEditorUsesSideBySideLayout(840))
        assertEquals(true, transactionEditorUsesSideBySideLayout(1200))
    }

    @Test
    fun saleProductPickerExcludesInactiveAndOutOfStockProducts() {
        val available = product(2_000L).copy(id = "available", name = "Disponible")
        val outOfStock = product(0L).copy(id = "empty", name = "Agotado")
        val inactive = product(3_000L).copy(id = "inactive", name = "Inactivo", active = false)

        val result = filterTransactionProducts(
            listOf(inactive, outOfStock, available),
            query = "",
            isSale = true
        )

        assertEquals(listOf(available.id), result.map { it.id })
    }

    @Test
    fun purchaseProductPickerKeepsOutOfStockItemsForReplenishment() {
        val outOfStock = product(0L).copy(id = "empty", name = "Agotado")
        val inactive = product(0L).copy(id = "inactive", name = "Inactivo", active = false)

        val result = filterTransactionProducts(
            listOf(outOfStock, inactive),
            query = "ago",
            isSale = false
        )

        assertEquals(listOf(outOfStock.id), result.map { it.id })
    }

    @Test
    fun productPickerSearchMatchesSkuAndSortsDeterministically() {
        val z = product().copy(id = "z", name = "Zeta", sku = "CODE-Z")
        val a = product().copy(id = "a", name = "Alfa", sku = "CODE-A")

        val result = filterTransactionProducts(listOf(z, a), "code-", isSale = false)

        assertEquals(listOf("a", "z"), result.map { it.id })
    }

    @Test
    fun saleSuggestionsExcludeUnavailableAndAlreadySelectedProducts() {
        val available = product(stockMilliUnits = 2_000L)
        val outOfStock = product(stockMilliUnits = 0L).copy(id = "out", name = "Agotado")
        val inactive = product(stockMilliUnits = 3_000L).copy(id = "inactive", active = false)
        val selected = product(stockMilliUnits = 4_000L).copy(id = "selected")
        val cart = appendDraftTransactionLine(emptyList(), selected, 1_000L, selected.priceCents, true)

        val suggestions = suggestedSaleProducts(
            listOf(available, outOfStock, inactive, selected, available),
            cart
        )

        assertEquals(listOf(available.id), suggestions.map { it.id })
    }

    @Test
    fun saleSuggestionsRespectLimitAndPreserveRecentOrder() {
        val products = (1..10).map { index ->
            product(stockMilliUnits = 1_000L).copy(id = "p$index", name = "Producto $index")
        }

        val suggestions = suggestedSaleProducts(products, emptyList(), limit = 3)

        assertEquals(listOf("p1", "p2", "p3"), suggestions.map { it.id })
    }

    @Test
    fun saleSuggestionsPrioritizeProductsOftenBoughtTogether() {
        val recent = product().copy(id = "recent", name = "Reciente")
        val paired = product().copy(id = "paired", name = "Complementario")
        val alreadySelected = product().copy(id = "selected")
        val cart = appendDraftTransactionLine(emptyList(), alreadySelected, 1_000L, 20_000L, true)

        val suggestions = suggestedSaleProducts(
            recentlySold = listOf(recent, paired),
            cart = cart,
            coPurchased = listOf(paired, alreadySelected)
        )

        assertEquals(listOf("paired", "recent"), suggestions.map { it.id })
    }

    @Test
    fun saleSuggestionsNeverRecommendInactiveOrOutOfStockCoPurchases() {
        val inactive = product().copy(id = "inactive", active = false)
        val exhausted = product(stockMilliUnits = 0L).copy(id = "exhausted")
        val fallback = product().copy(id = "fallback")

        val suggestions = suggestedSaleProducts(
            recentlySold = listOf(fallback),
            cart = emptyList(),
            coPurchased = listOf(inactive, exhausted)
        )

        assertEquals(listOf("fallback"), suggestions.map { it.id })
    }

    @Test
    fun invalidServicePriceDraftBlocksSaleUntilItMatchesCartPrice() {
        val serviceLine = DraftTransactionLine(
            product = null,
            quantityMilliUnits = 1_000L,
            unitPriceCents = 25_000L,
            serviceId = "service-1",
            description = "Servicio de prueba",
            unitCostCents = 0L
        )
        val cart = listOf(serviceLine)
        val key = servicePriceDraftKey("service-1", null)

        assertEquals(true, hasInvalidServicePriceDraft(cart, mapOf(key to "abc")))
        assertEquals(true, hasInvalidServicePriceDraft(cart, mapOf(key to "0")))
        assertEquals(true, hasInvalidServicePriceDraft(cart, mapOf(key to "300")))
        assertEquals(false, hasInvalidServicePriceDraft(cart, mapOf(key to "250")))
        assertEquals(false, hasInvalidServicePriceDraft(cart, emptyMap()))
    }

    @Test
    fun servicePriceDraftKeyRemainsStableWhenPriceChanges() {
        val initialKey = servicePriceDraftKey("service-1", "appointment-1")
        val editedKey = servicePriceDraftKey("service-1", "appointment-1")
        val unlinkedKey = servicePriceDraftKey("service-1", null)

        assertEquals(initialKey, editedKey)
        assertEquals("service-1:appointment-1", initialKey)
        assertEquals("service-1:", unlinkedKey)
    }

    @Test
    fun serviceLinesKeepDistinctAppointmentLinksInTheUnifiedCart() {
        val service = ServiceEntity(
            id = "service-appointment-cart",
            name = "Lavado",
            category = "Belleza",
            description = "",
            priceCents = 2_500L,
            estimatedCostCents = 800L,
            durationMinutes = 30,
            createdAt = "2026-12-16T10:00:00",
            updatedAt = "2026-12-16T10:00:00"
        )
        val first = appendDraftServiceLine(emptyList(), service, appointmentId = "appointment-a")
        val second = appendDraftServiceLine(first, service, appointmentId = "appointment-b")
        val retry = appendDraftServiceLine(second, service, appointmentId = "appointment-a")

        assertEquals(2, retry.size)
        assertEquals("appointment-a", retry[0].appointmentId)
        assertEquals("appointment-b", retry[1].appointmentId)
        assertEquals(2_500L, retry[0].lineTotalCents)
        assertEquals(2_500L, retry[1].lineTotalCents)
    }


    @Test
    fun serviceSaleLinesCarryCatalogEstimatedCostIntoTheInvoiceSnapshot() {
        val service = ServiceEntity(
            id = "service-cost",
            name = "Instalación",
            category = "Servicios",
            description = "",
            priceCents = 12_000L,
            estimatedCostCents = 4_500L,
            durationMinutes = 45,
            createdAt = "2026-12-17T10:00:00",
            updatedAt = "2026-12-17T10:00:00"
        )

        val line = appendDraftServiceLine(emptyList(), service).single()

        assertEquals(4_500L, line.unitCostCents)
        assertEquals(12_000L, line.unitPriceCents)
        assertEquals(12_000L, line.lineTotalCents)
    }

    @Test
    fun serviceWithUnknownEstimatedCostKeepsCostUnknownInCart() {
        val service = ServiceEntity(
            id = "service-cost-unknown",
            name = "Consulta",
            category = "Servicios",
            description = "",
            priceCents = 8_000L,
            estimatedCostCents = null,
            durationMinutes = 30,
            createdAt = "2026-12-17T10:00:00",
            updatedAt = "2026-12-17T10:00:00"
        )

        val line = appendDraftServiceLine(emptyList(), service).single()

        assertEquals(null, line.unitCostCents)
    }

    @Test
    fun sameProductAtDifferentPricesKeepsSeparateAmounts() {
        val product = product()
        val first = appendDraftTransactionLine(emptyList(), product, 5_000L, 10_000L, true)
        val cart = appendDraftTransactionLine(first, product, 5_000L, 20_000L, true)

        assertEquals(2, cart.size)
        assertEquals(50_000L, cart[0].lineTotalCents)
        assertEquals(100_000L, cart[1].lineTotalCents)
        assertEquals(150_000L, cart.sumOf { it.lineTotalCents })
        assertEquals(10_000L, cart.sumOf { it.quantityMilliUnits })
    }

    @Test
    fun sameProductAtSamePriceMergesQuantitiesWithoutChangingPrice() {
        val product = product()
        val first = appendDraftTransactionLine(emptyList(), product, 2_000L, 10_000L, true)
        val cart = appendDraftTransactionLine(first, product, 3_000L, 10_000L, true)

        assertEquals(1, cart.size)
        assertEquals(5_000L, cart.single().quantityMilliUnits)
        assertEquals(10_000L, cart.single().unitPriceCents)
        assertEquals(50_000L, cart.single().lineTotalCents)
    }

    @Test
    fun inactiveProductsCannotBeAddedToASale() {
        val inactive = product().copy(active = false)
        assertThrows(IllegalArgumentException::class.java) {
            appendDraftTransactionLine(emptyList(), inactive, 1_000L, inactive.priceCents, true)
        }
        // Purchasing remains available for controlled stock replenishment.
        val purchase = appendDraftTransactionLine(emptyList(), inactive, 1_000L, inactive.costCents, false)
        assertEquals(inactive.id, purchase.single().product?.id)
    }

    @Test
    fun saleStockValidationCountsEveryPriceLineForTheSameProduct() {
        val product = product(stockMilliUnits = 6_000L)
        val first = appendDraftTransactionLine(emptyList(), product, 4_000L, 10_000L, true)

        assertThrows(IllegalArgumentException::class.java) {
            appendDraftTransactionLine(first, product, 3_000L, 20_000L, true)
        }
    }

    @Test
    fun purchaseCartCanRepresentMoreUnitsThanCurrentStock() {
        val product = product(stockMilliUnits = 0L)
        val cart = appendDraftTransactionLine(emptyList(), product, 5_000L, 10_000L, false)

        assertEquals(5_000L, cart.single().quantityMilliUnits)
        assertEquals(50_000L, cart.single().lineTotalCents)
    }
    @Test
    fun quantityControlsIncreaseAndDecreaseCartLineByOneUnit() {
        val product = product(stockMilliUnits = 5_000L)
        val cart = appendDraftTransactionLine(emptyList(), product, 2_000L, 20_000L, true)

        val increased = adjustDraftTransactionLineQuantity(cart, cart.single(), 1_000L, true)
        assertEquals(3_000L, increased.single().quantityMilliUnits)
        assertEquals(60_000L, increased.single().lineTotalCents)

        val decreased = adjustDraftTransactionLineQuantity(increased, increased.single(), -1_000L, true)
        assertEquals(2_000L, decreased.single().quantityMilliUnits)
        assertEquals(40_000L, decreased.single().lineTotalCents)
    }

    @Test
    fun quantityControlsCannotIncreaseSaleBeyondAvailableStock() {
        val product = product(stockMilliUnits = 2_000L)
        val cart = appendDraftTransactionLine(emptyList(), product, 2_000L, 20_000L, true)

        assertThrows(IllegalArgumentException::class.java) {
            adjustDraftTransactionLineQuantity(cart, cart.single(), 1_000L, true)
        }
    }

    @Test
    fun inactiveProductCannotBeIncreasedAfterItIsArchived() {
        val product = product(stockMilliUnits = 5_000L)
        val cart = appendDraftTransactionLine(emptyList(), product, 2_000L, 20_000L, true)
        val archivedProduct = product.copy(active = false)
        val archivedCart = cart.map { it.copy(product = archivedProduct) }

        assertThrows(IllegalArgumentException::class.java) {
            adjustDraftTransactionLineQuantity(archivedCart, archivedCart.single(), 1_000L, true)
        }
        // An already-open sale can still be reduced or removed safely.
        val reduced = adjustDraftTransactionLineQuantity(
            archivedCart, archivedCart.single(), -1_000L, true
        )
        assertEquals(1_000L, reduced.single().quantityMilliUnits)
    }

    @Test
    fun quantityControlsTargetTheSelectedDuplicateLineByIndex() {
        val product = product(stockMilliUnits = 10_000L)
        val first = DraftTransactionLine(product, 1_000L, 20_000L)
        val duplicate = DraftTransactionLine(product, 2_000L, 20_000L)
        val cart = listOf(first, duplicate)

        val updated = adjustDraftTransactionLineQuantity(cart, 1, 1_000L, true)

        assertEquals(1_000L, updated[0].quantityMilliUnits)
        assertEquals(3_000L, updated[1].quantityMilliUnits)
    }

    @Test
    fun removingDuplicateCartLineByIndexPreservesTheOtherLine() {
        val product = product()
        val cart = listOf(
            DraftTransactionLine(product, 1_000L, 20_000L),
            DraftTransactionLine(product, 2_000L, 20_000L)
        )

        val updated = cart.toMutableList().also { it.removeAt(1) }

        assertEquals(1, updated.size)
        assertEquals(1_000L, updated.single().quantityMilliUnits)
    }

    @Test
    fun reducingCartLineToZeroRemovesIt() {
        val product = product()
        val cart = appendDraftTransactionLine(emptyList(), product, 1_000L, 20_000L, true)

        val updated = adjustDraftTransactionLineQuantity(cart, cart.single(), -1_000L, true)

        assertEquals(emptyList<DraftTransactionLine>(), updated)
    }

    @Test
    fun purchaseQuantityControlsDoNotApplySaleStockLimit() {
        val product = product(stockMilliUnits = 0L)
        val cart = appendDraftTransactionLine(emptyList(), product, 1_000L, 20_000L, false)

        val updated = adjustDraftTransactionLineQuantity(cart, cart.single(), 1_000L, false)

        assertEquals(2_000L, updated.single().quantityMilliUnits)
    }

    @Test
    fun barcodeLookupMatchesTrimmedSkuWithoutMatchingPartialCodes() {
        val product = product()
        assertEquals(product.id, findProductByBarcode(listOf(product), "  sku-1  ")?.id)
        assertEquals(null, findProductByBarcode(listOf(product), "SKU"))
        assertEquals(null, findProductByBarcode(listOf(product), ""))
    }

    @Test
    fun initialPaymentPreviewShowsCorrectRemainingBalance() {
        assertEquals(0L, previewInitialPaymentCents(25_000L, "0"))
        assertEquals(10_000L, previewInitialPaymentCents(25_000L, "100"))
        assertEquals(15_000L, 25_000L - previewInitialPaymentCents(25_000L, "100" )!!)
        assertEquals(25_000L, previewInitialPaymentCents(25_000L, "300"))
    }

    @Test
    fun initialPaymentPreviewRejectsInvalidOrNegativeInput() {
        assertEquals(null, previewInitialPaymentCents(25_000L, "abc"))
        assertEquals(null, previewInitialPaymentCents(25_000L, "-10"))
        assertEquals(null, previewInitialPaymentCents(-1L, "10"))
    }
    @Test
    fun initialPaymentValidationRejectsAmountsAboveSaleTotal() {
        assertEquals(null, initialPaymentValidationError(25_000L, "250"))
        assertEquals("El abono inicial no puede superar el total de la venta.", initialPaymentValidationError(25_000L, "250.01"))
    }

    @Test
    fun initialPaymentValidationRejectsMalformedOrNegativeAmounts() {
        assertEquals("Introduce un abono válido y no negativo.", initialPaymentValidationError(25_000L, "abc"))
        assertEquals("Introduce un abono válido y no negativo.", initialPaymentValidationError(25_000L, "-1"))
        assertEquals("Introduce un abono válido y no negativo.", initialPaymentValidationError(25_000L, ""))
    }
}
