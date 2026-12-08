package com.fadetechs.conviene.data

import android.content.Context
import androidx.work.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.auth.AccountSession
import com.fadetechs.conviene.core.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MarketHttpFailure(val status:Int,val errorCode:String):Exception(errorCode)
@Singleton class MarketClient @Inject constructor(private val session:AccountSession,private val prefs:Preferences) {
    suspend inline fun <reified T> get(path:String):T = codec.decodeFromString(request("GET",path,null))
    suspend inline fun <reified T,reified R> send(method:String,path:String,body:T):R = codec.decodeFromString(request(method,path,codec.encodeToString(body)))
    suspend fun request(method:String,path:String,body:String?):String {
        require(path.startsWith("/v1/") && !path.contains(".."))
        val owner=prefs.owner.first(); val token=session.token()
        val expectedOwner=currentCoroutineContext()[OwnerScope]?.owner
        require(expectedOwner==null || owner==expectedOwner) { "La cuenta cambió" }
        return withContext(Dispatchers.IO) {
            val base=marketEndpoint(BuildConfig.BILLING_API_URL,BuildConfig.DEBUG)
            val connection=URI(base.toString().trimEnd('/')+path).toURL().openConnection() as HttpURLConnection
            try {
                require(prefs.owner.first()==owner) { "La cuenta cambió" }
                connection.requestMethod=method; connection.connectTimeout=10000; connection.readTimeout=15000; connection.instanceFollowRedirects=false
                connection.setRequestProperty("Authorization","Bearer $token"); connection.setRequestProperty("Accept","application/json")
                if(body!=null) { connection.doOutput=true; connection.setRequestProperty("Content-Type","application/json"); connection.outputStream.use { it.write(body.toByteArray()) } }
                val status=connection.responseCode
                // A misconfigured API or expired JWT is not proof that Clerk revoked the local account.
                if(status==401) throw MarketHttpFailure(status,"SESSION_REFRESH_REQUIRED")
                if(status !in 200..299) throw MarketHttpFailure(status,when(status){409->"CONSENT_CHANGED";429->"RATE_LIMIT";else->"MARKET_UNAVAILABLE"})
                val bytes=java.io.ByteArrayOutputStream()
                connection.inputStream.use { input -> val chunk=ByteArray(8192); while(true) { val n=input.read(chunk); if(n<0) break; require(bytes.size()+n<=2*1024*1024); bytes.write(chunk,0,n) } }
                require(prefs.owner.first()==owner) { "La cuenta cambió" }
                bytes.toString(Charsets.UTF_8.name())
            } finally { connection.disconnect() }
        }
    }
}
fun scheduleMarketSync(context:Context) {
    val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val request=OneTimeWorkRequestBuilder<MarketSyncWorker>().setConstraints(constraints)
        .setInitialDelay(kotlin.random.Random.nextLong(1,60),TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
    WorkManager.getInstance(context).enqueueUniqueWork("market-sync",ExistingWorkPolicy.KEEP,request)
    val periodic=PeriodicWorkRequestBuilder<MarketSyncWorker>(15,TimeUnit.MINUTES).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("market-sync-periodic",ExistingPeriodicWorkPolicy.KEEP,periodic)
}
@EntryPoint @InstallIn(SingletonComponent::class) interface MarketWorkerDependencies {
    fun preferences():Preferences
    fun database():ConvieneDatabase
    fun client():MarketClient
    fun contribution():MarketContribution
    fun outbox():MarketOutbox
}
class MarketSyncWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val deps=EntryPointAccessors.fromApplication(applicationContext,MarketWorkerDependencies::class.java)
        val prefs=deps.preferences(); val db=deps.database(); val client=deps.client()
        if(prefs.account.first()==null) return Result.success()
        val owner=prefs.owner.first()
        try {
            if(prefs.marketControl.first()!=null) deps.contribution().flushControl()
            deps.outbox().replay()
            db.marketQueue().expire(System.currentTimeMillis()-7*86_400_000L)
            db.marketQueue().expireSeen(System.currentTimeMillis()-7*86_400_000L)
            repeat(10) {
                val consent=prefs.marketConsent.first()
                if(!consent.enabled || consent.version==null || prefs.owner.first()!=owner) { db.marketQueue().clear(owner); return Result.success() }
                val batch=db.marketQueue().batch(owner)
                if(batch.isEmpty()) return Result.success()
                val response=client.send<OfferBatch,BatchReceipt>("POST","/v1/market/offers/batch",OfferBatch(consent.version!!,batch.map { codec.decodeFromString<MarketOffer>(it.payload) }))
                require(response.accepted+response.duplicates==batch.size)
                batch.forEach { db.marketQueue().acknowledge(owner,it.eventId,it.revision) }
            }
            return Result.retry()
        } catch(e:CancellationException) { throw e }
        catch(e:MarketHttpFailure) {
            if(e.status==409) {
                runCatching { client.get<ContributionConsent>("/v1/market/consent") }.getOrNull()?.let {server->
                    if(prefs.owner.first()==owner && prefs.marketControl.first()==null && prefs.marketConsent.first().enabled) {
                        // A remote consent revision may represent withdrawal or a different city.
                        // Do not relabel old queued observations with that new authorization.
                        prefs.saveMarketConsent(server.copy(enabled=false,enabledAt=null),owner)
                        db.marketQueue().clear(owner)
                    }
                }
            }
            return if(e.status==401) Result.failure() else Result.retry()
        } catch(_:Exception) { return Result.retry() }
    }
}
@Singleton class MarketContribution @Inject constructor(@ApplicationContext private val context:Context,private val client:MarketClient,private val prefs:Preferences,private val db:ConvieneDatabase) {
    private val operations=Mutex()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    init {scope.launch {prefs.account.collect {subject->if(subject!=null && (prefs.marketConsent.first().enabled || prefs.marketControl.first()!=null))scheduleMarketSync(context)}}}
    suspend fun setConsent(enabled:Boolean,region:String?):ContributionConsent = operations.withLock {
        val owner=prefs.owner.first()
        // Disable local collection before attempting any network operation.
        if(!enabled) {
            prefs.saveMarketConsent(ContributionConsent(false,region))
            WorkManager.getInstance(context).cancelUniqueWork("market-sync")
            WorkManager.getInstance(context).cancelUniqueWork("market-sync-periodic")
            db.marketQueue().clear(owner)
            prefs.saveMarketControl("DISABLE")
            try { flushLocked(owner) } catch(e:CancellationException){throw e} catch(_:Exception){scheduleMarketSync(context)}
            return@withLock prefs.marketConsent.first()
        }
        val policy=client.get<MarketPolicy>("/v1/market/policy")
        if(prefs.marketPolicy.first()!=policy) {
            prefs.saveMarketPolicy(policy)
            error("La política estadística cambió. Revisa sus plazos y confirma nuevamente")
        }
        val server=client.get<ContributionConsent>("/v1/market/consent")
        val result=client.send<ContributionConsent,ContributionConsent>("PUT","/v1/market/consent",ContributionConsent(enabled,region,server.version))
        require(prefs.owner.first()==owner)
        prefs.saveMarketConsent(result,owner)
        prefs.saveMarketControl(null)
        if(enabled) scheduleMarketSync(context)
        result
    }
    suspend fun flushControl() = operations.withLock {flushLocked(prefs.owner.first())}
    private suspend fun flushLocked(owner:String) {
        val operation=prefs.marketControl.first() ?: return
        require(prefs.owner.first()==owner)
        val server=client.get<ContributionConsent>("/v1/market/consent")
        val result=client.send<ContributionConsent,ContributionConsent>("PUT","/v1/market/consent",ContributionConsent(false,null,server.version))
        if(operation=="DELETE") client.request("DELETE","/v1/market/contributions",null)
        require(prefs.owner.first()==owner)
        prefs.saveMarketConsent(result,owner);prefs.saveMarketControl(null)
    }
    suspend fun deleteContributions() = operations.withLock {
        val owner=prefs.owner.first()
        prefs.saveMarketConsent(ContributionConsent(false,null));db.marketQueue().clear(owner);prefs.saveMarketControl("DELETE")
        try{flushLocked(owner)}catch(e:CancellationException){throw e}catch(_:Exception){scheduleMarketSync(context)}
    }
}
