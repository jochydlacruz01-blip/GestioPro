package com.gestiopro.app.data.local

/**
 * Narrow read boundary for catalog lookups and legacy opening-balance account lists.
 * The Room adapter preserves current queries; it does not provide tenant/branch isolation.
 */
interface EnterpriseLookupDataSource {
    suspend fun findActiveProductByBarcode(barcode: String): ProductEntity?
    suspend fun recentlySoldProducts(limit: Int): List<ProductEntity>
    suspend fun openCustomerOpeningBalances(): List<OpeningBalanceAccountRow>
    suspend fun openSupplierOpeningBalances(): List<OpeningBalanceAccountRow>
}

/** Behavior-preserving adapter over the existing Room DAO. */
internal class RoomEnterpriseLookupDataSource(
    private val dao: GestionProDao
) : EnterpriseLookupDataSource {
    override suspend fun findActiveProductByBarcode(barcode: String) =
        dao.findActiveProductByBarcode(barcode)

    override suspend fun recentlySoldProducts(limit: Int) =
        dao.recentlySoldProducts(limit)

    override suspend fun openCustomerOpeningBalances() =
        dao.openCustomerOpeningBalances()

    override suspend fun openSupplierOpeningBalances() =
        dao.openSupplierOpeningBalances()
}


/**
 * Narrow command boundary for stock adjustments.
 * The caller supplies the original timestamp and operation ID unchanged.
 */
internal interface EnterpriseStockAdjustmentActions {
    suspend fun adjustStock(
        productId: String,
        delta: Long,
        reason: String,
        occurredAt: String,
        operationId: String
    )
}

/** Behavior-preserving Room adapter; authorization/scope is not yet implemented here. */
internal class RoomEnterpriseStockAdjustmentActions(
    private val dao: GestionProDao
) : EnterpriseStockAdjustmentActions {
    override suspend fun adjustStock(
        productId: String,
        delta: Long,
        reason: String,
        occurredAt: String,
        operationId: String
    ) {
        dao.adjustStock(productId, delta, reason, occurredAt, operationId)
    }
}


/** Narrow application commands for expense lifecycle; no tenant scope is implied yet. */
internal interface EnterpriseExpenseActions {
    suspend fun recordExpense(expense: ExpenseEntity)
    suspend fun voidExpense(expenseId: String, reason: String, occurredAt: String)
}

/** Legacy Room adapter preserving the DAO's existing transactional behavior. */
internal class RoomEnterpriseExpenseActions(
    private val dao: GestionProDao
) : EnterpriseExpenseActions {
    override suspend fun recordExpense(expense: ExpenseEntity) {
        dao.recordExpense(expense)
    }

    override suspend fun voidExpense(expenseId: String, reason: String, occurredAt: String) {
        dao.voidExpense(expenseId, reason, occurredAt)
    }
}


/** Commands for settling legacy opening balances; operation references remain unchanged. */
internal interface EnterpriseOpeningBalancePaymentActions {
    suspend fun registerCustomerPayment(
        customerId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String?, paymentMethod: String
    ): com.gestiopro.app.domain.PaymentValidation
    suspend fun registerSupplierPayment(
        supplierId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String?, paymentMethod: String
    ): com.gestiopro.app.domain.PaymentValidation
    suspend fun customerOperationExists(customerId: String, externalReference: String): Boolean
    suspend fun supplierOperationExists(supplierId: String, externalReference: String): Boolean
}

/** Compatibility adapter delegates to the existing transactional Room methods. */
internal class RoomEnterpriseOpeningBalancePaymentActions(
    private val dao: GestionProDao
) : EnterpriseOpeningBalancePaymentActions {
    override suspend fun registerCustomerPayment(
        customerId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String?, paymentMethod: String
    ) = dao.registerCustomerOpeningBalancePayment(
        customerId, amountCents, paidAt, note, externalReference, paymentMethod
    )

    override suspend fun registerSupplierPayment(
        supplierId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String?, paymentMethod: String
    ) = dao.registerSupplierOpeningBalancePayment(
        supplierId, amountCents, paidAt, note, externalReference, paymentMethod
    )

    override suspend fun customerOperationExists(customerId: String, externalReference: String) =
        dao.customerOpeningBalancePaymentHistory(customerId).any { it.externalReference == externalReference }

    override suspend fun supplierOperationExists(supplierId: String, externalReference: String) =
        dao.supplierOpeningBalancePaymentHistory(supplierId).any { it.externalReference == externalReference }
}


