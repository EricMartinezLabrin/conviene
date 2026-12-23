package com.fadetechs.conviene.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.auth.AccountSession
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.net.HttpURLConnection
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Plan(val product: ProductDetails, val offer: ProductDetails.SubscriptionOfferDetails) {
    val title get() = if (offer.basePlanId == "annual") "Anual" else "Mensual"
    internal val phases get() = offer.pricingPhases.pricingPhaseList.map {
        PricePhase(it.formattedPrice, it.billingPeriod, it.priceAmountMicros, it.billingCycleCount, when (it.recurrenceMode) {
            ProductDetails.RecurrenceMode.INFINITE_RECURRING -> Recurrence.INFINITE
            ProductDetails.RecurrenceMode.FINITE_RECURRING -> Recurrence.FINITE
            ProductDetails.RecurrenceMode.NON_RECURRING -> Recurrence.ONCE
            else -> Recurrence.UNKNOWN
        }, it.priceCurrencyCode)
    }
    val price get() = describePricing(phases)
    val headlinePrice get() = phases.firstOrNull()?.formattedPrice.orEmpty()
    val headlinePeriod get() = phases.firstOrNull()?.let {
        if(it.recurrence == Recurrence.INFINITE) "cada ${billingPeriodLabel(it.billingPeriod)}" else "al comenzar"
    }.orEmpty()
    val renewal get() = renewalTerms(phases)
    val hasTrial get() = phases.firstOrNull()?.let { it.priceAmountMicros == 0L && it.recurrence != Recurrence.INFINITE } == true
}
@Singleton class Subscriptions @Inject constructor(@ApplicationContext context: Context, private val prefs: Preferences, private val session: AccountSession) : PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val plans = MutableStateFlow<List<Plan>>(emptyList())
    val catalogMessage = MutableStateFlow("")
    val message = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    private val mutex = Mutex()
    private val client by lazy { BillingClient.newBuilder(context).setListener(this)
        .enableAutoServiceReconnection()
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).build() }
    private val disabledMessage get() = if(BuildConfig.DEBUG) "Google Play deshabilitado en desarrollo" else "Para comprar o renovar tu mensualidad, habla con tu distribuidor."
    fun connect() {
        if(!BuildConfig.PLAY_BILLING_ENABLED) {message.value=disabledMessage;return}
        if (client.isReady) { scope.launch { refresh() }; return }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) scope.launch { refresh() }
                else message.value = "Google Play no está disponible: ${result.debugMessage}"
            }
            override fun onBillingServiceDisconnected() { message.value = "Conexión con Google Play interrumpida; vuelve a intentar" }
        })
    }
    private suspend fun purchases(): List<Purchase> = suspendCancellableCoroutine { continuation ->
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
            if (continuation.isActive) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) continuation.resume(purchases)
                else continuation.resumeWithException(IllegalStateException("No se pudieron consultar las compras"))
            }
        }
    }
    suspend fun refresh() = mutex.withLock {
        if(!BuildConfig.PLAY_BILLING_ENABLED) {message.value=disabledMessage;return@withLock}
        if(prefs.account.first()==null)return@withLock
        val owner=prefs.owner.first()
        if (!client.isReady) { connect(); return@withLock }
        busy.value = true
        try {
            // Catalog availability and existing purchases are independent: a catalog failure must
            // remain visible without preventing restoration of an already-owned subscription.
            try {
                val available = queryPlans()
                if(prefs.owner.first()!=owner)return@withLock
                plans.value = available
                catalogMessage.value = ""
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                if(prefs.owner.first()!=owner)return@withLock
                plans.value = emptyList()
                catalogMessage.value = e.message ?: "No se pudieron cargar los planes de Google Play. Vuelve a consultar con conexión."
            }
            val owned = purchases().filter { "conviene_premium" in it.products }
            val purchased = owned.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            if (purchased.isEmpty()) {
                prefs.saveEntitlement(Entitlement(status = if (owned.any { it.purchaseState == Purchase.PurchaseState.PENDING }) "PENDING" else "INACTIVE"),owner)
                message.value = if (owned.isEmpty()) "No hay una suscripción activa en esta cuenta de Google Play" else "Compra pendiente; aún no concede acceso"
            } else {
                val values = purchased.map { verify(it.purchaseToken, owner) }
                val best = values.filter { it.active }.maxByOrNull { it.expiresAt } ?: values.maxBy { it.expiresAt }
                prefs.saveEntitlement(best,owner)
                message.value = if (best.active) "Suscripción verificada" else "Suscripción sin acceso activo"
            }
        } catch(e:CancellationException) { throw e }
        catch (e: Exception) { message.value = e.message ?: "No se pudo verificar; se conserva el último acceso vigente" }
        finally { busy.value = false }
    }
    private suspend fun queryPlans(): List<Plan> = suspendCancellableCoroutine { continuation ->
        val product = QueryProductDetailsParams.Product.newBuilder().setProductId("conviene_premium").setProductType(BillingClient.ProductType.SUBS).build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, products ->
            if(!continuation.isActive)return@queryProductDetailsAsync
            if(result.responseCode != BillingClient.BillingResponseCode.OK) {
                continuation.resumeWithException(IllegalStateException("Google Play no pudo consultar los planes (código ${result.responseCode}). ${result.debugMessage}"))
                return@queryProductDetailsAsync
            }
            val available = products.productDetailsList.filter { it.productId=="conviene_premium" }.flatMap { p ->
                p.subscriptionOfferDetails.orEmpty().filter { it.basePlanId in setOf("monthly", "annual") }.groupBy { it.basePlanId }.map { (_, offers) ->
                    offers.map {Plan(p,it)}.firstOrNull {offersSevenDayTrial(it.phases)}
                        ?: Plan(p, offers.firstOrNull { it.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L } ?: offers.first())
                }
            }
            if(available.isEmpty()) {
                val detail=products.unfetchedProductList.joinToString { "${it.productId}: ${it.statusCode}" }
                val reason=if(products.productDetailsList.isEmpty())
                    "Google Play no devolvió el producto Premium para esta cuenta. Comprueba el país de Play y la disponibilidad de la prueba."
                else "Google Play devolvió el producto, pero no una oferta mensual o anual disponible para esta cuenta."
                continuation.resumeWithException(IllegalStateException(reason + if(detail.isNotBlank()) " Detalle: $detail." else ""))
            } else continuation.resume(available)
        }
    }
    private suspend fun verify(token: String, owner: String): Entitlement = withContext(Dispatchers.IO) {
        val sessionToken = session.token()
        require(prefs.owner.first() == owner) { "La cuenta cambió; vuelve a consultar el acceso" }
        val endpoint = billingVerificationEndpoint(BuildConfig.BILLING_API_URL)
        val connection = endpoint.toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"; connection.connectTimeout = 15_000; connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false; connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $sessionToken")
            connection.outputStream.use { it.write(codec.encodeToString(PurchaseRequest(token, "conviene_premium")).toByteArray()) }
            check(connection.responseCode == 200) { "El servidor no pudo verificar la suscripción (${connection.responseCode})" }
            val result = codec.decodeFromString<Entitlement>(connection.inputStream.bufferedReader().use { it.readText() })
            // Use the verified server expiry; local verification timestamp starts the bounded offline window.
            result.copy(verifiedAt = System.currentTimeMillis())
        } finally { connection.disconnect() }
    }
    fun buy(activity: Activity, plan: Plan) {
        if(!BuildConfig.PLAY_BILLING_ENABLED) {message.value=disabledMessage;return}
        try {
            billingVerificationEndpoint(BuildConfig.BILLING_API_URL)
        } catch (e: IllegalArgumentException) {
            message.value = e.message ?: "El servidor de suscripciones no está configurado"
            return
        }
        scope.launch {
            try {
                val subject = prefs.account.first() ?: error("Inicia sesión para comprar")
                session.token()
                require(prefs.account.first() == subject) { "La cuenta cambió; vuelve a abrir la compra" }
                val details = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(plan.product).setOfferToken(plan.offer.offerToken).build()
                val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(details))
                    .setObfuscatedAccountId(accountOwner(subject)).build()
                val result = client.launchBillingFlow(activity, params)
                if (result.responseCode != BillingClient.BillingResponseCode.OK) message.value = "No se pudo abrir la compra: ${result.debugMessage}"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "No se pudo abrir la compra" }
        }
    }
    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch { refresh() }
            BillingClient.BillingResponseCode.USER_CANCELED -> message.value = "Compra cancelada"
            else -> message.value = "No se completó la compra: ${result.debugMessage}"
        }
    }
}
