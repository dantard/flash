package com.kneadingcat.flash

import android.app.Activity
import android.util.Log
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * In-app tips through Google Play Billing.
 *
 * Tips are consumable one-time products, so they can be bought again. They must exist in the
 * Play Console with the ids in [PRODUCT_IDS]; when the app isn't installed from Play (or the
 * products aren't set up yet) the state is [State.Unavailable].
 */
class DonationManager(
    private val activity: Activity,
    private val onState: (State) -> Unit
) {
    sealed class State {
        object Loading : State()
        object Unavailable : State()
        data class Ready(val products: List<ProductDetails>) : State()
        object Pending : State()
        object Thanks : State()
    }

    private val client: BillingClient = BillingClient.newBuilder(activity)
        .setListener { result, purchases -> onPurchasesUpdated(result, purchases) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        post(State.Loading)
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingResponseCode.OK) {
                    Log.d(TAG, "Billing unavailable: ${result.responseCode} ${result.debugMessage}")
                    post(State.Unavailable)
                    return
                }
                consumeLeftovers()
                queryProducts()
            }
            override fun onBillingServiceDisconnected() { /* auto-reconnection is enabled */ }
        })
    }

    fun end() = client.endConnection()

    fun donate(product: ProductDetails) {
        val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product)
        product.oneTimePurchaseOfferDetails?.offerToken?.let { params.setOfferToken(it) }
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params.build())).build()
        val result = client.launchBillingFlow(activity, flow)
        if (result.responseCode != BillingResponseCode.OK) Log.d(TAG, "Billing flow failed: ${result.debugMessage}")
    }

    private fun queryProducts() {
        val products = PRODUCT_IDS.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { result, details ->
            val list = details.productDetailsList
                .filter { it.oneTimePurchaseOfferDetails != null }
                .sortedBy { it.oneTimePurchaseOfferDetails?.priceAmountMicros ?: 0L }
            post(if (result.responseCode == BillingResponseCode.OK && list.isNotEmpty()) State.Ready(list) else State.Unavailable)
        }
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        if (result.responseCode != BillingResponseCode.OK || purchases == null) return // cancelled or failed
        purchases.forEach { purchase ->
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> consume(purchase) { post(State.Thanks) }
                Purchase.PurchaseState.PENDING -> post(State.Pending)
            }
        }
    }

    /** A tip bought but not consumed (app closed mid-way, pending payment completed later). */
    private fun consumeLeftovers() {
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) return@queryPurchasesAsync
            purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }.forEach { consume(it) {} }
        }
    }

    private fun consume(purchase: Purchase, onDone: () -> Unit) {
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { result, _ ->
            if (result.responseCode == BillingResponseCode.OK) onDone()
            else Log.d(TAG, "Consume failed: ${result.debugMessage}")
        }
    }

    private fun post(state: State) = activity.runOnUiThread { if (!activity.isFinishing) onState(state) }

    companion object {
        private const val TAG = "Donations"
        /** Create these as one-time (consumable) in-app products in the Play Console. */
        val PRODUCT_IDS = listOf("donate_small", "donate_medium", "donate_large")
    }
}
