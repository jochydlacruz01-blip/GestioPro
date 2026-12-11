package com.gestiopro.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PageSizeRuntimeInstrumentedTest {
    @Test
    fun applicationProcessRunsWithSixteenKilobyteKernelPages() {
        // The general Android 16 suite uses a standard 4 KB image. This assertion
        // belongs to the dedicated Android 15 google_apis_ps16k runtime job.
        assumeTrue(
            "16 KB runtime assertion is exercised by the dedicated Android 15 16 KB image",
            Build.VERSION.SDK_INT == 35
        )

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
