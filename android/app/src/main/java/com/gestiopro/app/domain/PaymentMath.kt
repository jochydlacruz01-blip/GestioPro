package com.gestiopro.app.domain

/**
 * Money values are represented as integer cents to avoid binary floating-point
 * errors in balances and payment validation.
 */
@JvmInline
value class Cents(val value: Long) {
    operator fun plus(other: Cents) = Cents(value + other.value)
    operator fun minus(other: Cents) = Cents(value - other.value)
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
    val remaining = total.value - alreadyPaid.value
    if (remaining < 0 || amount.value > remaining) return PaymentValidation.Overpayment
    val newPaid = alreadyPaid + amount
    return PaymentValidation.Accepted(PaymentResult(newPaid, total - newPaid))
}
