package com.gestiopro.app

import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateOperatingResultCents
import com.gestiopro.app.domain.calculateProportionalAmountCents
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

    @Test
    fun supplierRefundsIncreaseNetCashFlow() {
        assertEquals(2_500L, calculateNetCashFlowCents(0L, 0L, 5_000L, 0L, 7_500L))
    }

    @Test
    fun netCashFlowAcceptsSignedNetCollectionPaymentAndExpenseReversals() {
        assertEquals(-5_000L, calculateNetCashFlowCents(-5_000L, 0L, 0L, 0L))
        assertEquals(5_000L, calculateNetCashFlowCents(0L, 0L, -5_000L, 0L))
        assertEquals(5_000L, calculateNetCashFlowCents(0L, 0L, 0L, -5_000L))
    }

    @Test
    fun proportionalReturnAmountUsesHalfUpCentsAndRejectsExcessQuantity() {
        assertEquals(2_250L, calculateProportionalAmountCents(4_500L, 1_000L, 500L))
        assertEquals(3L, calculateProportionalAmountCents(5L, 2L, 1L))
        assertEquals(4_500L, calculateProportionalAmountCents(4_500L, 1_000L, 1_000L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun proportionalReturnCannotExceedOriginalQuantity() {
        calculateProportionalAmountCents(4_500L, 1_000L, 1_001L)
    }

    @Test
    fun operatingResultSubtractsRecordedExpensesFromGrossProfit() {
        assertEquals(30_000L, calculateOperatingResultCents(35_000L, 5_000L))
        assertEquals(-2_000L, calculateOperatingResultCents(3_000L, 5_000L))
    }

    @Test(expected = ArithmeticException::class)
    fun netCashFlowRejectsOverflow() {
        calculateNetCashFlowCents(0L, Long.MAX_VALUE, 1L, 1L)
    }
}
