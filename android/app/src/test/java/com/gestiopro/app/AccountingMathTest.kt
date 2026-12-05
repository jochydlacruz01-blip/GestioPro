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
        calculateNetCashFlowCents(Long.MAX_VALUE, 0L, 0L, 1L)
    }
}
