package com.gestiopro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionCostCalculationTest {
    @Test
    fun repeatedIngredientQuantitiesAreCombinedBeforeRounding() {
        // Each line alone rounds to zero cents; together they round to one cent.
        val total = calculateProductionIngredientCost(
            listOf(
                Triple("sugar", 50L, 5L),
                Triple("sugar", 50L, 5L)
            )
        )

        assertEquals(1L, total)
    }

    @Test
    fun differentIngredientsAreRoundedSeparatelyLikeTheDatabase() {
        val total = calculateProductionIngredientCost(
            listOf(
                Triple("sugar", 50L, 5L),
                Triple("milk", 50L, 10L),
                Triple("sugar", 50L, 5L)
            )
        )

        assertEquals(2L, total)
    }

    @Test
    fun largeRepeatedIngredientQuantityUsesExactArithmetic() {
        val total = calculateProductionIngredientCost(
            listOf(
                Triple("flour", 12_345L, 1_250L),
                Triple("flour", 12_345L, 750L)
            )
        )

        assertEquals(24_690L, total)
    }

    @Test
    fun productionQuantityAcceptsCommaAndUpToThreeDecimals() {
        assertEquals(1_250L, parseProductionQuantity("1,25", "cantidad fabricada"))
        assertEquals(2_500L, parseProductionQuantity("2.500", "cantidad utilizada del ingrediente"))
    }

    @Test
    fun invalidProductionQuantityNamesTheFieldThatMustBeCorrected() {
        try {
            parseProductionQuantity("1.2345", "cantidad fabricada")
            throw AssertionError("Se esperaba una validación de cantidad")
        } catch (failure: IllegalArgumentException) {
            assertTrue(failure.message.orEmpty().contains("cantidad fabricada"))
        }
    }

    @Test
    fun additionalProductionCostAcceptsCommaAndTwoDecimals() {
        assertEquals(125L, parseProductionMoney("1,25"))
        assertEquals(250L, parseProductionMoney("2.50"))
    }

    @Test
    fun additionalProductionCostRejectsMoreThanTwoDecimals() {
        try {
            parseProductionMoney("1.234")
            throw AssertionError("Se esperaba una validación de importe")
        } catch (failure: IllegalArgumentException) {
            assertTrue(failure.message.orEmpty().contains("importe válido"))
        }
    }
    @Test
    fun productionProfitEstimateRequiresMatchingVerifiedCurrencies() {
        assertTrue(productionProfitCurrenciesMatch("DOP", "DOP"))
        assertTrue(productionProfitCurrenciesMatch("usd", "USD"))
        assertTrue(!productionProfitCurrenciesMatch("DOP", "USD"))
        assertTrue(!productionProfitCurrenciesMatch(null, "USD"))
        assertTrue(!productionProfitCurrenciesMatch("DOP", null))
    }

    @Test
    fun productionMoneyFormattingKeepsTheVerifiedIsoCurrency() {
        val formatted = formatProductionMoney(12_345L, "USD")

        assertTrue(formatted.contains("123.45") || formatted.contains("123,45"))
        assertTrue(formatted.endsWith("(USD)"))
    }

    @Test
    fun productionMoneyFormattingDoesNotGuessAnUnknownCurrency() {
        val formatted = formatProductionMoney(12_345L, null)

        assertTrue(formatted.startsWith("Moneda no identificada"))
        assertTrue(formatted.contains("123.45") || formatted.contains("123,45"))
    }

    @Test
    fun productionUnitCostIsCalculatedSeparatelyFromSalePrice() {
        assertEquals(250L, calculateProductionUnitCostCents(totalCostCents = 1_000L, quantityMilliUnits = 4_000L))
        assertEquals(1_000L, calculateProductionSalePriceCents(unitCostCents = 1_000L, marginBasisPoints = 0L))
        assertEquals(1_250L, calculateProductionSalePriceCents(unitCostCents = 1_000L, marginBasisPoints = 2_500L))
    }

    @Test
    fun productionMarginAcceptsCommaAndRejectsNegativeOrExcessPrecision() {
        assertEquals(2_500L, parseProductionPercent("25,00"))
        assertEquals(0L, parseProductionPercent("0"))
        try {
            parseProductionPercent("-5")
            throw AssertionError("Se esperaba una validación de margen")
        } catch (failure: IllegalArgumentException) {
            assertTrue(failure.message.orEmpty().contains("margen válido"))
        }
        try {
            parseProductionPercent("10.123")
            throw AssertionError("Se esperaba una validación de precisión")
        } catch (failure: IllegalArgumentException) {
            assertTrue(failure.message.orEmpty().contains("margen válido"))
        }
    }

}
