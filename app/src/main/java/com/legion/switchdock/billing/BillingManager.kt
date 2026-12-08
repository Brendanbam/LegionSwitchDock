package com.legion.switchdock.billing

import android.app.Activity
import android.content.Context
import android.os.Build
import com.android.billingclient.api.AcknowledgePurchaseParams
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
import com.legion.switchdock.data.DockPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.TimeUnit

data class AccessState(
    val isUnlocked: Boolean = false,
    val trialRemainingMs: Long = BillingManager.TRIAL_DURATION_MS,
    val formattedPrice: String = BillingManager.FALLBACK_PRICE,
    val isLoading: Boolean = false,
    val statusMessage: String? = null
) {
    val hasAccess: Boolean
        get() = isUnlocked || trialRemainingMs > 0L

    val remainingDaysRoundedUp: Int
        get() = if (trialRemainingMs <= 0L) 0 else ((trialRemainingMs - 1L) / TimeUnit.DAYS.toMillis(1) + 1L).toInt()

    val remainingHoursRoundedUp: Int
        get() = if (trialRemainingMs <= 0L) 0 else ((trialRemainingMs - 1L) / TimeUnit.HOURS.toMillis(1) + 1L).toInt()
}

object BillingManager : PurchasesUpdatedListener {

    const val PRODUCT_ID_FULL_UNLOCK = "tablet_dock_full_unlock"
    const val FALLBACK_PRICE = "$4.99"
    val TRIAL_DURATION_MS: Long = TimeUnit.DAYS.toMillis(3)

    private var appContext: Context? = null
    private var billingClient: BillingClient? = null
    private var unlockProductDetails: ProductDetails? = null
    private var isConnecting = false

    private val _state = MutableStateFlow(AccessState())
    val state: StateFlow<AccessState> = _state.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        syncLocalTrialState(ctx)

