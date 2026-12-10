package com.gestiopro.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PageSizeRuntimeInstrumentedTest {
    @Test
    fun applicationProcessRunsWithSixteenKilobyteKernelPages() {
        val pageSize = File("/proc/self/smaps").useLines { lines ->
            lines.firstOrNull { it.startsWith("KernelPageSize:") }
                ?.substringAfter(":")
                ?.trim()
        }
        assertEquals(
            "The instrumented app process must use a 16 KB kernel page size; observed: $pageSize",
            "16 kB",
            pageSize
        )
    }
}
