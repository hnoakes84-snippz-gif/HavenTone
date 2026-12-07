package com.example.billing

import android.app.Activity
import android.content.Context
import android.util.Log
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
import com.example.data.model.PlanTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BillingOffer(
    val tier: PlanTier,
    val productId: String,
    val title: String,
    val formattedPrice: String,
    val billingPeriodLabel: String,
    val badge: String = "",
    val highlights: List<String> = emptyList(),
    val productDetails: ProductDetails? = null
)

sealed interface BillingUiStatus {
    data object Connecting : BillingUiStatus
    data class Ready(val offers: List<BillingOffer>) : BillingUiStatus
    data class StoreUnavailable(val message: String, val fallbackCatalog: List<BillingOffer>) : BillingUiStatus
}

class BillingManager(
    context: Context,
    private val userIdProvider: () -> String?,
    private val onPurchaseNeedsVerification: (PendingPurchaseVerification) -> Unit
) : PurchasesUpdatedListener {

    private val defaultCatalog = listOf(
        BillingOffer(
            tier = PlanTier.PRO_MONTHLY,
            productId = PRODUCT_PRO_MONTHLY,
            title = "HavenTone Pro",
            formattedPrice = "$8.99",
            billingPeriodLabel = "per month",
            badge = "Popular",
            highlights = listOf(
                "Unlimited analyses & screenshot vision",
                "Full red-flag & verbatim pattern quotes",
                "90-day trajectory & AI coach evaluations"
            )
        ),
        BillingOffer(
            tier = PlanTier.PRO_ANNUAL,
            productId = PRODUCT_PRO_ANNUAL,
            title = "HavenTone Pro Annual",
            formattedPrice = "$69.99",
            billingPeriodLabel = "per year (Save 35%)",
            badge = "7-Day Trial",
            highlights = listOf(
                "Everything in Pro Monthly",
                "7-day free trial included",
                "Billed annually at 35% savings"
            )
        ),
        BillingOffer(
            tier = PlanTier.PLUS_MONTHLY,
            productId = PRODUCT_PLUS_MONTHLY,
            title = "HavenTone Plus",
            formattedPrice = "$14.99",
            billingPeriodLabel = "per month",
            badge = "Deep Insights",
            highlights = listOf(
                "Everything in Pro + 365D deep-dive",
                "Cross-thread pattern & baseline comparisons",
                "Exportable decrypted reflection reports"
            )
        ),
        BillingOffer(
            tier = PlanTier.PLUS_ANNUAL,
            productId = PRODUCT_PLUS_ANNUAL,
            title = "HavenTone Plus Annual",
            formattedPrice = "$119.99",
            billingPeriodLabel = "per year (Save 33%)",
            badge = "Best Value",
            highlights = listOf(
                "All Deep Insights & therapy-prep exports",
                "7-day free trial included",
                "Priority cross-device E2EE sync"
            )
        )
    )

    private val _billingStatus = MutableStateFlow<BillingUiStatus>(BillingUiStatus.Connecting)
    val billingStatus: StateFlow<BillingUiStatus> = _billingStatus.asStateFlow()

    private val _lastPurchaseMessage = MutableStateFlow<String?>(null)
    val lastPurchaseMessage: StateFlow<String?> = _lastPurchaseMessage.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            querySubscriptions()
            return
        }
        _billingStatus.value = BillingUiStatus.Connecting
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    querySubscriptions()
                    queryExistingPurchases()
                } else {
                    Log.w(TAG, "Billing setup unavailable: ${result.debugMessage}")
                    _billingStatus.value = BillingUiStatus.StoreUnavailable(
                        message = "Google Play Billing is unavailable in this preview (${result.debugMessage.ifBlank { "code ${result.responseCode}" }}).",
                        fallbackCatalog = defaultCatalog
                    )
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Billing service disconnected")
            }
        })
    }

    private fun querySubscriptions() {
        val productIds = listOf(
            PRODUCT_PRO_MONTHLY,
            PRODUCT_PRO_ANNUAL,
            PRODUCT_PLUS_MONTHLY,
            PRODUCT_PLUS_ANNUAL
        )
        val products = productIds.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK && detailsList.isNotEmpty()) {
                val fallbackById = defaultCatalog.associateBy { it.productId }
                val mapped = detailsList.mapNotNull { details ->
                    val fallback = fallbackById[details.productId] ?: return@mapNotNull null
                    val offer = details.subscriptionOfferDetails?.firstOrNull()
                    val price = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
                        ?: fallback.formattedPrice
                    fallback.copy(
                        title = details.name.ifBlank { fallback.title },
                        formattedPrice = price,
                        productDetails = details
                    )
                }.sortedBy { defaultCatalog.indexOfFirst { def -> def.productId == it.productId } }
                _billingStatus.value = BillingUiStatus.Ready(mapped.ifEmpty { defaultCatalog })
            } else {
                _billingStatus.value = BillingUiStatus.StoreUnavailable(
                    message = "Pro & Plus SKUs are configured for Google Play Console (${result.debugMessage.ifBlank { "no active Play offers" }}).",
                    fallbackCatalog = defaultCatalog
                )
            }
        }
    }

    fun queryExistingPurchases() {
        if (!billingClient.isReady) {
            _lastPurchaseMessage.value = "Google Play Billing service is not connected in this preview."
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                if (purchases.isEmpty()) {
                    _lastPurchaseMessage.value = "No active Play Store subscriptions found for this account."
                } else {
                    purchases.forEach { submitPurchaseForServerVerification(it) }
                }
            }
        }
    }

    fun launchSubscriptionFlow(activity: Activity, offer: BillingOffer) {
        val details = offer.productDetails
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken
        if (!billingClient.isReady || details == null || offerToken.isNullOrBlank()) {
            _lastPurchaseMessage.value =
                "Play Store checkout requires configured Pro/Plus SKUs in Google Play Console."
            return
        }

        val uid = userIdProvider()
        if (uid.isNullOrBlank()) {
            _lastPurchaseMessage.value = "Sign in with Google before starting checkout."
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offerToken)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .setObfuscatedAccountId(EntitlementVerificationClient.obfuscatedAccountIdForUser(uid))
            .build()
        billingClient.launchBillingFlow(activity, flowParams)
    }

    fun clearMessage() {
        _lastPurchaseMessage.value = null
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { submitPurchaseForServerVerification(it) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _lastPurchaseMessage.value = "Subscription checkout cancelled."
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryExistingPurchases()
            }
            else -> {
                _lastPurchaseMessage.value = "Billing error: ${result.debugMessage}"
            }
        }
    }

    private fun submitPurchaseForServerVerification(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            _lastPurchaseMessage.value = "Payment pending confirmation. Entitlement unlocks once settled."
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return

        val productId = purchase.products.firstOrNull {
            it == PRODUCT_PRO_MONTHLY ||
                it == PRODUCT_PRO_ANNUAL ||
                it == PRODUCT_PLUS_MONTHLY ||
                it == PRODUCT_PLUS_ANNUAL
        } ?: return

        val uid = userIdProvider() ?: return
        val obfuscatedAccountId = purchase.accountIdentifiers?.obfuscatedAccountId
            ?: EntitlementVerificationClient.obfuscatedAccountIdForUser(uid)

        _lastPurchaseMessage.value = "Verifying subscription with Play & HavenTone server…"
        onPurchaseNeedsVerification(
            PendingPurchaseVerification(
                productId = productId,
                purchaseToken = purchase.purchaseToken,
                orderId = purchase.orderId,
                obfuscatedAccountId = obfuscatedAccountId,
                alreadyAcknowledgedOnClient = purchase.isAcknowledged
            )
        )
    }

    fun endConnection() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    companion object {
        private const val TAG = "BillingManager"
        const val PRODUCT_PRO_MONTHLY = "haventone_pro_monthly"
        const val PRODUCT_PRO_ANNUAL = "haventone_pro_annual"
        const val PRODUCT_PLUS_MONTHLY = "haventone_plus_monthly"
        const val PRODUCT_PLUS_ANNUAL = "haventone_plus_annual"
    }
}