        if (billingClient == null) {
            billingClient = BillingClient.newBuilder(ctx)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()
        }
        connectAndQuery()
    }

    fun refresh(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        syncLocalTrialState(ctx)
        connectAndQuery()
    }

    fun hasAccessSync(context: Context): Boolean {
        val ctx = context.applicationContext
        val prefs = DockPreferences(ctx)
        if (prefs.isProUnlocked) return true
        val startMs = ensureTrialStartMs(ctx, prefs)
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        return elapsed < TRIAL_DURATION_MS
    }

    private fun ensureTrialStartMs(context: Context, prefs: DockPreferences): Long {
        val now = System.currentTimeMillis()
        val installTime = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.firstInstallTime
        }.getOrDefault(now)

        val saved = prefs.trialStartedAtMs
        val effectiveStart = when {
            saved <= 0L -> minOf(now, installTime)
            installTime > 0L -> minOf(saved, installTime)
            else -> saved
        }
        if (saved != effectiveStart) {
            prefs.trialStartedAtMs = effectiveStart
        }
        return effectiveStart
    }

    private fun syncLocalTrialState(context: Context) {
        val prefs = DockPreferences(context)
        val startMs = ensureTrialStartMs(context, prefs)
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        val remaining = (TRIAL_DURATION_MS - elapsed).coerceAtLeast(0L)
        _state.update {
            it.copy(
                isUnlocked = prefs.isProUnlocked,
                trialRemainingMs = remaining
            )
        }
    }

    private fun connectAndQuery(onReady: (() -> Unit)? = null) {
        val client = billingClient ?: return
        if (client.isReady) {
            queryProductDetails()
            queryExistingPurchases(userInitiated = false)
            onReady?.invoke()
            return
        }
        if (isConnecting) return
        isConnecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                isConnecting = false
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProductDetails()
                    queryExistingPurchases(userInitiated = false)
                    onReady?.invoke()
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnecting = false
            }
        })
    }

    private fun queryProductDetails(onLoaded: ((ProductDetails?) -> Unit)? = null) {
        val client = billingClient ?: return
        if (!client.isReady) {
            onLoaded?.invoke(null)
            return
        }
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_FULL_UNLOCK)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            val details = if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                queryProductDetailsResult.productDetailsList.firstOrNull { it.productId == PRODUCT_ID_FULL_UNLOCK }
            } else {
                null
            }
            if (details != null) {
                unlockProductDetails = details
                val price = details.oneTimePurchaseOfferDetails?.formattedPrice ?: FALLBACK_PRICE
                _state.update { it.copy(formattedPrice = price) }
            }
            onLoaded?.invoke(details)
        }
    }

    private fun queryExistingPurchases(userInitiated: Boolean) {
        val client = billingClient ?: return
        if (!client.isReady) {
            if (userInitiated) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Google Play Billing is not available on this device."
                    )
                }
            }
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                if (userInitiated) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = "Could not check purchases (${billingResult.debugMessage})."
                        )
                    }
                }
                return@queryPurchasesAsync
            }

            val unlockPurchase = purchases.firstOrNull {
                it.products.contains(PRODUCT_ID_FULL_UNLOCK) &&
                    it.purchaseState == Purchase.PurchaseState.PURCHASED
            }

            if (unlockPurchase != null) {
                grantAndAcknowledge(unlockPurchase, restoredMessage = if (userInitiated) "Full version restored!" else null)
            } else {
                appContext?.let { ctx ->
                    DockPreferences(ctx).isProUnlocked = false
                    syncLocalTrialState(ctx)
                }
                if (userInitiated) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = "No previous purchase found for this Google account."
                        )
                    }
                }
            }
        }
    }

    fun launchUnlockPurchase(activity: Activity) {
        init(activity.applicationContext)
        _state.update { it.copy(isLoading = true, statusMessage = null) }

        val existingDetails = unlockProductDetails
        if (existingDetails != null && billingClient?.isReady == true) {
            startBillingFlow(activity, existingDetails)
            return
        }

        connectAndQuery {
            queryProductDetails { details ->
                if (details != null) {
                    activity.runOnUiThread { startBillingFlow(activity, details) }
                } else {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = "Unable to load Google Play product right now. Make sure you are signed into Google Play."
                        )
                    }
                }
            }
        }
    }

    private fun startBillingFlow(activity: Activity, details: ProductDetails) {
        val client = billingClient ?: return
        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()
        val result = client.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update {
                it.copy(
                    isLoading = false,
                    statusMessage = "Checkout could not start (${result.debugMessage})."
                )
            }
        }
    }

    fun restorePurchases(context: Context) {
        init(context.applicationContext)
        _state.update { it.copy(isLoading = true, statusMessage = "Checking Google Play purchases…") }
        val client = billingClient
        if (client != null && client.isReady) {
            queryExistingPurchases(userInitiated = true)
        } else {
            connectAndQuery {
                queryExistingPurchases(userInitiated = true)
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val list = purchases.orEmpty()
                val match = list.firstOrNull { it.products.contains(PRODUCT_ID_FULL_UNLOCK) }
                when (match?.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> {
                        grantAndAcknowledge(match, restoredMessage = "Full version unlocked! Thank you.")
                    }
                    Purchase.PurchaseState.PENDING -> {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                statusMessage = "Purchase is pending. Access will unlock automatically once Google Play confirms payment."
                            )
                        }
                    }
                    else -> {
                        _state.update { it.copy(isLoading = false) }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _state.update { it.copy(isLoading = false, statusMessage = null) }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryExistingPurchases(userInitiated = true)
            }
            else -> {
                _state.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Purchase failed (${billingResult.debugMessage})."
                    )
                }
            }
        }
    }

    private fun grantAndAcknowledge(purchase: Purchase, restoredMessage: String?) {
        appContext?.let { ctx ->
            DockPreferences(ctx).isProUnlocked = true
            syncLocalTrialState(ctx)
        }
        _state.update {
            it.copy(
                isUnlocked = true,
                isLoading = false,
                statusMessage = restoredMessage
            )
        }
        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient?.acknowledgePurchase(ackParams) { }
        }
    }
}
