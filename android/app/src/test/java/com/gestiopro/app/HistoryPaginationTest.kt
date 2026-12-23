package com.gestiopro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPaginationTest {
    @Test
    fun pagesCoverEveryLedgerEntryWithoutDuplicatesOrGaps() {
        val movements = (1..123).toList()
        val first = historyPage(movements, 0)
        val second = historyPage(movements, 1)
        val third = historyPage(movements, 2)

        assertEquals((1..50).toList(), first)
        assertEquals((51..100).toList(), second)
        assertEquals((101..123).toList(), third)
        assertEquals(movements, first + second + third)
        assertEquals(123, (first + second + third).distinct().size)
    }

    @Test
    fun newestFirstCashHistoryCanBePagedWithoutDroppingOlderEntries() {
        val newestFirst = (123 downTo 1).toList()

        assertEquals((123 downTo 74).toList(), historyPage(newestFirst, 0))
        assertEquals((73 downTo 24).toList(), historyPage(newestFirst, 1))
        assertEquals((23 downTo 1).toList(), historyPage(newestFirst, 2))
    }

    @Test
    fun pageBeyondEndIsEmptyAndInvalidArgumentsAreRejected() {
        assertTrue(historyPage((1..12).toList(), 1).isEmpty())
        assertTrue(runCatching { historyPage(listOf(1), -1) }.isFailure)
        assertTrue(runCatching { historyPage(listOf(1), 0, 0) }.isFailure)
    }
}
