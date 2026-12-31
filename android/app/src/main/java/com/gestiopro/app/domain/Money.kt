package com.gestiopro.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency

/**
 * Legacy two-decimal helpers.
 *
 * These methods intentionally retain their existing parsing and rounding
 * behavior because persisted ledgers and existing callers depend on cents.
 * International flows must use CurrencyAmount instead.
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

    /** Number of minor-unit decimal places defined by the ISO 4217 catalog. */
    fun fractionDigits(currencyCode: String): Int {
        require(currencyCode.matches(Regex("[A-Z]{3}"))) { "Código ISO 4217 no válido." }
        val currency = runCatching { Currency.getInstance(currencyCode) }.getOrNull()
            ?: throw IllegalArgumentException("Código de moneda ISO 4217 no soportado.")
        return currency.defaultFractionDigits.takeIf { it >= 0 }
            ?: throw IllegalArgumentException("La moneda no tiene una unidad menor estándar.")
    }

    fun isSupportedCurrency(currencyCode: String): Boolean =
        runCatching { fractionDigits(currencyCode); true }.getOrDefault(false)

    /** Existing ledgers store hundredths; other precisions remain disabled until migrated. */
    fun isCompatibleWithLegacyCentStorage(currencyCode: String): Boolean =
        runCatching { fractionDigits(currencyCode) == 2 }.getOrDefault(false)

    /**
     * Parses a user-entered amount exactly at the currency's ISO minor-unit
     * precision. No fractional minor unit is silently rounded or discarded.
     */
    fun amountFromDecimal(amount: String, currencyCode: String): CurrencyAmount {
        val parsed = amount.trim().replace(",", ".").toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Importe no válido.")
        require(parsed >= BigDecimal.ZERO) { "El importe no puede ser negativo." }
        val scale = fractionDigits(currencyCode)
        val exact = try {
            parsed.setScale(scale, RoundingMode.UNNECESSARY)
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("El importe supera la precisión permitida para $currencyCode.")
        }
        val minorUnits = try {
            exact.movePointRight(scale).longValueExact()
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("El importe supera el límite admitido.")
        }
        return CurrencyAmount(minorUnits, currencyCode)
    }

    fun amountToDecimal(amount: CurrencyAmount): String =
        BigDecimal.valueOf(amount.minorUnits, fractionDigits(amount.currencyCode)).toPlainString()

    /** Converts only with an explicit matching rate and rounds once at target precision. */
    fun convert(amount: CurrencyAmount, rate: ExchangeRate): CurrencyAmount {
        require(amount.currencyCode == rate.sourceCurrency) {
            "La moneda del importe no coincide con el origen de la tasa."
        }
        val sourceScale = fractionDigits(rate.sourceCurrency)
        val targetScale = fractionDigits(rate.targetCurrency)
        val targetMinorUnits = BigDecimal.valueOf(amount.minorUnits)
            .movePointLeft(sourceScale)
            .multiply(rate.rate)
            .movePointRight(targetScale)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        return CurrencyAmount(targetMinorUnits, rate.targetCurrency)
    }
}

/** An amount represented in the minor unit of its ISO 4217 currency. */
data class CurrencyAmount(
    val minorUnits: Long,
    val currencyCode: String
) {
    init {
        require(Money.isSupportedCurrency(currencyCode)) {
            "Código de moneda ISO 4217 no soportado."
        }
    }
}

/**
 * Explicit, auditable rate: one unit of sourceCurrency equals rate units
 * of targetCurrency. Rates are never downloaded or inferred by this model.
 */
data class ExchangeRate(
    val sourceCurrency: String,
    val targetCurrency: String,
    val rate: BigDecimal,
    val effectiveAt: String,
    val source: String
) {
    init {
        require(sourceCurrency != targetCurrency) {
            "Las monedas de origen y destino deben ser distintas."
        }
        require(Money.isSupportedCurrency(sourceCurrency) && Money.isSupportedCurrency(targetCurrency)) {
            "Código de moneda ISO 4217 no soportado."
        }
        require(rate > BigDecimal.ZERO) { "La tasa de cambio debe ser mayor que cero." }
        require(runCatching {
            java.time.LocalDate.parse(effectiveAt).toString() == effectiveAt
        }.getOrDefault(false)) {
            "La fecha de vigencia debe usar el formato ISO yyyy-MM-dd y ser válida."
        }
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
