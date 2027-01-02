package com.gestiopro.app

import com.gestiopro.app.data.local.PeriodReport
import com.gestiopro.app.data.local.PeriodProfit
import com.gestiopro.app.data.local.TransactionCurrencyEntity
import com.gestiopro.app.data.local.PeriodClosingCurrencyBreakdownEntity
import com.gestiopro.app.data.local.ReportTransactionRow
import com.gestiopro.app.data.local.InventoryMovementReportRow
import com.gestiopro.app.data.local.ReceivableAgingRow
import com.gestiopro.app.data.local.PayableAgingRow
import com.gestiopro.app.data.local.inventoryMovementsCsv
import com.gestiopro.app.data.local.receivablesAgingCsv
import com.gestiopro.app.data.local.payablesAgingCsv
import com.gestiopro.app.data.local.currencyDetails
import com.gestiopro.app.data.local.reportTransactionsCsv
import com.gestiopro.app.data.local.monthlyReportCsv
import com.gestiopro.app.data.local.periodCashBreakdown
import com.gestiopro.app.data.local.hasMoreReportPages
import com.gestiopro.app.data.local.wrapPdfReportText
import com.gestiopro.app.data.local.exclusiveReportDateRange
import com.gestiopro.app.data.local.closedMonthForReportRange
import com.gestiopro.app.data.local.periodCurrencyBreakdownLines
import com.gestiopro.app.data.local.saleInvoiceMessage
import java.math.BigDecimal
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReportExportTest {

    @Test
    fun inventoryCsvCanBeWrittenInPagesWithExactlyOneHeader() {
        fun row(id: String) = InventoryMovementReportRow(
            movementId = id,
            productId = "product-1",
            productName = "Producto",
            sku = "SKU-1",
            movementType = "ADJUSTMENT",
            direction = "IN",
            quantityMilliUnits = 1_000L,
            balanceBeforeMilliUnits = 0L,
            balanceAfterMilliUnits = 1_000L,
            reference = "Carga",
            sourceId = null,
            createdAt = "2026-12-19T10:00:00",
            costBeforeCents = null,
            costAfterCents = null
        )
        val firstPage = inventoryMovementsCsv(listOf(row("movement-1")), "DOP")
        val secondPage = inventoryMovementsCsv(listOf(row("movement-2")), "DOP", includeHeader = false)
        val combined = firstPage + secondPage
        assertEquals(1, Regex("Fecha,Producto,SKU").findAll(combined).count())
        assertTrue(combined.contains("movement-1").not())
        assertTrue(combined.contains("Producto"))
        assertEquals(2, Regex("Carga").findAll(combined).count())
    }

    @Test
    fun saleInvoiceMessageIncludesDiscountDeliveryPaymentBalanceDateAndReference() {
        val message = saleInvoiceMessage(
            businessName = "Negocio QA",
            ownerName = "Operador",
            taxId = "131-12345-6",
            customerName = "Cliente QA",
            saleReference = "SALE-123456789",
            saleDate = "2026-12-11T09:30:00",
            detail = "Producto A: 2 × RD$ 50.00 = RD$ 100.00",
            subtotalCents = 10_000L,
            discountCents = 1_000L,
            deliveryCents = 500L,
            totalCents = 9_500L,
            paidCents = 4_000L,
            balanceCents = 5_500L,
            dueDate = "2026-12-20",
            money = { cents -> "RD$ " + BigDecimal.valueOf(cents, 2).toPlainString() }
        )
        assertTrue(message.contains("FACTURA / RECIBO · Negocio QA"))
        assertTrue(message.contains("Cliente: Cliente QA"))
        assertTrue(message.contains("Referencia: SALE-123456789"))
        assertTrue(message.contains("Fecha: 2026-12-11"))
        assertTrue(message.contains("Descuento aplicado: -RD$ 10.00"))
        assertTrue(message.contains("Subtotal después del descuento: RD$ 90.00"))
        assertTrue(message.contains("Delivery: +RD$ 5.00"))
        assertTrue(message.contains("TOTAL FINAL A PAGAR: RD$ 95.00"))
        assertTrue(message.contains("Pagado: RD$ 40.00"))
        assertTrue(message.contains("Saldo pendiente: RD$ 55.00"))
        assertTrue(message.contains("Vence: 2026-12-20"))
        assertTrue(message.contains("Producto A"))
        assertTrue(message.contains("RNC: 131-12345-6"))
        assertFalse(message.contains("ITBIS"))
    }

    @Test
    fun saleInvoiceMessageSupportsFullPaymentWithoutDiscountOrDelivery() {
        val message = saleInvoiceMessage(
            businessName = "",
            customerName = "",
            saleReference = "SALE-00000001",
            saleDate = "2026-12-11",
            subtotalCents = 12_345L,
            discountCents = 0L,
            deliveryCents = 0L,
            totalCents = 12_345L,
            paidCents = 12_345L,
            balanceCents = 0L,
            money = { cents -> "RD$ " + BigDecimal.valueOf(cents, 2).toPlainString() }
        )
        assertTrue(message.contains("FACTURA / RECIBO · PrimordiaSyn"))
        assertTrue(message.contains("Cliente: Cliente"))
        assertTrue(message.contains("Subtotal: RD$ 123.45"))
        assertTrue(!message.contains("Descuento aplicado"))
        assertTrue(!message.contains("Delivery:"))
        assertTrue(message.contains("Pagado: RD$ 123.45"))
        assertTrue(message.contains("Saldo pendiente: RD$ 0.00"))
    }

    @Test
    fun saleInvoiceMessageRejectsInconsistentTotalsAndInvalidCharges() {
        assertThrows(IllegalArgumentException::class.java) {
            saleInvoiceMessage("QA", customerName = "Cliente", saleReference = "SALE-1",
                saleDate = "2026-12-11", subtotalCents = 10_000L, discountCents = 10_001L,
                deliveryCents = 0L, totalCents = 0L, paidCents = 0L, balanceCents = 0L,
                money = { it.toString() })
        }
        assertThrows(IllegalArgumentException::class.java) {
            saleInvoiceMessage("QA", customerName = "Cliente", saleReference = "SALE-1",
                saleDate = "2026-12-11", subtotalCents = 10_000L, discountCents = 0L,
                deliveryCents = -1L, totalCents = 9_999L, paidCents = 0L, balanceCents = 9_999L,
                money = { it.toString() })
        }
        assertThrows(IllegalArgumentException::class.java) {
            saleInvoiceMessage("QA", customerName = "Cliente", saleReference = "SALE-1",
                saleDate = "2026-12-11", subtotalCents = 10_000L, discountCents = 0L,
                deliveryCents = 500L, totalCents = 10_000L, paidCents = 0L, balanceCents = 10_000L,
                money = { it.toString() })
        }
    }

    @Test
    fun csvPaginationBoundaryRequestsNextPageOnlyAtExactlyFiveHundredRows() {
        assertTrue(!hasMoreReportPages(499, 500))
        assertTrue(hasMoreReportPages(500, 500))
        assertTrue(!hasMoreReportPages(1, 500))
        assertTrue(!hasMoreReportPages(0, 500))
    }


    @Test
    fun reportDateRangeIsInclusiveForUserAndExclusiveForDao() {
        assertEquals(
            "2026-12-01" to "2027-01-01",
            exclusiveReportDateRange("2026-12-01", "2026-12-31")
        )
        assertEquals(
            "2026-12-11" to "2026-12-12",
            exclusiveReportDateRange("2026-12-11", "2026-12-11")
        )
        assertThrows(IllegalArgumentException::class.java) {
            exclusiveReportDateRange("2026-12-12", "2026-12-11")
        }
    }

    @Test
    fun csvExportsUseRfc4180CrLfRecordsAndKeepNumericPrecision() {
        val reportCsv = monthlyReportCsv(
            "2026-12",
            PeriodReport(12345L, 0L, 0L, 0L, 0L, 0L, 0L, 0L),
            PeriodProfit(0L, true)
        )
        assertTrue(reportCsv.startsWith("Concepto,Período,Importe (DOP)\r\n"))
        assertTrue(reportCsv.contains("Ventas netas,\"2026-12\",123.45\r\n"))
        assertTrue(reportCsv.endsWith("\r\n"))

        val detailCsv = reportTransactionsCsv(emptyList())
        assertTrue(detailCsv.contains("Fecha,Tipo,Referencia"))
        assertTrue(detailCsv.endsWith("\r\n"))
    }


    @Test
    fun monthlyCsvSeparatesOriginalCurrenciesAndOperationTypes() {
        val metadata = listOf(
            TransactionCurrencyEntity("SALE", "sale-usd", "USD", "2026-12-03T10:00:00", 12_345L),
            TransactionCurrencyEntity("SALE_PAYMENT", "payment-usd", "USD", "2026-12-04T10:00:00", 5_000L),
            TransactionCurrencyEntity("SALE", "sale-dop", "DOP", "2026-12-05T10:00:00", 9_999L)
        )
        val csv = monthlyReportCsv(
            "2026-12",
            PeriodReport(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L),
            PeriodProfit(0L, true),
            currencyMetadata = metadata
        )

        assertTrue(csv.contains("Operaciones por moneda original,Período,Importe original,Moneda"))
        assertTrue(csv.contains("\"SALE\",\"2026-12\",\"123.45\",\"USD\""))
        assertTrue(csv.contains("\"SALE_PAYMENT\",\"2026-12\",\"50.00\",\"USD\""))
        assertTrue(csv.contains("\"SALE\",\"2026-12\",\"99.99\",\"DOP\""))
        assertFalse(csv.contains("223.44"))
    }

    @Test
    fun closedPeriodExportsPreferImmutableSnapshotAndNeverRebuildLegacySnapshot() {
        val liveMetadata = listOf(
            TransactionCurrencyEntity("SALE", "live-sale", "USD", "2026-12-03T10:00:00", 99_999L)
        )
        val closedSnapshot = listOf(
            PeriodClosingCurrencyBreakdownEntity(
                closingId = "closing-2026-12",
                currencyCode = "USD",
                referenceType = "SALE",
                recordCount = 2,
                knownAmountCount = 1,
                originalAmountMinorUnits = null,
                baseAmountCents = null,
                baseCurrencyCode = "DOP"
            ),
            PeriodClosingCurrencyBreakdownEntity(
                closingId = "closing-2026-12",
                currencyCode = "USD",
                referenceType = "PURCHASE",
                recordCount = 1,
                knownAmountCount = 1,
                originalAmountMinorUnits = 12_345L,
                baseAmountCents = 7_500L,
                baseCurrencyCode = "DOP"
            )
        )

        val rows = periodCurrencyBreakdownLines(liveMetadata, closedSnapshot)
        assertEquals(2, rows.size)
        assertEquals("NO DISPONIBLE", rows.first { it.operationType == "SALE" }.originalAmount)
        assertEquals("NO DISPONIBLE", rows.first { it.operationType == "SALE" }.baseAmount)
        assertEquals("123.45", rows.first { it.operationType == "PURCHASE" }.originalAmount)
        assertEquals("75.00", rows.first { it.operationType == "PURCHASE" }.baseAmount)

        val csv = monthlyReportCsv(
            "2026-12",
            PeriodReport(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L),
            PeriodProfit(0L, true),
            currencyMetadata = liveMetadata,
            closingCurrencySnapshot = closedSnapshot
        )
        assertTrue(csv.contains("\"PURCHASE\",\"2026-12\",\"123.45\",\"USD\""))
        assertTrue(csv.contains("\"SALE\",\"2026-12\",\"NO DISPONIBLE\",\"USD\""))
        assertFalse(csv.contains("999.99"))

        // An empty snapshot means this is a legacy close with no captured currency data.
        // It is authoritative and must not fall back to mutable transaction metadata.
        val legacyCsv = monthlyReportCsv(
            "2026-12",
            PeriodReport(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L),
            PeriodProfit(0L, true),
            currencyMetadata = liveMetadata,
            closingCurrencySnapshot = emptyList()
        )
        assertFalse(legacyCsv.contains("live-sale"))
        assertFalse(legacyCsv.contains("Operaciones por moneda original"))
    }

    @Test
    fun liveCurrencyMetadataDoesNotSumPartiallyKnownAmounts() {
        val rows = periodCurrencyBreakdownLines(
            listOf(
                TransactionCurrencyEntity("SALE", "sale-known", "USD", "2026-12-03T10:00:00", 10_000L),
                TransactionCurrencyEntity("SALE", "sale-unknown", "USD", "2026-12-04T10:00:00", null)
            )
        )
        assertEquals(1, rows.size)
        assertEquals("NO DISPONIBLE", rows.single().originalAmount)
        assertEquals(2, rows.single().recordCount)
        assertEquals(1, rows.single().knownAmountCount)
    }

    @Test
    fun closedMonthDetectionRequiresTheExactCalendarMonth() {
        assertEquals("2026-12", closedMonthForReportRange("2026-12-01", "2026-12-31"))
        assertEquals(null, closedMonthForReportRange("2026-12-02", "2026-12-31"))
        assertEquals(null, closedMonthForReportRange("2026-12-01", "2026-12-30"))
        assertEquals(null, closedMonthForReportRange("2026-12-01", "2027-01-01"))
    }

    @Test
    fun csvExportsUseSelectedCurrencyAndReplaceTransactionCurrencyMarker() {
        val report = PeriodReport(12345L, 0L, 0L, 0L, 0L, 0L, 0L, 0L)
        val monthly = monthlyReportCsv("2026-12", report, PeriodProfit(0L, true), "USD")
        assertTrue(monthly.startsWith("Concepto,Período,Importe (USD)\r\n"))
        assertTrue(monthly.contains("Ventas netas,\"2026-12\",123.45"))

        val inventory = inventoryMovementsCsv(
            listOf(
                InventoryMovementReportRow(
                    movementId = "m-usd", productId = "p-usd", productName = "Producto",
                    sku = "USD-1", movementType = "PURCHASE", direction = "IN",
                    quantityMilliUnits = 1_000L, balanceBeforeMilliUnits = 0L,
                    balanceAfterMilliUnits = 1_000L, reference = "Compra",
                    sourceId = "purchase-usd", createdAt = "2026-12-05T10:00:00",
                    costBeforeCents = 12_345L, costAfterCents = 6_789L
                )
            ),
            "USD"
        )
        assertTrue(inventory.contains("Costo anterior (USD),Costo posterior (USD)"))
        assertTrue(inventory.contains("\"123.45\",\"67.89\""))

        val aging = receivablesAgingCsv(
            listOf(
                ReceivableAgingRow(
                    saleId = "sale-usd", customerId = "c-usd", customerName = "Cliente",
                    saleDate = "2026-12-01", dueDate = "2026-12-10",
                    totalCents = 12_345L, paidCents = 2_345L, balanceCents = 10_000L,
                    overdueDays = 2
                )
            ),
            "2026-12-12",
            "USD"
        )
        assertTrue(aging.contains("Total (USD),Abonado (USD),Saldo pendiente (USD)"))
        assertTrue(aging.contains("\"123.45\",\"23.45\",\"100.00\""))

        val transactions = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "2026-12-05T10:00",
                    operationType = "Compra",
                    referenceId = "purchase-1",
                    counterparty = "Proveedor",
                    details = "Costo ¤ 25.00",
                    amountCents = 2500L,
                    cashImpactCents = 0L,
                    balanceImpactCents = 2500L,
                    status = "open"
                )
            ),
            currencyCode = "USD"
        )
        assertTrue(transactions.contains("Importe (USD),Impacto en caja (USD)"))
        assertTrue(transactions.contains("Costo US$ 25.00"))
        assertFalse(transactions.contains("¤"))
    }

    @Test
    fun transactionDetailsUseTheSelectedBusinessCurrency() {
        assertEquals("Costo US$ 25.00", currencyDetails("Costo ¤ 25.00", "USD"))
        assertEquals("Costo RD$ 25.00", currencyDetails("Costo ¤ 25.00", "DOP"))
        assertEquals("Sin importes", currencyDetails("Sin importes", "USD"))
    }

    @Test
    fun inventoryCsvExportsAuditedBalancesAndNeutralizesTextFormulas() {
        val csv = inventoryMovementsCsv(listOf(
            InventoryMovementReportRow(
                movementId = "m1", productId = "p1", productName = "=Producto",
                sku = "SKU-1", movementType = "PURCHASE", direction = "IN",
                quantityMilliUnits = 1_250L, balanceBeforeMilliUnits = 500L,
                balanceAfterMilliUnits = 1_750L, reference = "Compra, #1",
                sourceId = "purchase-1", createdAt = "2026-12-08T10:00:00",
                costBeforeCents = 1000L, costAfterCents = 1200L
            )
        ))
        assertTrue(csv.contains("\"'=Producto\""))
        assertTrue(csv.contains("\"1.25\",\"0.5\",\"1.75\""))
        assertTrue(csv.contains("\"Compra, #1\""))
        assertTrue(csv.contains("\"10.00\",\"12.00\""))
    }

    @Test
    fun payablesCsvUsesSelectedCurrencyExactCentsAndNeutralizesText() {
        val csv = payablesAgingCsv(
            listOf(
                PayableAgingRow(
                    purchaseId = "purchase-1",
                    supplierId = "supplier-1",
                    supplierName = "=Proveedor",
                    purchaseDate = "2026-12-01",
                    dueDate = "2026-12-10",
                    totalCents = 12_345L,
                    paidCents = 2_345L,
                    balanceCents = 10_000L,
                    overdueDays = 2
                )
            ),
            calculatedAt = "2026-12-12",
            currencyCode = "USD"
        )
        assertTrue(csv.contains("Total (USD),Abonado neto (USD),Saldo pendiente (USD)"))
        assertTrue(csv.contains("\"'=Proveedor\""))
        assertTrue(csv.contains("\"123.45\",\"23.45\",\"100.00\",\"2\",\"Vencido\""))
    }

    @Test
    fun receivablesCsvShowsDueDateAgingBalancesAndStatus() {
        val csv = receivablesAgingCsv(listOf(
            ReceivableAgingRow(
                saleId = "sale-1", customerId = "c1", customerName = "Cliente A",
                saleDate = "2026-11-01", dueDate = "2026-11-30",
                totalCents = 10000L, paidCents = 2500L, balanceCents = 7500L,
                overdueDays = 8
            ),
            ReceivableAgingRow(
                saleId = "sale-2", customerId = "c1", customerName = "Cliente A",
                saleDate = "2026-12-01", dueDate = null,
                totalCents = 5000L, paidCents = 0L, balanceCents = 5000L,
                overdueDays = 0
            ),
            ReceivableAgingRow(
                saleId = "OPENING-c1", customerId = "c1", customerName = "Cliente A",
                saleDate = "2026-11-01", dueDate = "2026-11-01",
                totalCents = 8000L, paidCents = 3000L, balanceCents = 5000L,
                overdueDays = 37, sourceType = "Saldo inicial"
            )
        ), "2026-12-08")
        assertTrue(csv.contains("\"Cliente A\""))
        assertTrue(csv.contains("\"75.00\",\"8\",\"En mora\""))
        assertTrue(csv.contains("\"50.00\",\"0\",\"Sin fecha de vencimiento\""))
        assertTrue(csv.contains("\"Saldo inicial\""))
        assertTrue(csv.contains("\"50.00\",\"37\",\"Antigüedad\""))
    }

    @Test
    fun receivablesCsvDistinguishesDueTodayFromFutureAndUndatedInvoices() {
        val csv = receivablesAgingCsv(listOf(
            ReceivableAgingRow(
                saleId = "due-today", customerId = "c1", customerName = "Cliente",
                saleDate = "2026-12-10", dueDate = "2026-12-10",
                totalCents = 1_000L, paidCents = 0L, balanceCents = 1_000L,
                overdueDays = 0
            ),
            ReceivableAgingRow(
                saleId = "due-tomorrow", customerId = "c1", customerName = "Cliente",
                saleDate = "2026-12-10", dueDate = "2026-12-11",
                totalCents = 2_000L, paidCents = 0L, balanceCents = 2_000L,
                overdueDays = 0
            ),
            ReceivableAgingRow(
                saleId = "without-date", customerId = "c1", customerName = "Cliente",
                saleDate = "2026-12-10", dueDate = null,
                totalCents = 3_000L, paidCents = 0L, balanceCents = 3_000L,
                overdueDays = 0
            )
        ), "2026-12-10")

        assertTrue(csv.contains("\"Vence hoy\""))
        assertTrue(csv.contains("\"Al día\""))
        assertTrue(csv.contains("\"Sin fecha de vencimiento\""))
    }

    @Test
    fun reportPaginationContinuesOnlyWhenTheRequestedPageIsFull() {
        assertTrue(hasMoreReportPages(6, 6))
        assertTrue(!hasMoreReportPages(5, 6))
        assertTrue(!hasMoreReportPages(0, 6))
    }

    @Test
    fun pdfAndCsvShareTheSameCashBreakdownLabelsAndAmounts() {
        val report = PeriodReport(
            salesCents = 0L, collectionsCents = 0L, purchasesCents = 0L,
            supplierPaymentsCents = 0L, expensesCents = 0L, refundsCents = 0L,
            receivablesCents = 0L, payablesCents = 0L,
            cashCollectionsCents = 12_000L,
            cashRefundsCents = 1_000L,
            cashSupplierPaymentsCents = 2_000L,
            cashExpensesCents = 3_000L,
            cashSupplierRefundsCents = 4_000L
        )
        val breakdown = periodCashBreakdown(report)
        val csv = monthlyReportCsv("2026-12", report, PeriodProfit(0L, true))

        assertTrue(breakdown.size == 5)
        breakdown.forEach { (label, cents) ->
            val amount = (cents / 100).toString() + "." + (cents % 100).toString().padStart(2, '0')
            assertTrue(csv.contains("\"" + label + "\",\"2026-12\"," + amount))
        }
    }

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
            payablesCents = 15000,
            cashCollectionsCents = 100_000L,
            cashRefundsCents = 1_200L,
            cashSupplierPaymentsCents = 30_000L,
            cashExpensesCents = 5_000L,
            cashOpeningBalanceCents = 100_000L,
            cashOpeningBusinessDate = "2026-12-01",
            cashOpeningConfigured = true,
            cashAvailableCents = 163_800L
        )

        val csv = monthlyReportCsv("diciembre, \"2026\"", report, PeriodProfit(35_000L, true))

        assertTrue(csv.contains("Ventas netas,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Cobros recibidos,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Reembolsos a clientes,\"diciembre, \"\"2026\"\"\",12.00"))
        assertTrue(csv.contains("Flujo neto de caja,\"diciembre, \"\"2026\"\"\",638.00"))
        assertTrue(csv.contains("Flujo neto de caja,\"diciembre, \"\"2026\"\""))
        assertTrue(csv.contains("Utilidad bruta estimada,\"diciembre, \"\"2026\"\"\",350.00"))
        assertTrue(csv.contains("Resultado después de gastos registrados,\"diciembre, \"\"2026\"\"\",300.00"))
        assertTrue(csv.contains("Saldo por cobrar al cierre del período,\"diciembre, \"\"2026\"\"\",250.50"))
        assertTrue(csv.contains("Saldo por pagar al cierre del período,\"diciembre, \"\"2026\"\"\",150.00"))
        assertTrue(csv.contains("Saldo inicial de caja,\"2026-12-01\",1000.00"))
        assertTrue(csv.contains("Efectivo disponible,\"2026-12-01\",1638.00"))
        assertTrue(csv.contains("no incluye impuestos ni costos no registrados"))
    }

    @Test
    fun monthlyCsvNeutralizesFormulaLikePeriodAndCashOpeningDate() {
        val report = PeriodReport(
            salesCents = 0L, collectionsCents = 0L, purchasesCents = 0L,
            supplierPaymentsCents = 0L, expensesCents = 0L, refundsCents = 0L,
            receivablesCents = 0L, payablesCents = 0L,
            cashOpeningBusinessDate = " =HYPERLINK(1)",
            cashOpeningConfigured = true
        )
        val csv = monthlyReportCsv("=SUM(1,1)", report, PeriodProfit(0L, true))

        assertTrue(csv.contains("Ventas netas,\"'=SUM(1,1)\",0.00"))
        assertTrue(csv.contains("Saldo inicial de caja,\"' =HYPERLINK(1)\",0.00"))
        assertTrue(csv.contains("Efectivo disponible,\"' =HYPERLINK(1)\",0.00"))
    }

    @Test
    fun csvIncludesSupplierRefundsInCashFlow() {
        val report = PeriodReport(
            salesCents = 0L,
            collectionsCents = 0L,
            purchasesCents = 2_500L,
            supplierPaymentsCents = 5_000L,
            expensesCents = 0L,
            refundsCents = 0L,
            receivablesCents = 0L,
            payablesCents = 0L,
            supplierRefundsCents = 2_500L,
            cashSupplierPaymentsCents = 5_000L,
            cashSupplierRefundsCents = 2_500L
        )
        val csv = monthlyReportCsv("2026-12", report, PeriodProfit(0L, true))

        assertTrue(csv.contains("Reembolsos recibidos de proveedores,\"2026-12\",25.00"))
        assertTrue(csv.contains("Flujo neto de caja,\"2026-12\",-25.00"))
    }

    @Test
    fun transactionCsvEscapesDetailsAndIncludesCashAndBalanceImpacts() {
        val csv = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "2026-12-05T10:00",
                    operationType = "Devolución a proveedor",
                    referenceId = "return-123",
                    counterparty = "Proveedor \"A\"",
                    details = "Camisa, azul",
                    amountCents = 2_500L,
                    cashImpactCents = 2_500L,
                    balanceImpactCents = 0L,
                    status = "refund"
                )
            )
        )

        assertTrue(csv.contains("\"Proveedor \"\"A\"\"\""))
        assertTrue(csv.contains("\"Camisa, azul\""))
        assertTrue(csv.contains("\"25.00\",\"25.00\",\"0.00\",\"refund\""))
    }

    @Test
    fun csvAllowsNegativeNetCashWithoutChangingReceivableBalances() {
        val report = PeriodReport(
            0, 1000, 0, 2500, 500, 300, 700, 900,
            cashCollectionsCents = 1_000L,
            cashSupplierPaymentsCents = 2_500L,
            cashExpensesCents = 500L,
            cashRefundsCents = 300L
        )
        val csv = monthlyReportCsv("2026-12", report, PeriodProfit(0L, false))

        assertTrue(csv.contains("Flujo neto de caja,\"2026-12\",-23.00"))
        assertTrue(csv.contains("Utilidad bruta estimada,\"2026-12\",\"NO DISPONIBLE\""))
        assertTrue(csv.contains("Saldo por cobrar al cierre del período,\"2026-12\",7.00"))
        assertTrue(csv.contains("Saldo por pagar al cierre del período,\"2026-12\",9.00"))
    }
    @Test
    fun transactionCsvPreservesCompletePurchaseItemBreakdown() {
        val details = "Producto prueba × 3.000 · costo RD$ 125.00 · subtotal RD$ 375.00 | Segundo producto × 2.000 · costo RD$ 80.00 · subtotal RD$ 160.00"
        val csv = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "2026-12-07T10:00",
                    operationType = "Compra",
                    referenceId = "purchase-123",
                    counterparty = "Proveedor",
                    details = details,
                    amountCents = 53_500L,
                    cashImpactCents = 0L,
                    balanceImpactCents = 53_500L,
                    status = "open"
                )
            )
        )

        assertTrue(csv.contains("Producto prueba × 3.000"))
        assertTrue(csv.contains("costo RD$ 125.00"))
        assertTrue(csv.contains("Segundo producto × 2.000"))
        assertTrue(csv.contains("subtotal RD$ 160.00"))
    }

    @Test
    fun transactionCsvNeutralizesSpreadsheetFormulasButKeepsNegativeAmountsNumeric() {
        val csv = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "2026-12-05T10:00",
                    operationType = "Gasto",
                    referenceId = "ref-1",
                    counterparty = "  =HYPERLINK(\"https://example.invalid\")",
                    details = "+SUM(1,1)",
                    amountCents = -2_500L,
                    cashImpactCents = -2_500L,
                    balanceImpactCents = 0L,
                    status = "@pending"
                )
            )
        )

        assertTrue(csv.contains("\"'  =HYPERLINK(\"\"https://example.invalid\"\")\""))
        assertTrue(csv.contains("\"'+SUM(1,1)\""))
        assertTrue(csv.contains("\"'@pending\""))
        assertTrue(csv.contains("\"-25.00\",\"-25.00\",\"0.00\""))
    }
    @Test
    fun transactionCsvNeutralizesFormulasInEveryUntrustedTextColumn() {
        val csv = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "=2026-12-05",
                    operationType = "+HYPERLINK(1)",
                    referenceId = "@reference",
                    counterparty = "-1+1",
                    details = "  \t=SUM(1,1)\nDetalle, con \"comillas\"",
                    amountCents = 1_250L,
                    cashImpactCents = -250L,
                    balanceImpactCents = 0L,
                    status = " =pending"
                )
            )
        )

        assertTrue(csv.contains("\"'=2026-12-05\""))
        assertTrue(csv.contains("\"'+HYPERLINK(1)\""))
        assertTrue(csv.contains("\"'@reference\""))
        assertTrue(csv.contains("\"'-1+1\""))
        assertTrue(csv.contains("\"'  \t=SUM(1,1)\nDetalle, con \"\"comillas\"\"\""))
        assertTrue(csv.contains("\"' =pending\""))
        assertTrue(csv.contains("\"12.50\",\"-2.50\",\"0.00\""))
    }

    @Test
    fun transactionCsvNeutralizesFormulasAfterUnicodeWhitespaceAndBom() {
        val csv = reportTransactionsCsv(
            listOf(
                ReportTransactionRow(
                    occurredAt = "2026-12-05",
                    operationType = "Gasto",
                    referenceId = "ref-1",
                    counterparty = "\u00A0=1+1",
                    details = "\uFEFF=HYPERLINK(1)",
                    amountCents = 100L,
                    cashImpactCents = 0L,
                    balanceImpactCents = 0L,
                    status = "registrado"
                )
            )
        )

        assertTrue(csv.contains("\"'\u00A0=1+1\""))
        assertTrue(csv.contains("\"'\uFEFF=HYPERLINK(1)\""))
    }

    @Test
    fun pdfTextWrappingKeepsEveryWordAndSplitsLongUnbrokenReferences() {
        val source = "Cliente extraordinariamente largo referencia-123456789"
        val lines = wrapPdfReportText(source, 10f) { it.length.toFloat() }

        assertTrue(lines.all { it.length <= 10 })
        assertTrue(lines.joinToString("").replace(" ", "").contains("Cliente"))
        assertTrue(lines.joinToString("").replace(" ", "").contains("referencia-123456789"))
    }

    @Test
    fun pdfTextWrappingPreservesExplicitLineBreaksAndEmptyText() {
        assertTrue(wrapPdfReportText("Primera\n\nTercera", 20f) { it.length.toFloat() } == listOf("Primera", "", "Tercera"))
        assertTrue(wrapPdfReportText("", 20f) { it.length.toFloat() }.isEmpty())
    }

}
