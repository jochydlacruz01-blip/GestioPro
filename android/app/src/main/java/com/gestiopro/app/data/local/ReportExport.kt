package com.gestiopro.app.data.local

import java.math.BigDecimal
import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateOperatingResultCents

/** Builds an RFC-4180-compatible CSV snapshot of the monthly report. */
fun monthlyReportCsv(month: String, report: PeriodReport, profit: PeriodProfit): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    val cashNet = calculateNetCashFlowCents(
        report.collectionsCents, report.refundsCents, report.supplierPaymentsCents,
        report.expensesCents, report.supplierRefundsCents
    )
    return buildString {
        appendLine("Concepto,Período,Importe (DOP)")
        appendLine("Ventas netas," + csvCell(month) + "," + amount(report.salesCents))
        appendLine("Cobros recibidos," + csvCell(month) + "," + amount(report.collectionsCents))
        appendLine("Compras netas (después de devoluciones)," + csvCell(month) + "," + amount(report.purchasesCents))
        appendLine("Pagos a proveedores," + csvCell(month) + "," + amount(report.supplierPaymentsCents))
        appendLine("Reembolsos recibidos de proveedores," + csvCell(month) + "," + amount(report.supplierRefundsCents))
        appendLine("Gastos operativos," + csvCell(month) + "," + amount(report.expensesCents))
        appendLine("Reembolsos a clientes," + csvCell(month) + "," + amount(report.refundsCents))
        appendLine("Flujo neto de caja," + csvCell(month) + "," + amount(cashNet))
        appendLine("Utilidad bruta estimada," + csvCell(month) + "," + if (profit.profitReliable) amount(profit.grossProfitCents) else csvCell("NO DISPONIBLE"))
        appendLine("Resultado después de gastos registrados," + csvCell(month) + "," + if (profit.profitReliable) amount(calculateOperatingResultCents(profit.grossProfitCents, report.expensesCents)) else csvCell("NO DISPONIBLE"))
        appendLine("Saldo actual por cobrar,," + amount(report.receivablesCents))
        appendLine("Saldo actual por pagar,," + amount(report.payablesCents))
        appendLine("Nota," + csvCell("Resultado después de gastos no incluye impuestos ni costos no registrados; utilidad no disponible si faltan costos históricos") + ",")
    }
}

/** Writes one bounded page of transaction-level report details as RFC-4180 CSV. */
fun reportTransactionsCsv(rows: List<ReportTransactionRow>, includeHeader: Boolean = true): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    return buildString {
        if (includeHeader) {
            appendLine()
            appendLine("Detalle de operaciones")
            appendLine("Fecha,Tipo,Referencia,Cliente o proveedor,Detalle,Importe (DOP),Impacto en caja (DOP),Saldo o ajuste de saldo (DOP),Estado")
        }
        rows.forEach { row ->
            appendLine(
                listOf(
                    row.occurredAt,
                    row.operationType,
                    row.referenceId,
                    row.counterparty,
                    row.details,
                    amount(row.amountCents),
                    amount(row.cashImpactCents),
                    amount(row.balanceImpactCents),
                    row.status
                ).mapIndexed { index, value ->
                    if (index in 0..4 || index == 8) csvTextCell(value) else csvCell(value)
                }.joinToString(",")
            )
        }
    }
}

/** Prevents spreadsheet formula execution from untrusted text while preserving numeric CSV cells. */
private fun csvTextCell(value: String): String {
    val firstMeaningful = value.firstOrNull { it !in charArrayOf(' ', '\\t', '\\r', '\\n') }
    val safeValue = if (firstMeaningful in setOf('=', '+', '-', '@')) "'$value" else value
    return csvCell(safeValue)
}

private fun csvCell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
