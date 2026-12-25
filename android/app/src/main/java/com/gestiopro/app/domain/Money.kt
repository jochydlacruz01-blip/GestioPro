package com.gestiopro.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency

/**
 * Legacy two-decimal helpers. Existing persisted Cents values remain unchanged.
 * New international values use CurrencyAmount and the ISO 4217 minor-unit scale.
 */
object Money {
    fun fromDecimal(amount: String): Cents {
        val parsed = amount.trim().replace(",", ".").toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Importe no válido.")
        require(parsed >= BigDecimal.ZERO) { "El importe no puede ser negativo." }
        val exact = try {
            parsed.setScale(2, RoundingMode.UNNECESSARY)
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("El importe no puede tener fracciones menores que un centavo.")
        }
        val cents = try {
            exact.movePointRight(2).longValueExact()
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("El importe supera el límite admitido.")
        }
        return Cents(cents)
    }

    fun toDecimal(cents: Cents): String =
        BigDecimal.valueOf(cents.value, 2).setScale(2, RoundingMode.UNNECESSARY).toPlainString()

    /** Number of minor-unit decimal places defined by the runtime ISO 4217 catalog. */
    fun fractionDigits(currencyCode: String): Int {
        require(currencyCode.matches(Regex("[A-Z]{3}"))) { "Código ISO 4217 no válido." }
        val currency = runCatching { Currency.getInstance(currencyCode) }.getOrNull()
            ?: throw IllegalArgumentException("Código de moneda ISO 4217 no soportado.")
        return currency.defaultFractionDigits.takeIf { it >= 0 }
            ?: throw IllegalArgumentException("La moneda no tiene una unidad menor estándar.")
    }

    fun isSupportedCurrency(currencyCode: String): Boolean =
        runCatching { fractionDigits(currencyCode); true }.getOrDefault(false)

    /**
     * Current Room ledgers store hundredths. Do not enable zero- or three-decimal
     * currencies in those flows until their persisted amounts are migrated.
     */
    fun isCompatibleWithLegacyCentStorage(currencyCode: String): Boolean =
        runCatching { fractionDigits(currencyCode) == 2 }.getOrDefault(false)

    fun amountFromDecimal(amount: String, currencyCode: String): CurrencyAmount {
        val parsed = amount.trim().replace(",", ".").toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Importe no válido.")
        require(parsed >= BigDecimal.ZERO) { "El importe no puede ser negativo." }
        val scale = fractionDigits(currencyCode)
        // Never silently discard a fractional minor unit. Trailing zeroes are
        // harmless, but any non-zero precision beyond ISO 4217 is rejected.
        val exact = try {
            parsed.setScale(scale, RoundingMode.UNNECESSARY)
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException(
                "El importe supera la precisión permitida para $currencyCode."
            )
        }
        val minor = try {
            exact.movePointRight(scale).longValueExact()
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("El importe supera el límite admitido.")
        }
        return CurrencyAmount(minor, currencyCode)
    }

    fun amountToDecimal(amount: CurrencyAmount): String =
        BigDecimal.valueOf(amount.minorUnits, fractionDigits(amount.currencyCode)).toPlainString()

    /**
     * Converts only with a caller-supplied, matching rate. Rounding occurs once
     * at the target currency's ISO 4217 minor-unit precision.
     */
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

/** Amount stored in the minor unit defined for its ISO 4217 currency. */
data class CurrencyAmount(
    val minorUnits: Long,
    val currencyCode: String
) {
    init {
        require(Money.isSupportedCurrency(currencyCode)) { "Código de moneda ISO 4217 no soportado." }
    }
}

/**
 * Explicit, auditable rate: one unit of sourceCurrency equals rate units
 * of targetCurrency. This model never downloads or infers rates.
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
