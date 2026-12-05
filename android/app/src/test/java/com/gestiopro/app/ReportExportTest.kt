package com.gestiopro.app

import com.gestiopro.app.data.local.PeriodReport
import com.gestiopro.app.data.local.PeriodProfit
import com.gestiopro.app.data.local.monthlyReportCsv
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportExportTest {
    @Test
    fun csvContainsAllMonthlyTotalsAndCurrentBalances() {
        val report = PeriodReport(
            salesCents = 125050,
            collectionsCents = 100000,
            purchasesCents = 45000,
            supplierPaymentsCents = 30000,
            expensesCents = 5000,
            refundsCents = 1200,
            receivablesCents = 25050,
            payablesCents = 15000
        )

        val csv = monthlyReportCsv("diciembre, \"2026\"", report, PeriodProfit(35_000L, true))

        assertTrue(csv.contains("Ventas netas,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Cobros recibidos,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Reembolsos a clientes,\"diciembre, \"\"2026\"\"\",12.00"))
        assertTrue(csv.contains("Flujo neto de caja,\"diciembre, \"\"2026\"\"\",638.00"))
        assertTrue(csv.contains("Flujo neto de caja,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Utilidad bruta estimada,\"diciembre, \"\"2026\"\"\",350.00"))
        assertTrue(csv.contains("Resultado después de gastos registrados,\"diciembre, \"\"2026\"\"\",300.00"))
        assertTrue(csv.contains("Saldo actual por cobrar,,250.50"))
        assertTrue(csv.contains("Saldo actual por pagar,,150.00"))
        assertTrue(csv.contains("no incluye impuestos ni costos no registrados"))
    }

    @Test
    fun csvAllowsNegativeNetCashWithoutChangingReceivableBalances() {
        val report = PeriodReport(0, 1000, 0, 2500, 500, 300, 700, 900)
        val csv = monthlyReportCsv("2026-12", report, PeriodProfit(0L, false))

        assertTrue(csv.contains("Flujo neto de caja,\"2026-12\",-23.00"))
        assertTrue(csv.contains("Utilidad bruta estimada,\"2026-12\",\"NO DISPONIBLE\""))
        assertTrue(csv.contains("Saldo actual por cobrar,,7.00"))
        assertTrue(csv.contains("Saldo actual por pagar,,9.00"))
    }
}
