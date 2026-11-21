package com.gestiopro.app

import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.PaymentValidation
import com.gestiopro.app.domain.applyPayment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentMathTest {
    @Test
    fun partialPaymentReducesBalanceExactly() {
        val result = applyPayment(Cents(10_000), Cents(2_500), Cents(1_250))
        assertTrue(result is PaymentValidation.Accepted)
        val accepted = (result as PaymentValidation.Accepted).result
        assertEquals(3_750L, accepted.newPaid.value)
        assertEquals(6_250L, accepted.remaining.value)
    }

    @Test
    fun exactPaymentClosesBalance() {
        val result = applyPayment(Cents(9_999), Cents(4_999), Cents(5_000))
        assertTrue(result is PaymentValidation.Accepted)
        assertEquals(0L, (result as PaymentValidation.Accepted).result.remaining.value)
    }

    @Test
    fun overpaymentIsRejected() {
        assertEquals(
            PaymentValidation.Overpayment,
            applyPayment(Cents(1_000), Cents(900), Cents(101))
        )
    }

    @Test
    fun zeroOrNegativePaymentIsRejected() {
        assertEquals(PaymentValidation.InvalidAmount, applyPayment(Cents(1_000), Cents(0), Cents(0)))
        assertEquals(PaymentValidation.InvalidAmount, applyPayment(Cents(1_000), Cents(0), Cents(-1)))
    }
}
