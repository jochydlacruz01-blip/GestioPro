package com.gestiopro.app.domain

/**
 * Money values are represented as integer cents to avoid binary floating-point
 * errors in balances and payment validation.
 */
@JvmInline
value class Cents(val value: Long) {
    operator fun plus(other: Cents) = Cents(Math.addExact(value, other.value))
    operator fun minus(other: Cents) = Cents(Math.subtractExact(value, other.value))
}

data class PaymentResult(
    val newPaid: Cents,
    val remaining: Cents
)

sealed interface PaymentValidation {
    data class Accepted(val result: PaymentResult) : PaymentValidation
    data object InvalidAmount : PaymentValidation
    data object Overpayment : PaymentValidation
}

/** Validates a payment without mutating the original document. */
fun applyPayment(total: Cents, alreadyPaid: Cents, amount: Cents): PaymentValidation {
    if (total.value < 0 || alreadyPaid.value < 0 || amount.value <= 0) {
        return PaymentValidation.InvalidAmount
    }
    if (alreadyPaid.value > total.value) return PaymentValidation.Overpayment
    val remaining = total.value - alreadyPaid.value
    if (amount.value > remaining) return PaymentValidation.Overpayment
    return try {
        val newPaid = alreadyPaid + amount
        PaymentValidation.Accepted(PaymentResult(newPaid, total - newPaid))
    } catch (_: ArithmeticException) {
        PaymentValidation.InvalidAmount
    }
}
