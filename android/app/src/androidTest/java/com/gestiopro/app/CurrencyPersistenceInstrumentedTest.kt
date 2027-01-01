package com.gestiopro.app

import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.ExchangeRateEntity
import com.gestiopro.app.data.local.BankAccountEntity
import com.gestiopro.app.data.local.CustomerEntity
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.TransactionCurrencyEntity
import com.gestiopro.app.data.local.ProductEntity
import com.gestiopro.app.data.local.PurchaseEntity
import com.gestiopro.app.data.local.PurchaseLineEntity
import com.gestiopro.app.data.local.SaleLineEntity
import com.gestiopro.app.data.local.SaleReturnEntity
import com.gestiopro.app.data.local.SaleReturnLineEntity
import com.gestiopro.app.data.local.PurchaseReturnEntity
import com.gestiopro.app.data.local.PurchaseReturnLineEntity
import com.gestiopro.app.data.local.SaleEntity
import com.gestiopro.app.data.local.SaleServiceLineEntity
import com.gestiopro.app.data.local.ServiceChargeEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CurrencyPersistenceInstrumentedTest {

    @Test
    fun persistsExplicitRatesAndImmutableCurrencyMetadata() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val rate = ExchangeRateEntity(
                id = "usd-dop-2026-12-31",
                sourceCurrency = "USD",
                targetCurrency = "DOP",
                rate = "60.1250",
                effectiveAt = "2026-12-31",
                source = "Tasa confirmada por el usuario",
                createdAt = "2026-12-31T09:00:00"
            )
            dao.insertExchangeRate(rate)
            assertEquals(rate, dao.exchangeRateById(rate.id))
            assertEquals(rate, dao.latestExchangeRate("USD", "DOP", "2026-12-31"))
            assertEquals(rate.toDomain(), dao.exchangeRateById(rate.id)?.toDomain())

            val metadata = TransactionCurrencyEntity(
                referenceType = "SALE",
                referenceId = "new-sale-001",
                currencyCode = "KWD",
                recordedAt = "2026-12-31T09:05:00"
            )
            dao.recordTransactionCurrency(metadata)
            assertEquals(metadata, dao.transactionCurrency("SALE", "new-sale-001"))
            assertEquals(listOf(metadata), dao.transactionsForCurrency("KWD"))

            // A historical row is not assigned the current profile currency by migration.
            assertNull(dao.transactionCurrency("SALE", "legacy-sale-with-unknown-currency"))

            val overwrite = runCatching {
                dao.recordTransactionCurrency(
                    metadata.copy(currencyCode = "USD", recordedAt = "2026-12-31T10:00:00")
                )
            }
            assertTrue("La moneda de una operación confirmada debe ser inmutable.", overwrite.isFailure)

            val sameDayRate = rate.copy(
                id = UUID.randomUUID().toString(),
                rate = "61.00",
                source = "Cotización específica de otra compra"
            )
            dao.insertExchangeRate(sameDayRate)
            assertEquals(
                "Cada compra puede conservar una tasa distinta aunque comparta fecha y par de monedas.",
                2,
                dao.exchangeRatesForPair("USD", "DOP").size
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun rejectsInvalidCurrencyMetadataAndExchangeRates() {
        assertTrue(runCatching {
            TransactionCurrencyEntity("SALE", "sale-2", "XXX", "2026-12-31T09:00:00")
        }.isFailure)
        assertTrue(runCatching {
            ExchangeRateEntity("bad-rate", "USD", "DOP", "0", "2026-12-31", "Manual", "2026-12-31T09:00:00")
        }.isFailure)
    }
    @Test
    fun newSalesAndPurchasesCaptureTheirCurrencyAtCommitTime() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = java.time.LocalDateTime.now().toString()
            val customer = CustomerEntity(
                id = "currency-customer-001",
                name = "Cliente de prueba",
                createdAt = now
            )
            dao.insertCustomer(customer)

            val sale = SaleEntity(
                id = "currency-sale-001",
                customerId = customer.id,
                subtotalCents = 500L,
                discountCents = 0L,
                totalCents = 500L,
                paidCents = 0L,
                balanceCents = 500L,
                status = "open",
                createdAt = now,
                dueAt = java.time.LocalDate.now().plusDays(7).toString()
            )
            val serviceLine = SaleServiceLineEntity(
                id = "currency-sale-line-001",
                saleId = sale.id,
                serviceId = null,
                description = "Servicio de prueba",
                quantityMilliUnits = 1000L,
                unitPriceCents = 500L,
                lineTotalCents = 500L,
                unitCostCents = 0L
            )
            assertTrue(
                dao.createSaleWithInitialPaymentIdempotent(
                    idempotencyKey = sale.id,
                    sale = sale,
                    lines = emptyList(),
                    initialPaymentCents = 100L,
                    paidAt = now,
                    serviceLines = listOf(serviceLine),
                    currencyCode = "DOP"
                )
            )
            assertEquals("DOP", dao.transactionCurrency("SALE", sale.id)?.currencyCode)
            assertEquals(500L, dao.transactionCurrency("SALE", sale.id)?.originalAmountMinorUnits)
            assertEquals(500L, dao.transactionCurrency("SALE", sale.id)?.baseAmountCents)
            assertEquals("DOP", dao.transactionCurrency("SALE", sale.id)?.baseCurrencyCode)
            val initialSalePayment = dao.paymentsForSale(sale.id).single { it.note == "Pago inicial" }
            assertEquals(
                "El cobro inicial debe quedar clasificado en la moneda base desde la misma transacción de venta.",
                "DOP",
                dao.transactionCurrency("SALE_PAYMENT", initialSalePayment.id)?.currencyCode
            )
            assertEquals(100L, dao.transactionCurrency("SALE_PAYMENT", initialSalePayment.id)?.baseAmountCents)
            assertTrue(
                !dao.createSaleWithInitialPaymentIdempotent(
                    idempotencyKey = sale.id,
                    sale = sale,
                    lines = emptyList(),
                    initialPaymentCents = 100L,
                    paidAt = now,
                    serviceLines = listOf(serviceLine),
                    currencyCode = "DOP"
                )
            )
            val salePayment = dao.registerPayment(
                saleId = sale.id,
                amountCents = 200L,
                paidAt = now,
                note = "Abono de prueba",
                externalReference = "currency-sale-payment-001",
                paymentMethod = "Efectivo"
            )
            assertTrue(salePayment is com.gestiopro.app.domain.PaymentValidation.Accepted)
            val salePaymentId = dao.paymentByExternalReference("currency-sale-payment-001")!!.id
            assertEquals("DOP", dao.transactionCurrency("SALE_PAYMENT", salePaymentId)?.currencyCode)

            // A foreign-currency sale is posted to the base-currency ledger;
            // later collections must inherit the ledger currency, not the invoice currency.
            val foreignSale = sale.copy(
                id = "currency-sale-foreign-002",
                totalCents = 900L,
                balanceCents = 900L,
                subtotalCents = 900L
            )
            assertTrue(
                dao.createSaleWithInitialPaymentIdempotent(
                    idempotencyKey = foreignSale.id,
                    sale = foreignSale,
                    lines = emptyList(),
                    initialPaymentCents = 0L,
                    paidAt = now,
                    serviceLines = listOf(serviceLine.copy(
                        id = "currency-sale-line-foreign-002",
                        saleId = foreignSale.id,
                        unitPriceCents = 900L,
                        lineTotalCents = 900L
                    ))
                )
            )
            dao.recordTransactionCurrency(
                TransactionCurrencyEntity(
                    referenceType = "SALE",
                    referenceId = foreignSale.id,
                    currencyCode = "USD",
                    recordedAt = now,
                    originalAmountMinorUnits = 1500L,
                    baseAmountCents = 900L,
                    baseCurrencyCode = "DOP",
                    exchangeRateId = "usd-dop-2026-12-31"
                )
            )
            val foreignCollection = dao.registerPayment(
                saleId = foreignSale.id,
                amountCents = 100L,
                paidAt = now,
                note = "Cobro en moneda base",
                externalReference = "currency-sale-payment-base-002",
                paymentMethod = "Efectivo"
            )
            assertTrue(foreignCollection is com.gestiopro.app.domain.PaymentValidation.Accepted)
            val foreignCollectionId = dao.paymentByExternalReference("currency-sale-payment-base-002")!!.id
            assertEquals(
                "Los cobros que entran a caja/cuentas base deben registrarse en DOP, no etiquetarse como USD.",
                "DOP",
                dao.transactionCurrency("SALE_PAYMENT", foreignCollectionId)?.currencyCode
            )

            val product = ProductEntity(
                id = "currency-purchase-product",
                sku = "CUR-PUR-001",
                name = "Producto de prueba",
                costCents = 0L,
                priceCents = 1000L,
                stockMilliUnits = 0L,
                updatedAt = now
            )
            dao.insertProduct(product)
            val purchase = PurchaseEntity(
                id = "currency-purchase-001",
                supplierId = null,
                subtotalCents = 700L,
                discountCents = 0L,
                totalCents = 700L,
                paidCents = 0L,
                balanceCents = 700L,
                status = "open",
                createdAt = now,
                dueAt = java.time.LocalDate.now().plusDays(7).toString()
            )
            val purchaseLine = PurchaseLineEntity(
                id = "currency-purchase-line-001",
                purchaseId = purchase.id,
                productId = product.id,
                description = product.name,
                quantityMilliUnits = 1000L,
                unitCostCents = 700L,
                lineTotalCents = 700L
            )
            dao.createPurchaseWithInitialPayment(
                purchase = purchase,
                lines = listOf(purchaseLine),
                initialPaymentCents = 0L,
                paidAt = now,
                currencyCode = "EUR"
            )
            assertEquals("EUR", dao.transactionCurrency("PURCHASE", purchase.id)?.currencyCode)
            assertEquals(700L, dao.transactionCurrency("PURCHASE", purchase.id)?.originalAmountMinorUnits)
            assertEquals(700L, dao.transactionCurrency("PURCHASE", purchase.id)?.baseAmountCents)

            val foreignProduct = product.copy(
                id = "currency-purchase-usd-product",
                sku = "CUR-USD-001",
                name = "Producto comprado en dólares"
            )
            dao.insertProduct(foreignProduct)
            val foreignPurchase = PurchaseEntity(
                id = "currency-purchase-usd-001",
                supplierId = null,
                subtotalCents = 610000L,
                discountCents = 0L,
                totalCents = 610000L,
                paidCents = 0L,
                balanceCents = 610000L,
                status = "open",
                createdAt = now,
                dueAt = java.time.LocalDate.now().plusDays(7).toString()
            )
            val foreignLine = PurchaseLineEntity(
                id = "currency-purchase-usd-line-001",
                purchaseId = foreignPurchase.id,
                productId = foreignProduct.id,
                description = foreignProduct.name,
                quantityMilliUnits = 1000L,
                unitCostCents = 610000L,
                lineTotalCents = 610000L
            )
            val usdRate = ExchangeRateEntity(
                id = "usd-dop-purchase-rate-001",
                sourceCurrency = "USD",
                targetCurrency = "DOP",
                rate = "61.00",
                effectiveAt = java.time.LocalDate.now().toString(),
                source = "Tasa indicada al registrar la compra",
                createdAt = now
            )
            dao.createPurchaseWithInitialPayment(
                purchase = foreignPurchase,
                lines = listOf(foreignLine),
                initialPaymentCents = 0L,
                paidAt = now,
                currencyCode = "USD",
                exchangeRate = usdRate,
                originalAmountMinorUnits = 10000L,
                baseCurrencyCode = "DOP"
            )
            val foreignMetadata = dao.transactionCurrency("PURCHASE", foreignPurchase.id)!!
            assertEquals("USD", foreignMetadata.currencyCode)
            assertEquals("DOP", foreignMetadata.baseCurrencyCode)
            assertEquals(10000L, foreignMetadata.originalAmountMinorUnits)
            assertEquals(610000L, foreignMetadata.baseAmountCents)
            assertEquals(usdRate.id, foreignMetadata.exchangeRateId)
            assertEquals(usdRate, dao.exchangeRateById(usdRate.id))
            val foreignPurchasePayment = dao.registerSupplierPayment(
                purchaseId = foreignPurchase.id,
                amountCents = 200L,
                paidAt = now,
                note = "Abono en moneda base",
                externalReference = "currency-supplier-payment-base-001",
                paymentMethod = "Efectivo"
            )
            assertTrue(foreignPurchasePayment is com.gestiopro.app.domain.PaymentValidation.Accepted)
            val foreignPaymentId = dao.supplierPaymentByExternalReference("currency-supplier-payment-base-001")!!.id
            assertEquals(
                "Los pagos que salen de caja/cuentas base se registran en la moneda base, no se etiquetan como USD.",
                "DOP",
                dao.transactionCurrency("SUPPLIER_PAYMENT", foreignPaymentId)?.currencyCode
            )
            val supplierPayment = dao.registerSupplierPayment(
                purchaseId = purchase.id,
                amountCents = 200L,
                paidAt = now,
                note = "Pago de prueba",
                externalReference = "currency-supplier-payment-001",
                paymentMethod = "Efectivo"
            )
            assertTrue(supplierPayment is com.gestiopro.app.domain.PaymentValidation.Accepted)
            val supplierPaymentId = dao.supplierPaymentByExternalReference("currency-supplier-payment-001")!!.id
            assertEquals("EUR", dao.transactionCurrency("SUPPLIER_PAYMENT", supplierPaymentId)?.currencyCode)
            assertEquals(200L, dao.transactionCurrency("SUPPLIER_PAYMENT", supplierPaymentId)?.originalAmountMinorUnits)
            assertEquals(200L, dao.transactionCurrency("SUPPLIER_PAYMENT", supplierPaymentId)?.baseAmountCents)

            assertTrue(dao.reverseSalePayment(salePaymentId, now, "Reversión de prueba"))
            val saleReversalCurrency = dao.transactionCurrency("SALE_PAYMENT_REVERSAL", salePaymentId)!!
            assertEquals("DOP", saleReversalCurrency.currencyCode)
            assertEquals(200L, saleReversalCurrency.baseAmountCents)

            assertTrue(dao.reverseSupplierPayment(supplierPaymentId, now, "Reversión de prueba"))
            val supplierReversalCurrency = dao.transactionCurrency("SUPPLIER_PAYMENT_REVERSAL", supplierPaymentId)!!
            assertEquals("EUR", supplierReversalCurrency.currencyCode)
            assertEquals(200L, supplierReversalCurrency.baseAmountCents)
        } finally {
            database.close()
        }
    }

    @Test
    fun returnsAndRefundsKeepTheBaseLedgerCurrencyOfTheirSourceDocuments() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = java.time.LocalDateTime.now().toString()
            val customer = CustomerEntity("return-customer", "Cliente devolución", createdAt = now)
            dao.insertCustomer(customer)

            val saleProduct = ProductEntity(
                id = "return-sale-product", sku = "RET-SALE-001", name = "Producto venta",
                costCents = 100L, priceCents = 500L, stockMilliUnits = 0L, updatedAt = now
            )
            dao.insertProduct(saleProduct)
            val sale = SaleEntity(
                id = "return-sale", customerId = customer.id, subtotalCents = 500L,
                discountCents = 0L, totalCents = 500L, paidCents = 500L,
                balanceCents = 0L, status = "paid", createdAt = now
            )
            val saleLine = SaleLineEntity(
                id = "return-sale-line", saleId = sale.id, productId = saleProduct.id,
                description = saleProduct.name, quantityMilliUnits = 1000L,
                unitPriceCents = 500L, lineTotalCents = 500L, unitCostCents = 100L
            )
            dao.insertSale(sale)
            dao.insertSaleLines(listOf(saleLine))
            dao.recordTransactionCurrency(TransactionCurrencyEntity(
                referenceType = "SALE", referenceId = sale.id, currencyCode = "USD",
                recordedAt = now, originalAmountMinorUnits = 820L,
                baseAmountCents = 500L, baseCurrencyCode = "DOP"
            ))
            val saleReturn = SaleReturnEntity(
                id = "return-sale-refund", saleId = sale.id, amountCents = 500L,
                settlement = "refund", reason = "Devolución de prueba", createdAt = now
            )
            dao.createSaleReturn(saleReturn, listOf(SaleReturnLineEntity(
                id = "return-sale-refund-line", returnId = saleReturn.id,
                saleLineId = saleLine.id, productId = saleProduct.id,
                quantityMilliUnits = 1000L, amountCents = 500L, costCents = 100L,
                condition = "restock"
            )))
            val saleReturnCurrency = dao.transactionCurrency("SALE_RETURN", saleReturn.id)!!
            assertEquals("DOP", saleReturnCurrency.currencyCode)
            assertEquals(500L, saleReturnCurrency.originalAmountMinorUnits)
            assertEquals(500L, saleReturnCurrency.baseAmountCents)
            assertEquals("DOP", saleReturnCurrency.baseCurrencyCode)

            val purchaseProduct = ProductEntity(
                id = "return-purchase-product", sku = "RET-PUR-001", name = "Producto compra",
                costCents = 61000L, priceCents = 70000L, stockMilliUnits = 1000L, updatedAt = now
            )
            dao.insertProduct(purchaseProduct)
            val purchase = PurchaseEntity(
                id = "return-purchase", supplierId = null, subtotalCents = 61000L,
                discountCents = 0L, totalCents = 61000L, paidCents = 61000L,
                balanceCents = 0L, status = "paid", createdAt = now
            )
            val purchaseLine = PurchaseLineEntity(
                id = "return-purchase-line", purchaseId = purchase.id,
                productId = purchaseProduct.id, description = purchaseProduct.name,
                quantityMilliUnits = 1000L, unitCostCents = 61000L, lineTotalCents = 61000L
            )
            dao.insertPurchase(purchase)
            dao.insertPurchaseLines(listOf(purchaseLine))
            dao.recordTransactionCurrency(TransactionCurrencyEntity(
                referenceType = "PURCHASE", referenceId = purchase.id, currencyCode = "USD",
                recordedAt = now, originalAmountMinorUnits = 1000L,
                baseAmountCents = 61000L, baseCurrencyCode = "DOP",
                exchangeRateId = null
            ))
            val purchaseReturn = PurchaseReturnEntity(
                id = "return-purchase-refund", purchaseId = purchase.id, amountCents = 61000L,
                settlement = "refund", reason = "Devolución al proveedor", createdAt = now
            )
            dao.createPurchaseReturn(purchaseReturn, listOf(PurchaseReturnLineEntity(
                id = "return-purchase-refund-line", returnId = purchaseReturn.id,
                purchaseLineId = purchaseLine.id, productId = purchaseProduct.id,
                quantityMilliUnits = 1000L, amountCents = 61000L
            )))
            val purchaseReturnCurrency = dao.transactionCurrency("PURCHASE_RETURN", purchaseReturn.id)!!
            assertEquals("DOP", purchaseReturnCurrency.currencyCode)
            assertEquals(61000L, purchaseReturnCurrency.originalAmountMinorUnits)
            assertEquals(61000L, purchaseReturnCurrency.baseAmountCents)
            assertEquals("DOP", purchaseReturnCurrency.baseCurrencyCode)

            // The refund is accounted in DOP; a USD bank account must not receive DOP cents.
            val usdBank = com.gestiopro.app.data.local.BankAccountEntity(
                id = "return-usd-bank", bankName = "Banco de prueba",
                accountName = "Cuenta USD", currency = "USD",
                createdAt = now, updatedAt = now
            )
            dao.createBankAccount(usdBank)
            assertTrue(
                "No debe completarse un reembolso en una cuenta con moneda distinta al libro base.",
                runCatching {
                    dao.completeSaleRefund(saleReturn.id, now, "Transferencia", usdBank.id)
                }.isFailure
            )
            assertEquals("pending", dao.saleReturnById(saleReturn.id)?.refundStatus)
            assertTrue(
                "No debe completarse una devolución de proveedor en una cuenta de moneda distinta.",
                runCatching {
                    dao.completePurchaseRefund(purchaseReturn.id, now, "Transferencia", usdBank.id)
                }.isFailure
            )
            assertEquals("pending", dao.purchaseReturnById(purchaseReturn.id)?.refundStatus)
        } finally {
            database.close()
        }
    }

    @Test
    fun serviceChargesCollectionsAndReversalsKeepExplicitCurrencyAndRejectWrongBank() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = java.time.LocalDateTime.now().toString()
            val usdBank = BankAccountEntity(
                id = "service-usd-bank", bankName = "Banco USD",
                accountName = "Cuenta USD", currency = "USD",
                createdAt = now, updatedAt = now
            )
            val dopBank = BankAccountEntity(
                id = "service-dop-bank", bankName = "Banco DOP",
                accountName = "Cuenta DOP", currency = "DOP",
                createdAt = now, updatedAt = now
            )
            dao.createBankAccount(usdBank)
            dao.createBankAccount(dopBank)

            val charge = ServiceChargeEntity(
                id = "service-currency-charge",
                appointmentId = null,
                serviceId = null,
                customerId = null,
                description = "Servicio con moneda explícita",
                performedAt = now,
                amountCents = 2500L,
                costCents = null,
                status = "open",
                createdAt = now,
                updatedAt = now
            )
            dao.recordPerformedServiceCharge(charge, "DOP")
            assertEquals("DOP", dao.transactionCurrency("SERVICE_CHARGE", charge.id)?.currencyCode)

            assertTrue(
                "Un cargo DOP no debe cobrarse en una cuenta USD.",
                runCatching {
                    dao.registerServicePayment(
                        charge.id, 1000L, now, "Abono",
                        externalReference = "service-wrong-bank",
                        paymentMethod = "Transferencia",
                        bankAccountId = usdBank.id
                    )
                }.isFailure
            )
            assertNull(dao.servicePaymentByExternalReference("service-wrong-bank"))
            assertEquals(0L, dao.netServicePaymentsCents(charge.id))

            val accepted = dao.registerServicePayment(
                charge.id, 1000L, now, "Abono",
                externalReference = "service-correct-bank",
                paymentMethod = "Transferencia",
                bankAccountId = dopBank.id
            )
            assertTrue(accepted is com.gestiopro.app.domain.PaymentValidation.Accepted)
            val payment = dao.servicePaymentByExternalReference("service-correct-bank")!!
            val paymentCurrency = dao.transactionCurrency("SERVICE_PAYMENT", payment.id)!!
            assertEquals("DOP", paymentCurrency.currencyCode)
            assertEquals(1000L, paymentCurrency.originalAmountMinorUnits)
            assertEquals(1000L, paymentCurrency.baseAmountCents)
            assertEquals("DOP", paymentCurrency.baseCurrencyCode)

            assertTrue(dao.reverseServicePayment(payment.id, now, "Reversión de prueba"))
            val reversalCurrency = dao.transactionCurrency("SERVICE_PAYMENT_REVERSAL", payment.id)!!
            assertEquals("DOP", reversalCurrency.currencyCode)
            assertEquals(1000L, reversalCurrency.baseAmountCents)
            assertEquals(0L, dao.netServicePaymentsCents(charge.id))
        } finally {
            database.close()
        }
    }


    @Test
    fun periodCurrencyMetadataQueryUsesInclusiveStartAndExclusiveEnd() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val rows = listOf(
                TransactionCurrencyEntity("SALE", "before", "DOP", "2026-11-30T23:59:59", 500L),
                TransactionCurrencyEntity("SALE", "start", "DOP", "2026-12-01T00:00:00", 12500L),
                TransactionCurrencyEntity("SALE_PAYMENT", "inside", "USD", "2026-12-31T23:59:59", 2500L),
                TransactionCurrencyEntity("SALE", "end", "DOP", "2027-01-01T00:00:00", 900L)
            )
            rows.forEach { dao.recordTransactionCurrency(it) }

            val result = dao.transactionCurrencyMetadataBetween(
                "2026-12-01T00:00:00",
                "2027-01-01T00:00:00"
            )

            assertEquals(listOf("start", "inside"), result.map { it.referenceId })
            assertEquals(listOf("DOP", "USD"), result.map { it.currencyCode })
            assertEquals(listOf(12500L, 2500L), result.map { it.originalAmountMinorUnits })
        } finally {
            database.close()
        }
    }

}
