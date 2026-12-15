package com.gestiopro.app.data.local

/**
 * Narrow persistence boundary for the customer/supplier account statement UI.
 *
 * This is a legacy Room adapter only. It deliberately does not claim tenant or
 * branch isolation; those scopes must be introduced with the authenticated
 * Enterprise context and the approved persistence migration.
 */
interface AccountStatementDataSource {
    suspend fun customerAccountStatement(customerId: String): List<AccountStatementRow>
    suspend fun customerOpeningBalancePaymentHistory(customerId: String): List<CustomerOpeningBalancePaymentEntity>
    suspend fun allPaymentsForCustomer(customerId: String): List<PaymentEntity>

    suspend fun supplierAccountStatement(supplierId: String): List<AccountStatementRow>
    suspend fun supplierOpeningBalancePaymentHistory(supplierId: String): List<SupplierOpeningBalancePaymentEntity>
    suspend fun allSupplierPaymentsForSupplier(supplierId: String): List<SupplierPaymentEntity>

    suspend fun reverseSalePayment(paymentId: String, reversedAt: String, reason: String): Boolean
    suspend fun reverseCustomerOpeningBalancePayment(paymentId: String, reversedAt: String, reason: String): Boolean
    suspend fun reverseSupplierPayment(paymentId: String, reversedAt: String, reason: String): Boolean
    suspend fun reverseSupplierOpeningBalancePayment(paymentId: String, reversedAt: String, reason: String): Boolean
}

/** Delegates each operation unchanged to the existing Room DAO transaction/query. */
internal class RoomAccountStatementDataSource(
    private val dao: GestionProDao
) : AccountStatementDataSource {
    override suspend fun customerAccountStatement(customerId: String) =
        dao.customerAccountStatement(customerId)

    override suspend fun customerOpeningBalancePaymentHistory(customerId: String) =
        dao.customerOpeningBalancePaymentHistory(customerId)

    override suspend fun allPaymentsForCustomer(customerId: String) =
        dao.allPaymentsForCustomer(customerId)

    override suspend fun supplierAccountStatement(supplierId: String) =
        dao.supplierAccountStatement(supplierId)

    override suspend fun supplierOpeningBalancePaymentHistory(supplierId: String) =
        dao.supplierOpeningBalancePaymentHistory(supplierId)

    override suspend fun allSupplierPaymentsForSupplier(supplierId: String) =
        dao.allSupplierPaymentsForSupplier(supplierId)

    override suspend fun reverseSalePayment(paymentId: String, reversedAt: String, reason: String) =
        dao.reverseSalePayment(paymentId, reversedAt, reason)

    override suspend fun reverseCustomerOpeningBalancePayment(paymentId: String, reversedAt: String, reason: String) =
        dao.reverseCustomerOpeningBalancePayment(paymentId, reversedAt, reason)

    override suspend fun reverseSupplierPayment(paymentId: String, reversedAt: String, reason: String) =
        dao.reverseSupplierPayment(paymentId, reversedAt, reason)

    override suspend fun reverseSupplierOpeningBalancePayment(paymentId: String, reversedAt: String, reason: String) =
        dao.reverseSupplierOpeningBalancePayment(paymentId, reversedAt, reason)
}
