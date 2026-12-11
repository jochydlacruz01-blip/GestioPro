package com.gestiopro.app

import android.os.Build
import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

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

        // Read the page size from the running app process using Android's
        // documented system configuration API. The first smaps mapping can
        // report a mapping-specific value and is not the process-wide API.
        val pageSizeBytes = Os.sysconf(OsConstants._SC_PAGE_SIZE)
        assertEquals(
            "The instrumented app process must use 16 KB kernel pages; observed: $pageSizeBytes bytes",
            16_384L,
            pageSizeBytes
        )
    }
}
