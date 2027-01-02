package com.gestiopro.app

import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.CurrencyAmount
import com.gestiopro.app.domain.ExchangeRate
import com.gestiopro.app.domain.Money
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyInternationalTest {
    @Test
    fun legacyCentParserRetainsItsExistingRoundingBehavior() {
        assertEquals(12_346L, Money.fromDecimal("123.455").value)
        assertEquals("123.45", Money.toDecimal(Cents(12_345L)))
    }

    @Test
    fun parsesIsoCurrenciesUsingTheirOwnMinorUnitPrecision() {
        assertEquals(CurrencyAmount(123L, "JPY"), Money.amountFromDecimal("123", "JPY"))
        assertEquals(CurrencyAmount(12_345L, "DOP"), Money.amountFromDecimal("123.45", "DOP"))
        assertEquals(CurrencyAmount(12_345L, "KWD"), Money.amountFromDecimal("12.345", "KWD"))
        assertEquals("12.345", Money.amountToDecimal(CurrencyAmount(12_345L, "KWD")))
    }

    @Test
    fun rejectsAmountsWithPrecisionBeyondCurrencyMinorUnit() {
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.4", "JPY")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.2345", "KWD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("-0.01", "USD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.amountFromDecimal("1.00", "XXX")
        }
    }

    @Test
    fun acceptsExtraTrailingZeroesWithoutChangingExactValue() {
        assertEquals(CurrencyAmount(1_230L, "KWD"), Money.amountFromDecimal("1.2300", "KWD"))
    }

    @Test
    fun convertsOnlyWithExplicitMatchingRateAndPreservesOriginalAmount() {
        val original = CurrencyAmount(10_000L, "USD")
        val rate = ExchangeRate(
            sourceCurrency = "USD",
            targetCurrency = "DOP",
            rate = BigDecimal("60.00"),
            effectiveAt = "2026-12-30",
            source = "Tasa confirmada"
        )

        assertEquals(CurrencyAmount(600_000L, "DOP"), Money.convert(original, rate))
        assertEquals(CurrencyAmount(10_000L, "USD"), original)
    }

    @Test
    fun roundsOnceUsingTheTargetCurrencyPrecision() {
        val rate = ExchangeRate("USD", "JPY", BigDecimal("150.5"), "2026-12-30", "Manual")
        assertEquals(
            CurrencyAmount(151L, "JPY"),
            Money.convert(CurrencyAmount(100L, "USD"), rate)
        )
    }

    @Test
    fun rejectsInvalidRatesDatesAndCurrencyMismatches() {
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal.ZERO, "2026-12-30", "Manual")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-02-30", "Manual")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Money.convert(
                CurrencyAmount(100L, "EUR"),
                ExchangeRate("USD", "DOP", BigDecimal("60"), "2026-12-30", "Manual")
            )
        }
    }

    @Test
    fun keepsLegacyLedgersRestrictedToTwoDecimalCurrencies() {
        assertEquals(true, Money.isCompatibleWithLegacyCentStorage("DOP"))
        assertEquals(true, Money.isCompatibleWithLegacyCentStorage("USD"))
        assertEquals(false, Money.isCompatibleWithLegacyCentStorage("JPY"))
        assertEquals(false, Money.isCompatibleWithLegacyCentStorage("KWD"))
    }
}
