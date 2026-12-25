package com.gestiopro.app

import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.CurrencyAmount
import com.gestiopro.app.domain.ExchangeRate
import com.gestiopro.app.domain.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import java.math.BigDecimal
import org.junit.Test

class MoneyTest {
    @Test fun decimalInputConvertsToExactCents() {
        assertEquals(12345L, Money.fromDecimal("123.45").value)
        assertThrows(IllegalArgumentException::class.java) { Money.fromDecimal("123.455") }
        assertEquals(12345L, Money.fromDecimal("123.4500").value)
        assertThrows(IllegalArgumentException::class.java) {
            Money.fromDecimal("92233720368547758.08")
        }
        assertEquals("123.45", Money.toDecimal(Cents(12345)))
    }

    @Test fun rejectsInvalidAndNegativeAmounts() {
        assertThrows(IllegalArgumentException::class.java) { Money.fromDecimal("abc") }
        assertThrows(IllegalArgumentException::class.java) { Money.fromDecimal("-1.00") }
    }
    
    @Test fun usesIso4217MinorUnitsInsteadOfAssumingTwoDecimals() {
        assertEquals(CurrencyAmount(123L, "JPY"), Money.amountFromDecimal("123", "JPY"))
        assertEquals(CurrencyAmount(12345L, "DOP"), Money.amountFromDecimal("123.45", "DOP"))
        assertEquals(CurrencyAmount(12345L, "KWD"), Money.amountFromDecimal("12.345", "KWD"))
        assertEquals("12.345", Money.amountToDecimal(CurrencyAmount(12345L, "KWD")))
    }

    @Test fun rejectsNegativeInternationalUserEnteredAmounts() {
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("-0.01", "USD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("-1", "JPY")
        }
        assertEquals(CurrencyAmount(100L, "USD"), Money.amountFromDecimal("1.00", "USD"))
    }

    @Test fun rejectsPrecisionBeyondIsoMinorUnitsAndLongOverflow() {
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.4", "JPY")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.2345", "KWD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("92233720368547758.08", "USD")
        }
        // Extra zeroes do not change the exact value and remain acceptable.
        assertEquals(CurrencyAmount(1230L, "KWD"), Money.amountFromDecimal("1.2300", "KWD"))
    }

    @Test fun exchangeRateRequiresCanonicalValidIsoDate() {
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-02-30", "Manual")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-2-3", "Manual")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-12-24T00:00:00", "Manual")
        }
        assertEquals(
            "2026-12-24",
            ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-12-24", "Manual").effectiveAt
        )
    }

    @Test fun convertsOnlyWithExplicitMatchingRateAndPreservesSourceAmount() {
        val original = CurrencyAmount(10_000L, "USD")
        val rate = ExchangeRate(
            sourceCurrency = "USD",
            targetCurrency = "DOP",
            rate = BigDecimal("60.00"),
            effectiveAt = "2026-12-24",
            source = "Tasa confirmada por el usuario"
        )

        val converted = Money.convert(original, rate)

        assertEquals(CurrencyAmount(600_000L, "DOP"), converted)
        assertEquals(CurrencyAmount(10_000L, "USD"), original)
    }

    @Test fun roundsOnceAtTargetCurrencyMinorUnitPrecision() {
        val rate = ExchangeRate("USD", "JPY", BigDecimal("150.5"), "2026-12-24", "Manual")
        assertEquals(CurrencyAmount(151L, "JPY"), Money.convert(CurrencyAmount(100L, "USD"), rate))
    }

    @Test fun rejectsInvalidRatesAndCurrencyMismatches() {
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal.ZERO, "2026-12-24", "Manual")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.convert(CurrencyAmount(100L, "EUR"),
                ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-12-24", "Manual"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.00", "XXX")
        }
    }
}
