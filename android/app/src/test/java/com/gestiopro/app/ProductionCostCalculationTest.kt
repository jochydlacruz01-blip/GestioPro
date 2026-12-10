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
}

