package com.gestiopro.app

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.gestiopro.app.data.local.PeriodProfit
import com.gestiopro.app.data.local.PeriodReport
import com.gestiopro.app.data.local.ReportTransactionRow
import com.gestiopro.app.data.local.TransactionCurrencyEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPdfExportInstrumentedTest {
    @Test
    fun reportWriterCreatesReadablePdfWithSummaryAndAllPagedTransactions() = runBlocking {
        val context = IsolatedInstrumentedContext(ApplicationProvider.getApplicationContext<Context>())
        val file = File(context.cacheDir, "report-export-instrumented-test.pdf")
        val rows = (0 until 7).map { index ->
            ReportTransactionRow(
                occurredAt = "2026-12-19T10:0$index:00",
                operationType = "Venta",
                referenceId = "SALE-QA-$index",
                counterparty = "Cliente QA $index",
                details = "Producto QA $index: 1 unidad",
                amountCents = 10_000L + index,
                cashImpactCents = 5_000L,
                balanceImpactCents = 5_000L + index,
                status = "Registrada"
            )
        }
        val requestedOffsets = mutableListOf<Int>()
        try {
            file.outputStream().use { output ->
                writePeriodReportPdf(
                    outputStream = output,
                    selectedStartDate = "2026-12-01",
                    selectedEndDate = "2026-12-19",
                    report = PeriodReport(
                        salesCents = 70_000L,
                        collectionsCents = 35_000L,
                        purchasesCents = 20_000L,
                        supplierPaymentsCents = 10_000L,
                        expensesCents = 2_000L,
                        refundsCents = 0L,
                        receivablesCents = 35_000L,
                        payablesCents = 10_000L
                    ),
                    profit = PeriodProfit(grossProfitCents = 30_000L, profitReliable = true),
                    currencyCode = "DOP",
                    money = { cents ->
                        "RD$ " + java.math.BigDecimal.valueOf(cents, 2)
                            .setScale(2, java.math.RoundingMode.UNNECESSARY)
                            .toPlainString()
                    },
                    currencyMetadata = listOf(
                        TransactionCurrencyEntity("SALE", "sale-usd", "USD", "2026-12-03T10:00:00", 12_345L),
                        TransactionCurrencyEntity("SALE_PAYMENT", "payment-usd", "USD", "2026-12-04T10:00:00", 5_000L)
                    ),
                    transactionPage = { limit, offset ->
                        requestedOffsets += offset
                        rows.drop(offset).take(limit)
                    }
                )
            }

            assertTrue("El archivo PDF debe contener bytes.", file.length() > 100L)
            assertEquals("El paginador debe solicitar las dos páginas con datos; la última página parcial confirma el final sin una consulta vacía adicional.", listOf(0, 6), requestedOffsets)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertEquals("Debe incluir resumen y dos páginas de detalle.", 3, renderer.pageCount)
                    renderer.openPage(0).use { summaryPage ->
                        assertEquals(595, summaryPage.width)
                        assertEquals(842, summaryPage.height)
                    }
                }
            }
        } finally {
            file.delete()
            context.cleanup()
        }
    }
}
