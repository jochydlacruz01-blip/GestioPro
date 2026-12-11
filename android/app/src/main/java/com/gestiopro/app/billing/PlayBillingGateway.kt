package com.gestiopro.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Thin Google Play Billing transport for the PrimordiaSyn subscription.
 *
 * Security boundary: this class never grants an entitlement and never acknowledges a
 * purchase. A purchase token must be verified by the trusted backend using the Google
 * Play Developer API before the app enables paid features. Do not persist or log tokens.
 *
 * The product ID below is a proposed immutable Play Console identifier. Create the
 * matching subscription in Play Console before enabling any purchase UI.
 */
class PlayBillingGateway(
    context: Context,
    private val onPurchasesUpdated: (BillingResult, List<Purchase>?) -> Unit
) : PurchasesUpdatedListener, AutoCloseable {

    companion object {
        const val SUBSCRIPTION_PRODUCT_ID = "primordiasyn_subscription"
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    val isReady: Boolean
        get() = billingClient.isReady

    fun connect(onConnected: (BillingResult) -> Unit) {
        if (billingClient.isReady) {
            onConnected(
                BillingResult.newBuilder()
                    .setResponseCode(BillingClient.BillingResponseCode.OK)
                    .setDebugMessage("Billing connection already ready")
                    .build()
            )
            return
        }

        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                onConnected(billingResult)
            }

            override fun onBillingServiceDisconnected() {
                // The owner must reconnect before issuing another Billing request.
            }
        })
    }

    fun querySubscription(
        onResult: (BillingResult, List<ProductDetails>) -> Unit
    ) {
        if (!billingClient.isReady) {
            onResult(notReadyResult(), emptyList())
            return
        }

        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(SUBSCRIPTION_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        billingClient.queryProductDetailsAsync(params) { result, details ->
            onResult(result, details.productDetailsList)
        }
    }

    /**
     * Launch only with a fresh ProductDetails instance and an offerToken returned by
     * querySubscription. Google Play renders the authoritative localized price/terms.
     */
    fun launchSubscription(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String
    ): BillingResult {
        if (!billingClient.isReady) return notReadyResult()

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .setOfferToken(offerToken)
            .build()
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        return billingClient.launchBillingFlow(activity, params)
    }

    fun queryExistingSubscriptions(
        onResult: (BillingResult, List<Purchase>) -> Unit
    ) {
        if (!billingClient.isReady) {
            onResult(notReadyResult(), emptyList())
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            onResult(result, purchases)
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        onPurchasesUpdated.invoke(billingResult, purchases)
    }

    override fun close() {
        billingClient.endConnection()
    }

    private fun notReadyResult(): BillingResult =
        BillingResult.newBuilder()
            .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
            .setDebugMessage("Google Play Billing is not connected")
            .build()
}