/** Commands for customer receivables and supplier payables; preserves Room validation and ledger semantics. */
internal interface EnterpriseTransactionPaymentActions {
    suspend fun registerSalePayment(saleId: String, amountCents: Long, paidAt: String, note: String, externalReference: String?, paymentMethod: String): com.gestiopro.app.domain.PaymentValidation
    suspend fun registerPurchasePayment(purchaseId: String, amountCents: Long, paidAt: String, note: String, externalReference: String?, paymentMethod: String): com.gestiopro.app.domain.PaymentValidation
    suspend fun salePaymentOperationExists(saleId: String, externalReference: String): Boolean
    suspend fun purchasePaymentOperationExists(purchaseId: String, externalReference: String): Boolean
}

internal class RoomEnterpriseTransactionPaymentActions(private val dao: GestionProDao) : EnterpriseTransactionPaymentActions {
    override suspend fun registerSalePayment(saleId: String, amountCents: Long, paidAt: String, note: String, externalReference: String?, paymentMethod: String) =
        dao.registerPayment(saleId, amountCents, paidAt, note, externalReference, paymentMethod)
    override suspend fun registerPurchasePayment(purchaseId: String, amountCents: Long, paidAt: String, note: String, externalReference: String?, paymentMethod: String) =
        dao.registerSupplierPayment(purchaseId, amountCents, paidAt, note, externalReference, paymentMethod)
    override suspend fun salePaymentOperationExists(saleId: String, externalReference: String) =
        dao.paymentHistoryForSale(saleId).any { it.externalReference == externalReference }
    override suspend fun purchasePaymentOperationExists(purchaseId: String, externalReference: String) =
        dao.supplierPaymentsForPurchase(purchaseId).any { it.externalReference == externalReference }
}


/** Commands for sales and supplier returns; Room retains all validation and atomic ledger updates. */
internal interface EnterpriseReturnActions {
    suspend fun createSaleReturn(
        saleReturn: SaleReturnEntity,
        lines: List<SaleReturnLineEntity>
    )
    suspend fun createPurchaseReturn(
        purchaseReturn: PurchaseReturnEntity,
        lines: List<PurchaseReturnLineEntity>
    )
}

/** Behavior-preserving adapter over the existing transactional return operations. */
internal class RoomEnterpriseReturnActions(
    private val dao: GestionProDao
) : EnterpriseReturnActions {
    override suspend fun createSaleReturn(
        saleReturn: SaleReturnEntity,
        lines: List<SaleReturnLineEntity>
    ) {
        dao.createSaleReturn(saleReturn, lines)
    }

    override suspend fun createPurchaseReturn(
        purchaseReturn: PurchaseReturnEntity,
        lines: List<PurchaseReturnLineEntity>
    ) {
        dao.createPurchaseReturn(purchaseReturn, lines)
    }
}


/** Directory commands isolate customer, supplier and catalog lifecycle writes from Compose. */
internal interface EnterpriseDirectoryActions {
    suspend fun insertCustomer(customer: CustomerEntity)
    suspend fun updateCustomerWithOpeningBalance(
        customerId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    )
    suspend fun setCustomerActive(customerId: String, active: Boolean): Int
    suspend fun insertSupplier(supplier: SupplierEntity)
    suspend fun updateSupplierWithOpeningBalance(
        supplierId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    )
    suspend fun setSupplierActive(supplierId: String, active: Boolean): Int
    suspend fun setProductActive(productId: String, active: Boolean, updatedAt: String): Int
    suspend fun createProductWithOpeningStock(
        product: ProductEntity,
        additionalBarcodes: List<String> = emptyList()
    )
    suspend fun updateProductDetails(
        productId: String,
        sku: String,
        name: String,
        description: String,
        costCents: Long,
        priceCents: Long,
        leadTimeDays: Int,
        safetyStockDays: Int,
        updatedAt: String
    ): Int
}

