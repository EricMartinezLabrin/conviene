package com.fadetechs.conviene.data

import androidx.room.*
import com.fadetechs.conviene.core.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

@Entity(tableName="market_queue",primaryKeys=["owner","eventId"],indices=[Index(value=["owner","observedAt"])])
data class QueuedMarketOffer(val eventId:String,val owner:String,val revision:Long,val observedAt:Long,val payload:String)
@Entity(tableName="market_seen",primaryKeys=["owner","eventId"],indices=[Index(value=["owner","observedAt"])])
data class SeenMarketOffer(val eventId:String,val owner:String,val revision:Long,val observedAt:Long,val payload:String)
@Dao interface MarketQueueDao {
    @Query("SELECT * FROM market_queue WHERE owner=:owner ORDER BY observedAt LIMIT 100") suspend fun batch(owner:String):List<QueuedMarketOffer>
    @Query("SELECT * FROM market_seen WHERE owner=:owner AND eventId=:id") suspend fun current(owner:String,id:String):QueuedMarketOffer?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun put(value:QueuedMarketOffer)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun seen(value:SeenMarketOffer)
    @Query("DELETE FROM market_queue WHERE owner=:owner AND eventId=:id AND revision=:revision") suspend fun acknowledge(owner:String,id:String,revision:Long)
    @Query("DELETE FROM market_queue WHERE owner=:owner") suspend fun clear(owner:String)
    @Query("DELETE FROM market_queue WHERE observedAt<:oldest") suspend fun expire(oldest:Long)
    @Query("DELETE FROM market_seen WHERE observedAt<:oldest") suspend fun expireSeen(oldest:Long)
    @Query("DELETE FROM market_seen WHERE owner=:owner AND eventId IN (SELECT eventId FROM market_seen WHERE owner=:owner ORDER BY observedAt DESC LIMIT -1 OFFSET 20000)") suspend fun trimSeen(owner:String)
    @Query("DELETE FROM market_queue WHERE owner=:owner AND eventId IN (SELECT eventId FROM market_queue WHERE owner=:owner ORDER BY observedAt DESC LIMIT -1 OFFSET 10000)") suspend fun trim(owner:String)
}
@Singleton class MarketOutbox @Inject constructor(private val db:ConvieneDatabase,private val prefs:Preferences,@ApplicationContext private val context:Context) {
    private val pending=Channel<Triple<String,Evaluation,MarketState>>(64)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    init { scope.launch { for((owner,value,state) in pending) {
        try { if(prefs.owner.first()==owner) offer(value,state) }
        catch(e:CancellationException) { throw e }
        catch(_:Exception) { android.util.Log.w("MarketOutbox","Offer was not queued; radar continues") }
    } } }
    fun enqueue(owner:String,value:Evaluation,state:MarketState=MarketState.RECEIVED) { if(!pending.trySend(Triple(owner,value,state)).isSuccess) android.util.Log.w("MarketOutbox","Outbox staging capacity reached") }
    suspend fun replay() {
        val owner=prefs.owner.first();val consent=prefs.marketConsent.first()
        val since=consent.enabledAt ?: return
        if(!consent.enabled)return
        for(record in db.records().contributionReplay(owner,maxOf(since,System.currentTimeMillis()-7*86_400_000L))) {
            if(prefs.owner.first()!=owner || prefs.marketConsent.first()!=consent)return
            if(record.kind=="offer")offer(codec.decodeFromString<Evaluation>(record.payload),schedule=false)
            else {
                val trip=codec.decodeFromString<Trip>(record.payload)
                val state=when(trip.status){TripStatus.ACTIVE->MarketState.ACCEPTED_CONFIRMED;TripStatus.COMPLETED->MarketState.COMPLETED_CONFIRMED;else->continue}
                offer(trip.evaluation,state,schedule=false)
            }
        }
    }
    suspend fun offer(evaluation:Evaluation,state:MarketState=MarketState.RECEIVED,schedule:Boolean=true) {
        if(evaluation.offer.simulated || prefs.account.first()==null) return
        val consent=prefs.marketConsent.first()
        if(!consent.enabled || consent.version==null || consent.regionId==null) return
        val region=prefs.marketRegions.first().firstOrNull { it.id==consent.regionId } ?: return
        val owner=prefs.owner.first(); val source=evaluation.offer
        if(source.country!=region.country) return
        db.withTransaction {
            if(prefs.owner.first()!=owner || prefs.marketConsent.first()!=consent) return@withTransaction
            val previous=db.marketQueue().current(owner,source.id)
            val prior=previous?.let { codec.decodeFromString<MarketOffer>(it.payload) }
            val offer=MarketOffer(source.id,maxOf((previous?.revision ?: 0L)+1,System.currentTimeMillis()),prior?.observedAt ?: source.timestamp,region.id,source.country,source.platform,source.serviceType,
                evaluation.config.fareBases[source.platform] ?: FareBasis.UNKNOWN,source.fare,source.pickupKm,source.tripKm,source.pickupMinutes,source.tripMinutes,if(prior!=null && prior.state.ordinal>state.ordinal)prior.state else state)
            if(prior!=null && prior.copy(revision=offer.revision)==offer) return@withTransaction
            offer.validate(System.currentTimeMillis(),region)
            db.marketQueue().put(QueuedMarketOffer(offer.eventId,owner,offer.revision,offer.observedAt,codec.encodeToString(offer)))
            db.marketQueue().seen(SeenMarketOffer(offer.eventId,owner,offer.revision,offer.observedAt,codec.encodeToString(offer)))
            db.marketQueue().expire(System.currentTimeMillis()-7*86_400_000L); db.marketQueue().trim(owner)
            db.marketQueue().expireSeen(System.currentTimeMillis()-7*86_400_000L)
            db.marketQueue().trimSeen(owner)
        }
        if(schedule)scheduleMarketSync(context)
    }
}
