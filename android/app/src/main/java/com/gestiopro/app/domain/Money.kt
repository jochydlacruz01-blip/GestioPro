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
