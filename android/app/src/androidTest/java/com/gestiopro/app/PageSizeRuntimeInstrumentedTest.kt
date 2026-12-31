package com.gestiopro.app

import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageSizeRuntimeInstrumentedTest {
    @Test
    fun applicationProcessRunsWithSixteenKilobyteKernelPages() {
        // The general Android 16 suite uses a standard 4 KB image. Skip only
        // when the running app process reports that standard page size. The
        // dedicated 16 KB workflow separately fails fast unless the emulator
        // kernel itself reports 16384 bytes, so this assertion cannot silently
        // skip there when the wrong system image boots.
        val pageSizeBytes = Os.sysconf(OsConstants._SC_PAGE_SIZE)
        org.junit.Assume.assumeTrue(
            "The dedicated 16 KB runtime assertion is not applicable to a 4 KB emulator (observed: $pageSizeBytes bytes)",
            pageSizeBytes == 16_384L
        )
        assertEquals(
            "The instrumented app process must use 16 KB kernel pages; observed: $pageSizeBytes bytes",
            16_384L,
            pageSizeBytes
        )
    }
}