/** Legacy Room adapter; this boundary does not yet enforce tenant or branch ownership. */
internal class RoomEnterpriseDirectoryActions(
    private val dao: GestionProDao
) : EnterpriseDirectoryActions {
    override suspend fun insertCustomer(customer: CustomerEntity) =
        dao.insertCustomer(customer)

    override suspend fun updateCustomerWithOpeningBalance(
        customerId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    ) = dao.updateCustomerWithOpeningBalance(
        customerId, name, document, phone, address, amountCents, businessDate
    )

    override suspend fun setCustomerActive(customerId: String, active: Boolean) =
        dao.setCustomerActive(customerId, active)

    override suspend fun insertSupplier(supplier: SupplierEntity) =
        dao.insertSupplier(supplier)

    override suspend fun updateSupplierWithOpeningBalance(
        supplierId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    ) = dao.updateSupplierWithOpeningBalance(
        supplierId, name, document, phone, address, amountCents, businessDate
    )

    override suspend fun setSupplierActive(supplierId: String, active: Boolean) =
        dao.setSupplierActive(supplierId, active)

    override suspend fun setProductActive(productId: String, active: Boolean, updatedAt: String) =
        dao.setProductActive(productId, active, updatedAt)

    override suspend fun createProductWithOpeningStock(
        product: ProductEntity,
        additionalBarcodes: List<String>
    ) = dao.createProductWithOpeningStock(product, additionalBarcodes)

    override suspend fun updateProductDetails(
        productId: String,
        sku: String,
        name: String,
        description: String,
        costCents: Long,
        priceCents: Long,
        leadTimeDays: Int,
        safetyStockDays: Int,
        updatedAt: String
    ) = dao.updateProductDetails(
        productId, sku, name, description, costCents, priceCents,
        leadTimeDays, safetyStockDays, updatedAt
    )
}

/** Cancellation commands keep inventory reversal rules inside the existing Room transactions. */
internal interface EnterpriseCancellationActions {
    suspend fun cancelUnpaidSale(saleId: String, cancelledAt: String)
    suspend fun cancelUnpaidPurchase(purchaseId: String, cancelledAt: String)
}

/** Legacy Room adapter; it does not yet apply tenant or branch authorization. */
internal class RoomEnterpriseCancellationActions(
    private val dao: GestionProDao
) : EnterpriseCancellationActions {
    override suspend fun cancelUnpaidSale(saleId: String, cancelledAt: String) =
        dao.cancelUnpaidSale(saleId, cancelledAt)

    override suspend fun cancelUnpaidPurchase(purchaseId: String, cancelledAt: String) =
        dao.cancelUnpaidPurchase(purchaseId, cancelledAt)
}

/** Financial period and opening-balance commands; delegates unchanged transactional rules to Room. */
internal interface EnterpriseFinancialActions {
    suspend fun recordCashOpeningBalance(balance: CashOpeningBalanceEntity)
    suspend fun recordBankOpeningBalance(balance: BankOpeningBalanceEntity)
    suspend fun closePeriod(month: String, closedAt: String): PeriodClosingEntity
}

/** Legacy Room adapter. This boundary does not imply tenant/branch authorization or financial scoping. */
internal class RoomEnterpriseFinancialActions(
    private val dao: GestionProDao
) : EnterpriseFinancialActions {
    override suspend fun recordCashOpeningBalance(balance: CashOpeningBalanceEntity) =
        dao.recordCashOpeningBalance(balance)

    override suspend fun recordBankOpeningBalance(balance: BankOpeningBalanceEntity) =
        dao.recordBankOpeningBalance(balance)

    override suspend fun closePeriod(month: String, closedAt: String) =
        dao.closePeriod(month, closedAt)
}

