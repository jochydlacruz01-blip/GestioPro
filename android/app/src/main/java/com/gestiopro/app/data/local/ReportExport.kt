package com.gestiopro.app.data.local

import java.math.BigDecimal
import com.gestiopro.app.domain.calculateNetCashFlowCents

/** Builds an RFC-4180-compatible CSV snapshot of the monthly report. */
fun monthlyReportCsv(month: String, report: PeriodReport): String {
    fun amount(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
    val cashNet = calculateNetCashFlowCents(report.collectionsCents, report.refundsCents, report.supplierPaymentsCents, report.expensesCents)
    return buildString {
        appendLine("Concepto,Período,Importe (DOP)")
        appendLine("Ventas registradas," + csvCell(month) + "," + amount(report.salesCents))
        appendLine("Cobros recibidos," + csvCell(month) + "," + amount(report.collectionsCents))
        appendLine("Compras registradas," + csvCell(month) + "," + amount(report.purchasesCents))
        appendLine("Pagos a proveedores," + csvCell(month) + "," + amount(report.supplierPaymentsCents))
        appendLine("Gastos operativos," + csvCell(month) + "," + amount(report.expensesCents))
        appendLine("Reembolsos a clientes," + csvCell(month) + "," + amount(report.refundsCents))
        appendLine("Flujo neto de caja," + csvCell(month) + "," + amount(cashNet))
        appendLine("Saldo actual por cobrar,," + amount(report.receivablesCents))
        appendLine("Saldo actual por pagar,," + amount(report.payablesCents))
        appendLine("Nota," + csvCell("Flujo neto no equivale a utilidad contable") + ",")
    }
}

private fun csvCell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
