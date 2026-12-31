package com.gestiopro.app

import com.gestiopro.app.data.local.BankAccountCurrency
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BankAccountCurrencyTest {
    @Test
    fun supportsCommonTwoDecimalIsoCurrencies() {
        listOf("DOP", "USD", "EUR", "GBP", "CAD", "MXN").forEach { code ->
            assertTrue("$code should be supported", BankAccountCurrency.isSupported(code))
        }
    }

    @Test
    fun rejectsCurrenciesWithZeroOrThreeFractionDigits() {
        assertFalse(BankAccountCurrency.isSupported("JPY"))
        assertFalse(BankAccountCurrency.isSupported("KWD"))
    }

    @Test
    fun rejectsUnknownAndMalformedCurrencyCodes() {
        listOf("", "US", "USDD", "ZZZ", "123").forEach { code ->
            assertFalse("Invalid code should be rejected: $code", BankAccountCurrency.isSupported(code))
        }
    }

    @Test
    fun normalizesCurrencyCodesAndProvidesDisplayNames() {
        assertTrue(BankAccountCurrency.isSupported(" eur "))
        val label = BankAccountCurrency.displayName("EUR")
        assertTrue(label.contains("EUR"))
    }

    @Test
    fun catalogContainsOnlyTwoDecimalCurrencies() {
        val currencies = BankAccountCurrency.supportedCurrencies()
        assertTrue(currencies.isNotEmpty())
        assertTrue(currencies.all { it.defaultFractionDigits == 2 })
        assertTrue(currencies.any { it.currencyCode == "EUR" })
    }
}
