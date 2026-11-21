package com.gestiopro.app

import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyTest {
    @Test fun decimalInputConvertsToExactCents() {
        assertEquals(12345L, Money.fromDecimal("123.45").value)
        assertEquals(12346L, Money.fromDecimal("123.455").value)
        assertEquals("123.45", Money.toDecimal(Cents(12345)))
    }

    @Test fun rejectsInvalidAndNegativeAmounts() {
        assertThrows(IllegalArgumentException::class.java) { Money.fromDecimal("abc") }
        assertThrows(IllegalArgumentException::class.java) { Money.fromDecimal("-1.00") }
    }
}
