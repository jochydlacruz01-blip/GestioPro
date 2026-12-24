package com.gestiopro.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Explicit conversion at UI/import boundaries. All persisted calculations use cents.
 * More than two decimal places are rounded HALF_UP to the nearest cent.
 */
object Money {
    fun fromDecimal(amount: String): Cents {
        val parsed = amount.trim().replace(",", ".").toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Importe no válido.")
        require(parsed >= BigDecimal.ZERO) { "El importe no puede ser negativo." }
        val cents = parsed.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
        return Cents(cents)
    }

    fun toDecimal(cents: Cents): String =
        BigDecimal.valueOf(cents.value, 2).setScale(2, RoundingMode.UNNECESSARY).toPlainString()
}


/**
 * Monetary value stored in the ISO 4217 minor unit of [currencyCode].
 * The code is retained with the amount so values in different currencies
 * cannot be treated as interchangeable by conversion APIs.
 */
data class CurrencyAmount(
    val minorUnits: Long,
    val currencyCode: String
) {
    init {
        require(currencyCode.matches(Regex("[A-Z]{3}"))) { "Código ISO 4217 no válido." }
        require(Money.fractionDigits(currencyCode) >= 0) { "Moneda ISO 4217 no soportada." }
    }
}

/**
 * Explicit, auditable rate: one unit of [sourceCurrency] equals [rate]
 * units of [targetCurrency]. Rates are never fetched or inferred here.
 */
data class ExchangeRate(
    val sourceCurrency: String,
    val targetCurrency: String,
    val rate: BigDecimal,
    val effectiveAt: String,
    val source: String
) {
    init {
        require(sourceCurrency != targetCurrency) { "Las monedas de origen y destino deben ser distintas." }
        require(Money.isSupportedCurrency(sourceCurrency) && Money.isSupportedCurrency(targetCurrency)) {
            "Código de moneda ISO 4217 no soportado."
        }
        require(rate > BigDecimal.ZERO) { "La tasa de cambio debe ser mayor que cero." }
        require(effectiveAt.isNotBlank()) { "La fecha de vigencia de la tasa es obligatoria." }
        require(source.isNotBlank()) { "Debe indicarse el origen de la tasa." }
    }

    companion object {
        fun fromDecimal(
            sourceCurrency: String,
            targetCurrency: String,
            rate: String,
            effectiveAt: String,
            source: String
        ): ExchangeRate {
            val parsed = rate.trim().replace(",", ".").toBigDecimalOrNull()
                ?: throw IllegalArgumentException("Tasa de cambio no válida.")
            return ExchangeRate(sourceCurrency, targetCurrency, parsed, effectiveAt, source)
        }
    }
}

/** ISO 4217-aware helpers. Existing two-decimal Cents APIs remain unchanged. */
fun Money.CompanionNotUsed() = Unit
