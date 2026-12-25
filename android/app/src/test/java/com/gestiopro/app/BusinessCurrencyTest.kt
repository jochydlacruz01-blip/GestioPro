package com.gestiopro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.Currency

class BusinessCurrencyTest {
    private val originalLocale = Locale.getDefault()
    private fun useDominicanLocale() { Locale.setDefault(Locale("es", "DO")) }
    @Test
    fun supportsDominicanPesoAndUsDollarSymbols() {
        try {
            useDominicanLocale()
            BusinessCurrency.code = "DOP"
            assertEquals("RD$", BusinessCurrency.symbol())

            BusinessCurrency.code = "USD"
            assertEquals("US$", BusinessCurrency.symbol())
        } finally {
            BusinessCurrency.code = "DOP"
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun currencyPickerSearchMatchesIsoCodeNameAndAccents() {
        val spanish = Locale("es", "DO")
        val usDollar = Currency.getInstance("USD")
        assertTrue(currencyMatchesSearch(usDollar, "USD", spanish))
        assertTrue(currencyMatchesSearch(usDollar, "usd", spanish))
        assertTrue(currencyMatchesSearch(usDollar, "dolar estadounidense", spanish))
        assertTrue(currencyMatchesSearch(usDollar, "dólar", spanish))
        assertTrue(currencyMatchesSearch(usDollar, usDollar.getSymbol(spanish), spanish))
        assertTrue(currencyMatchesSearch(usDollar, "Estados Unidos", spanish, setOf("Estados Unidos", "Canadá")))
        assertTrue(!currencyMatchesSearch(usDollar, "República Dominicana", spanish, setOf("Estados Unidos", "Canadá")))
        assertTrue(currencyMatchesSearch(Currency.getInstance("DOP"), "República Dominicana", spanish, setOf("República Dominicana")))
        assertTrue(currencyMatchesSearch(usDollar, "  ", spanish))
        assertTrue(!currencyMatchesSearch(usDollar, "JPY", spanish))
    }

    @Test
    fun formatsBothCurrenciesWithTwoFractionDigits() {
        try {
            useDominicanLocale()
            BusinessCurrency.code = "DOP"
            val pesos = BusinessCurrency.format(12345L)
            assertTrue(pesos.startsWith("RD$ "))
            assertTrue(pesos.matches(Regex(".*\\d[.,]\\d{2}$")))

            BusinessCurrency.code = "USD"
            val dollars = BusinessCurrency.format(12345L)
            assertTrue(dollars.startsWith("US$ "))
            assertTrue(dollars.matches(Regex(".*\\d[.,]\\d{2}$")))
        } finally {
            BusinessCurrency.code = "DOP"
            Locale.setDefault(originalLocale)
        }
    }
    @Test
    fun formatsLongAmountsWithoutLosingCentPrecision() {
        try {
            useDominicanLocale()
            BusinessCurrency.code = "USD"
            val formatted = BusinessCurrency.format(Long.MAX_VALUE)

            assertTrue(formatted.startsWith("US$ "))
            assertTrue(formatted.endsWith("07"))
            assertEquals(Long.MAX_VALUE.toString(), formatted.filter { it.isDigit() })
        } finally {
            BusinessCurrency.code = "DOP"
            Locale.setDefault(originalLocale)
        }
    }

}
