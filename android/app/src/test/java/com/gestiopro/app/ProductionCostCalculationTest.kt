package com.gestiopro.app

import org.junit.Assert.assertEquals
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
}
