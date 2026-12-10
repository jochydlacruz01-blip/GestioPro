package com.gestiopro.app

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProductionIngredientDraftSaverTest {
    @Test
    fun recipeIngredientsSurviveSaveAndRestore() {
        val original = mutableStateListOf(
            ProductionIngredientDraft("milk-01", 1_500L),
            ProductionIngredientDraft("sugar-02", 250L)
        )
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = value is String
        }

        val saved = with(productionIngredientDraftsSaver) { with(scope) { save(original) } }
        assertNotNull(saved)
        val restored = productionIngredientDraftsSaver.restore(requireNotNull(saved))

        assertEquals(original.toList(), restored?.toList())
    }

    @Test
    fun invalidSavedIngredientEntriesAreIgnoredSafely() {
        val restored = productionIngredientDraftsSaver.restore(
            listOf("milk-01", "1500", "", "200", "sugar-02", "not-a-number")
        )

        assertEquals(
            listOf(ProductionIngredientDraft("milk-01", 1_500L)),
            restored?.toList()
        )
    }
}
