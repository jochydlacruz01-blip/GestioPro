package com.gestiopro.app

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.gestiopro.app.data.local.PeriodProfit
import com.gestiopro.app.data.local.PeriodClosingCurrencyBreakdownEntity
import com.gestiopro.app.data.local.PeriodReport
import com.gestiopro.app.data.local.ReportTransactionRow
import com.gestiopro.app.data.local.TransactionCurrencyEntity
import com.gestiopro.app.data.local.currencyDetails
import com.gestiopro.app.data.local.hasMoreReportPages
import com.gestiopro.app.data.local.periodCashBreakdown
import com.gestiopro.app.data.local.periodCurrencyBreakdownLines
import com.gestiopro.app.data.local.wrapPdfReportText
import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateOperatingResultCents
import java.io.OutputStream
import java.math.BigDecimal

/**
 * Writes the same paginated PDF used by the Reports screen.
 * The page provider keeps database reads bounded and lets instrumentation verify the real PDF.
 */
internal suspend fun writePeriodReportPdf(
    outputStream: OutputStream,
    selectedStartDate: String,
    selectedEndDate: String,
    report: PeriodReport,
    profit: PeriodProfit,
    currencyCode: String,
    money: (Long) -> String,
    currencyMetadata: List<TransactionCurrencyEntity> = emptyList(),
    closingCurrencySnapshot: List<PeriodClosingCurrencyBreakdownEntity>? = null,
    transactionPage: suspend (limit: Int, offset: Int) -> List<ReportTransactionRow>
) {
    val document = PdfDocument()
    try {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            color = android.graphics.Color.BLACK
        }
        val summaryPage = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        var y = 64f
        summaryPage.canvas.drawText("PrimordiaSyn - Reporte del período", 40f, y, paint)
        paint.textSize = 11f
        y += 30f
        summaryPage.canvas.drawText("Período: $selectedStartDate al $selectedEndDate", 40f, y, paint)
        y += 34f
        val currencyRows = periodCurrencyBreakdownLines(currencyMetadata, closingCurrencySnapshot)
            .groupBy { it.currencyCode }
            .toSortedMap()
            .map { (code, entries) ->
                val details = entries.joinToString(" · ") { row ->
                    val original = if (row.originalAmount == "NO DISPONIBLE") {
                        "importe original no disponible"
                    } else "${row.originalAmount} $code"
                    val base = if (row.baseAmount == "NO DISPONIBLE" || row.baseCurrencyCode.isBlank()) {
                        "equivalente base no disponible"
                    } else "${row.baseAmount} ${row.baseCurrencyCode}"
                    "${row.operationType}: $original · $base · ${row.recordCount} registro(s), ${row.knownAmountCount} con importe conocido"
                }
                "Moneda original $code · $details" to ""
            }
        val rows = listOf(
            "Ventas netas" to money(report.salesCents),
            "Cobros recibidos" to money(report.collectionsCents),
            "Compras netas (después de devoluciones)" to money(report.purchasesCents),
            "Pagos a proveedores" to money(report.supplierPaymentsCents),
            "Reembolsos de proveedores" to money(report.supplierRefundsCents),
            "Gastos operativos" to money(report.expensesCents),
            "Reembolsos a clientes" to money(report.refundsCents)
        ) + periodCashBreakdown(report).map { (label, cents) -> label to money(cents) } + listOf(
            "Flujo neto de caja" to money(calculateNetCashFlowCents(
                report.cashCollectionsCents, report.cashRefundsCents,
                report.cashSupplierPaymentsCents, report.cashExpensesCents,
                report.cashSupplierRefundsCents
            )),
            "Saldo inicial de caja" to if (report.cashOpeningConfigured) money(report.cashOpeningBalanceCents) else "No configurado",
            "Efectivo disponible" to if (report.cashOpeningConfigured) money(report.cashAvailableCents) else "No configurado",
            "Utilidad bruta estimada" to if (profit.profitReliable) money(profit.grossProfitCents) else "No disponible",
            "Resultado después de gastos registrados" to if (profit.profitReliable) money(calculateOperatingResultCents(profit.grossProfitCents, report.expensesCents)) else "No disponible",
            "Saldo por cobrar al cierre del período" to money(report.receivablesCents),
            "Saldo por pagar al cierre del período" to money(report.payablesCents)
        ) + currencyRows
        rows.forEach { (label, value) ->
            val labelLines = wrapPdfReportText(label, 330f) { paint.measureText(it) }
            val valueLines = wrapPdfReportText(value, 140f) { paint.measureText(it) }
            val lineCount = maxOf(labelLines.size, valueLines.size, 1)
            repeat(lineCount) { lineIndex ->
                labelLines.getOrNull(lineIndex)?.let { line ->
                    summaryPage.canvas.drawText(line, 40f, y + lineIndex * 14f, paint)
                }
                valueLines.getOrNull(lineIndex)?.let { line ->
                    summaryPage.canvas.drawText(line, 555f - paint.measureText(line), y + lineIndex * 14f, paint)
                }
            }
            y += lineCount * 14f + 10f
        }
        y += 18f
        paint.textSize = 9f
        summaryPage.canvas.drawText("El resultado tras gastos no incluye impuestos ni costos no registrados.", 40f, y, paint)
        summaryPage.canvas.drawText("Los saldos por cobrar y pagar corresponden al cierre del último día seleccionado.", 40f, y + 14f, paint)
        document.finishPage(summaryPage)

        var offset = 0
        var pageNumber = 2
        while (true) {
            val pageRows = transactionPage(6, offset)
            if (pageRows.isEmpty()) break
            var detailPage = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            var detailCanvas = detailPage.canvas
            var rowY = 112f
            fun drawDetailHeader() {
                paint.textSize = 13f
                detailCanvas.drawText("PrimordiaSyn - Detalle de operaciones", 40f, 55f, paint)
                paint.textSize = 9f
                detailCanvas.drawText("Período: $selectedStartDate al $selectedEndDate · Página $pageNumber", 40f, 75f, paint)
            }
            drawDetailHeader()
            fun startNextDetailPage() {
                document.finishPage(detailPage)
                pageNumber++
                detailPage = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                detailCanvas = detailPage.canvas
                rowY = 112f
                drawDetailHeader()
            }
            fun ensureDetailSpace(height: Float) {
                if (rowY + height > 790f) startNextDetailPage()
            }
            fun drawWrappedText(value: String) {
                wrapPdfReportText(value, 515f) { paint.measureText(it) }.forEach { line ->
                    ensureDetailSpace(12f)
                    detailCanvas.drawText(line, 40f, rowY, paint)
                    rowY += 12f
                }
            }
            pageRows.forEach { operation ->
                paint.textSize = 9f
                ensureDetailSpace(30f)
                drawWrappedText("${operation.occurredAt.take(16)} · ${operation.operationType} · ${operation.referenceId}")
                rowY += 2f
                drawWrappedText("${operation.counterparty} · ${currencyDetails(operation.details, currencyCode)}")
                rowY += 3f
                drawWrappedText(
                    "Importe ${money(operation.amountCents)} · Caja ${money(operation.cashImpactCents)} · Saldo/ajuste ${money(operation.balanceImpactCents)} · ${operation.status}"
                )
                rowY += 14f
            }
            document.finishPage(detailPage)
            pageNumber++
            offset = Math.addExact(offset, pageRows.size)
            if (!hasMoreReportPages(pageRows.size, 6)) break
        }
        document.writeTo(outputStream)
        outputStream.flush()
    } finally {
        document.close()
    }
}
