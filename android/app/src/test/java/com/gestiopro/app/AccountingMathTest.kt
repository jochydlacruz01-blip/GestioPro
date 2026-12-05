package com.gestiopro.app

import com.gestiopro.app.domain.calculateNetCashFlowCents
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountingMathTest {
    @Test
    fun netCashFlowSubtractsRefundsSupplierPaymentsAndExpenses() {
        assertEquals(63800L, calculateNetCashFlowCents(100000L, 1200L, 30000L, 5000L))
    }

    @Test
    fun netCashFlowCanBeNegative() {
        assertEquals(-2300L, calculateNetCashFlowCents(1000L, 300L, 2500L, 500L))
    }

    @Test(expected = ArithmeticException::class)
    fun netCashFlowRejectsOverflow() {
        calculateNetCashFlowCents(0L, Long.MAX_VALUE, 1L, 1L)
    }
}
