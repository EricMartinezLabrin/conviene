package com.fadetechs.conviene.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.billing.DEVELOPMENT_ACCESS_MS
import com.fadetechs.conviene.billing.effectiveEntitlement
import com.fadetechs.conviene.billing.verifiedAccess
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.migration.Migration

val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
const val SCREEN_READING_CONSENT_VERSION = 1
private val Context.preferences by preferencesDataStore("conviene")
/** Pins an asynchronous UI operation to the account that initiated it. */
class OwnerScope(val owner:String):kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key:kotlin.coroutines.CoroutineContext.Key<OwnerScope>
}

@Entity(tableName = "records", primaryKeys = ["id", "kind"], indices = [Index(value = ["kind", "timestamp"]),Index(value=["owner","kind","timestamp"])])
data class Record(val id: String, val kind: String, val timestamp: Long, val payload: String, @ColumnInfo(defaultValue="'legacy'") val owner:String="legacy")
@Dao interface RecordDao {
    @Query("SELECT * FROM records WHERE owner=:owner ORDER BY timestamp DESC") fun observe(owner:String="legacy"): Flow<List<Record>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(value: Record)
    @Query("DELETE FROM records WHERE id = :id AND kind = :kind AND owner=:owner") suspend fun delete(id: String, kind: String, owner:String="legacy")
    @Query("DELETE FROM records WHERE owner=:owner") suspend fun clear(owner:String="legacy")
    @Query("SELECT * FROM records WHERE kind = 'trip' AND id = :id AND owner=:owner") suspend fun trip(id: String, owner:String="legacy"): Record?
    @Query("SELECT * FROM records WHERE kind = 'trip' AND owner=:owner") suspend fun trips(owner:String): List<Record>
    @Query("SELECT * FROM records WHERE kind = 'shift' AND owner=:owner ORDER BY timestamp DESC LIMIT 1") suspend fun lastShift(owner:String="legacy"): Record?
    @Query("UPDATE records SET owner=:owner,id=:owner || ':' || id WHERE owner='legacy'") suspend fun claimLegacy(owner:String)
    @Query("SELECT count(*) FROM records WHERE owner='legacy'") suspend fun legacyCount():Int
    @Query("SELECT owner FROM records WHERE id='__legacy_ownership' AND kind='metadata'") suspend fun legacyOwner():String?
    @Query("SELECT * FROM records WHERE owner=:owner AND timestamp>=:since AND kind IN ('offer','trip') ORDER BY timestamp DESC LIMIT 10000") suspend fun contributionReplay(owner:String,since:Long):List<Record>
}
val ACCOUNT_MIGRATION = object:Migration(1,2) { override fun migrate(db:SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE records ADD COLUMN owner TEXT NOT NULL DEFAULT 'legacy'")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_records_owner_kind_timestamp ON records(owner,kind,timestamp)")
    db.execSQL("CREATE TABLE IF NOT EXISTS market_queue (eventId TEXT NOT NULL, owner TEXT NOT NULL, revision INTEGER NOT NULL, observedAt INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(owner,eventId))")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_market_queue_owner_observedAt ON market_queue(owner,observedAt)")
    db.execSQL("CREATE TABLE IF NOT EXISTS market_seen (eventId TEXT NOT NULL, owner TEXT NOT NULL, revision INTEGER NOT NULL, observedAt INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(owner,eventId))")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_market_seen_owner_observedAt ON market_seen(owner,observedAt)")
} }
@Database(entities = [Record::class,QueuedMarketOffer::class,SeenMarketOffer::class], version = 2, exportSchema = true)
abstract class ConvieneDatabase : RoomDatabase() { abstract fun records(): RecordDao; abstract fun marketQueue():MarketQueueDao }
@Module @InstallIn(SingletonComponent::class) object StorageModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context): ConvieneDatabase =
        Room.databaseBuilder(context, ConvieneDatabase::class.java, "conviene.db").addMigrations(ACCOUNT_MIGRATION).build()
    @Provides fun dao(database: ConvieneDatabase) = database.records()
}

@Singleton class Preferences @Inject constructor(@ApplicationContext private val context: Context) {
    private suspend fun editForAccount(change:(MutablePreferences)->Unit) {
        val expected=kotlinx.coroutines.currentCoroutineContext()[OwnerScope]?.owner
        context.preferences.edit {p->
            require(expected==null || LocalIdentity.open(p[identityKey])?.let(::accountOwner)==expected){"La cuenta cambió; vuelve a abrir la operación"}
            change(p)
        }
    }
    private val identityKey=stringPreferencesKey("local_identity_v1")
    private val inboxKey=stringPreferencesKey("account_inbox_v1")
    val inbox: Flow<AccountInbox> = context.preferences.data.map { p ->
        val owner=LocalIdentity.open(p[identityKey])?.let(::accountOwner) ?: "legacy"
        AccountInbox(owner, if(owner=="legacy") emptyList() else p[scoped(p,inboxKey)]?.let { codec.decodeFromString<List<InboxMessage>>(it) }.orEmpty())
    }.distinctUntilChanged()
    suspend fun receiveMessage(owner: String, message: InboxMessage): Boolean {
        var added=false
        context.preferences.edit { p ->
            if(owner!="legacy" && LocalIdentity.open(p[identityKey])?.let(::accountOwner)==owner) {
                val key=scoped(p,inboxKey)
                val messages=p[key]?.let { codec.decodeFromString<List<InboxMessage>>(it) }.orEmpty()
                added=messages.none { it.id==message.id }
                if(added) p[key]=codec.encodeToString(messages.receive(message))
            }
        }
        return added
    }
    suspend fun readMessage(owner: String, id: String) {
        kotlinx.coroutines.withContext(OwnerScope(owner)) {
            editForAccount { p ->
                val key=scoped(p,inboxKey)
                val messages=p[key]?.let { codec.decodeFromString<List<InboxMessage>>(it) }.orEmpty()
                p[key]=codec.encodeToString(messages.map { if(it.id==id) it.copy(read=true) else it })
            }
        }
    }
    val account:Flow<String?> = context.preferences.data.map { LocalIdentity.open(it[identityKey]) }.distinctUntilChanged()
    val owner:Flow<String> = account.map { subject -> subject?.let(::accountOwner) ?: "legacy" }.distinctUntilChanged()
    private fun scoped(p:androidx.datastore.preferences.core.Preferences,key:androidx.datastore.preferences.core.Preferences.Key<String>) =
        LocalIdentity.open(p[identityKey])?.let { stringPreferencesKey("${key.name}_${accountOwner(it)}") } ?: key
    private fun scopedInt(p:androidx.datastore.preferences.core.Preferences,key:androidx.datastore.preferences.core.Preferences.Key<Int>) =
        LocalIdentity.open(p[identityKey])?.let { intPreferencesKey("${key.name}_${accountOwner(it)}") } ?: key
    private fun scopedLong(p:androidx.datastore.preferences.core.Preferences,key:androidx.datastore.preferences.core.Preferences.Key<Long>) =
        LocalIdentity.open(p[identityKey])?.let { longPreferencesKey("${key.name}_${accountOwner(it)}") } ?: key
    internal suspend fun bindAccount(subject:String,importLegacy:Boolean) {
        editForAccount { p ->
            if(importLegacy) listOf(configKey,parkingKey,entitlementKey).forEach { k ->
                val destination=stringPreferencesKey("${k.name}_${accountOwner(subject)}")
                if(p[destination]==null) p[k]?.let { p[destination]=it }
                p.remove(k)
            }
            p[identityKey]=LocalIdentity.seal(subject)
        }
    }
    suspend fun clearIdentity(expectedOwner:String?=null) { editForAccount {p->
        if(expectedOwner==null || LocalIdentity.open(p[identityKey])?.let(::accountOwner)==expectedOwner)p.remove(identityKey)
    } }
    private val configKey = stringPreferencesKey("config")
    private val accountCountryKey = stringPreferencesKey("confirmed_account_country")
    val accountCountry: Flow<Country?> = context.preferences.data.map { p -> p[scoped(p,accountCountryKey)]?.let(Country::valueOf) }.distinctUntilChanged()
    suspend fun confirmAccountCountry(country: Country) { editForAccount { p -> p[scoped(p,accountCountryKey)] = country.name } }
    private val entitlementKey = stringPreferencesKey("entitlement")
    private val developmentUntilKey = longPreferencesKey("debug_premium_until")
    private val parkingKey = stringPreferencesKey("parking")
    private val screenReadingConsentKey = intPreferencesKey("screen_reading_consent_version")
    private val marketConsentKey=stringPreferencesKey("market_consent")
    private val marketPolicyKey=stringPreferencesKey("market_policy")
    val marketPolicy:Flow<MarketPolicy> = context.preferences.data.map {p->p[scoped(p,marketPolicyKey)]?.let {codec.decodeFromString<MarketPolicy>(it)} ?: MarketPolicy()}
    suspend fun saveMarketPolicy(value:MarketPolicy) {value.validate();editForAccount {p->p[scoped(p,marketPolicyKey)]=codec.encodeToString(value)}}
    private val regionsKey=stringPreferencesKey("market_regions")
    val marketRegions:Flow<List<MarketRegion>> = context.preferences.data.map {p->p[scoped(p,regionsKey)]?.let {codec.decodeFromString<List<MarketRegion>>(it)} ?: initialRegions}
    suspend fun saveMarketRegions(value:List<MarketRegion>) {require(value.size<=2000 && value.map{it.id}.distinct().size==value.size);editForAccount {p->p[scoped(p,regionsKey)]=codec.encodeToString(value)}}
    private val marketControlKey=stringPreferencesKey("market_pending_control")
    val marketControl:Flow<String?> = context.preferences.data.map {p->p[scoped(p,marketControlKey)]}
    suspend fun saveMarketControl(value:String?) {require(value==null || value in setOf("DISABLE","DELETE"));editForAccount {p->val key=scoped(p,marketControlKey);if(value==null)p.remove(key)else p[key]=value}}
    private val appearanceKey=stringPreferencesKey("appearance")
    private val offerSoundsKey=intPreferencesKey("offer_sounds")
    val offerSounds:Flow<Boolean> = context.preferences.data.map { p -> p[scopedInt(p,offerSoundsKey)] != 0 }.distinctUntilChanged()
    suspend fun saveOfferSounds(enabled:Boolean) { editForAccount { p -> p[scopedInt(p,offerSoundsKey)]=if(enabled) 1 else 0 } }
    private val offerCarAlertsKey=intPreferencesKey("offer_car_alerts_debug")
    val offerCarAlerts:Flow<Boolean> = context.preferences.data.map { p -> p[scopedInt(p,offerCarAlertsKey)] == 1 }.distinctUntilChanged()
    suspend fun saveOfferCarAlerts(enabled:Boolean) { editForAccount { p -> p[scopedInt(p,offerCarAlertsKey)]=if(enabled) 1 else 0 } }
    private val wizardDraftKey=stringPreferencesKey("wizard_draft")
    private val initialSetupKey=stringPreferencesKey("initial_setup_stage")
    val initialSetupProgress: Flow<InitialSetupProgress> = context.preferences.data.map { p ->
        val configured=p[scoped(p,configKey)]?.let {codec.decodeFromString<DriverConfig>(it).configured} == true
        val stage=initialSetupStage(p[scoped(p,initialSetupKey)],configured)
        InitialSetupProgress(LocalIdentity.open(p[identityKey])?.let(::accountOwner) ?: "legacy",stage)
    }.distinctUntilChanged()
    suspend fun saveInitialSetupStage(stage: InitialSetupStage) { editForAccount { p ->
        if(stage==InitialSetupStage.COMPLETE) require(p[scoped(p,configKey)]?.let {codec.decodeFromString<DriverConfig>(it).configured} == true) {"Completa primero el semáforo"}
        p[scoped(p,initialSetupKey)]=stage.name
    } }
    val wizardDraft:Flow<String?> = context.preferences.data.map {p->p[scoped(p,wizardDraftKey)]}
    suspend fun saveWizardDraft(encoded:String) {codec.decodeFromString<DriverConfig>(encoded);editForAccount {p->p[scoped(p,wizardDraftKey)]=encoded}}
    val appearance:Flow<String> = context.preferences.data.map { p -> p[scoped(p,appearanceKey)] ?: "SYSTEM" }
    suspend fun saveAppearance(value:String) { require(value in setOf("SYSTEM","LIGHT","DARK")); editForAccount {p->p[scoped(p,appearanceKey)]=value} }
    suspend fun cachedMarket(key:String):AnalyticsResult? = context.preferences.data.first().let { p -> p[scoped(p,stringPreferencesKey("market_cache_$key"))]?.let { codec.decodeFromString<AnalyticsResult>(it) } }
    suspend fun cacheMarket(key:String,value:AnalyticsResult) { editForAccount {p->
        val cacheKeys=p.asMap().keys.filter {it.name.startsWith("market_cache_")}
        if(cacheKeys.size>=32) cacheKeys.take(cacheKeys.size-31).forEach {p.remove(it)}
        p[scoped(p,stringPreferencesKey("market_cache_$key"))]=codec.encodeToString(value)
    } }
    val marketConsent:Flow<ContributionConsent> = context.preferences.data.map { p -> p[scoped(p,marketConsentKey)]?.let { codec.decodeFromString<ContributionConsent>(it) } ?: ContributionConsent(false,null) }
    suspend fun saveMarketConsent(value:ContributionConsent,expectedOwner:String?=null) { editForAccount { p ->
        require(expectedOwner==null || LocalIdentity.open(p[identityKey])?.let(::accountOwner)==expectedOwner){"La cuenta cambió"}
        p[scoped(p,marketConsentKey)]=codec.encodeToString(value)
    } }
    val screenReadingConsent: Flow<Boolean> = context.preferences.data.map { it[scopedInt(it,screenReadingConsentKey)] == SCREEN_READING_CONSENT_VERSION }
    val config: Flow<DriverConfig> = context.preferences.data.map { p -> p[scoped(p,configKey)]?.let { runCatching { codec.decodeFromString<DriverConfig>(it) }.getOrNull() } ?: DriverConfig() }
    val entitlement: Flow<Entitlement> = context.preferences.data.map { p ->
        val verified = p[scoped(p,entitlementKey)]?.let { runCatching { codec.decodeFromString<Entitlement>(it) }.getOrNull() } ?: Entitlement()
        val manual = p[scoped(p,stringPreferencesKey("manual_access"))]?.let { runCatching { codec.decodeFromString<Entitlement>(it) }.getOrNull() } ?: Entitlement()
        val now = System.currentTimeMillis()
        effectiveEntitlement(verifiedAccess(verified, manual, now, BuildConfig.DIRECT_DISTRIBUTION), p[scopedLong(p,developmentUntilKey)], now, BuildConfig.DEBUG)
    }
    val parking: Flow<Parking?> = context.preferences.data.map { p -> p[scoped(p,parkingKey)]?.let { runCatching { codec.decodeFromString<Parking>(it) }.getOrNull() } }
    val previousConfig:Flow<DriverConfig?> = context.preferences.data.map { p -> p[scoped(p,stringPreferencesKey("previous_config"))]?.let { codec.decodeFromString<DriverConfig>(it) } }
    suspend fun saveConfig(config: DriverConfig, nextSetupStage: InitialSetupStage? = null) { config.validate(); editForAccount { p ->
        p[scoped(p,configKey)]?.let { p[scoped(p,stringPreferencesKey("previous_config"))]=it }
        p[scoped(p,configKey)] = codec.encodeToString(config.copy(configured = true))
        if(nextSetupStage!=null) p[scoped(p,initialSetupKey)]=nextSetupStage.name
        p.remove(scoped(p,wizardDraftKey))
    } }
    suspend fun savePosition(x: Int, y: Int, expectedOwner:String?=null) { editForAccount { p ->
        if(expectedOwner!=null && LocalIdentity.open(p[identityKey])?.let(::accountOwner)!=expectedOwner)return@editForAccount
        val key=scoped(p,configKey)
        val config = p[key]?.let { codec.decodeFromString<DriverConfig>(it) } ?: DriverConfig()
        p[key] = codec.encodeToString(config.copy(overlayX = x, overlayY = y))
    } }
    suspend fun saveEntitlement(value: Entitlement,expectedOwner:String?=null) { editForAccount {
        require(expectedOwner==null || LocalIdentity.open(it[identityKey])?.let(::accountOwner)==expectedOwner){"La cuenta cambió"}
        it[scoped(it,entitlementKey)] = codec.encodeToString(value)
    } }
    suspend fun saveManualAccess(value: Entitlement, expectedOwner: String) { editForAccount {
        require(LocalIdentity.open(it[identityKey])?.let(::accountOwner)==expectedOwner) { "La cuenta cambió" }
        it[scoped(it,stringPreferencesKey("manual_access"))] = codec.encodeToString(value)
    } }
    suspend fun setScreenReadingConsent(accepted: Boolean) {
        editForAccount { p ->
            if (accepted) p[scopedInt(p,screenReadingConsentKey)] = SCREEN_READING_CONSENT_VERSION
            else p.remove(scopedInt(p,screenReadingConsentKey))
        }
    }
    suspend fun setDevelopmentAccess(enabled: Boolean) {
        check(BuildConfig.DEBUG) { "El acceso de desarrollo solo existe en APK debug" }
        editForAccount { p ->
            if (enabled) p[scopedLong(p,developmentUntilKey)] = System.currentTimeMillis() + DEVELOPMENT_ACCESS_MS
            else p.remove(scopedLong(p,developmentUntilKey))
        }
    }
    suspend fun saveParking(value: Parking?) { editForAccount { p -> val key=scoped(p,parkingKey); if (value == null) p.remove(key) else p[key] = codec.encodeToString(value) } }
}
fun accountOwner(subject:String) = java.security.MessageDigest.getInstance("SHA-256").digest(subject.toByteArray()).joinToString("") { "%02x".format(it) }

data class Ledger(val offers: List<Evaluation> = emptyList(), val trips: List<Trip> = emptyList(), val expenses: List<Expense> = emptyList(), val extras: List<ExtraIncome> = emptyList(), val shifts: List<Shift> = emptyList(),val owner:String="legacy")

@Singleton class LedgerRepository @Inject constructor(private val database: ConvieneDatabase, private val dao: RecordDao, private val prefs:Preferences?=null,private val outbox:MarketOutbox?=null) {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val ledger = (prefs?.owner ?: flowOf("legacy")).flatMapLatest { selected -> dao.observe(selected).map {selected to it} }.map { (selected,records) ->
        fun <T> decode(kind: String, serializer: KSerializer<T>) = records.filter { it.kind == kind }.map { codec.decodeFromString(serializer, it.payload) }
        Ledger(decode("offer", Evaluation.serializer()), decode("trip", Trip.serializer()), decode("expense", Expense.serializer()), decode("extra", ExtraIncome.serializer()), decode("shift", Shift.serializer()),selected)
    }
    private suspend fun owner():String {
        val actual=prefs?.owner?.first() ?: "legacy"
        require(kotlinx.coroutines.currentCoroutineContext()[OwnerScope]?.owner?.let {it==actual}!=false){"La cuenta cambió; vuelve a abrir la operación"}
        return actual
    }
    private fun scopedId(owner:String,id:String)=if(owner=="legacy") id else "$owner:$id"
    private suspend inline fun <reified T> put(id: String, kind: String, at: Long, value: T) { val owner=owner(); require(prefs==null || owner!="legacy") {"Inicia sesión antes de guardar"}; dao.put(Record(scopedId(owner,id), kind, at, codec.encodeToString(value),owner)) }
    suspend fun offer(value: Evaluation) { if (!value.offer.simulated) { val owner=owner(); put(value.offer.id, "offer", value.offer.timestamp, value); outbox?.enqueue(owner,value) } }
    suspend fun trip(value: Trip) {
        val stored = if(value.automaticTracking != null) value.copy(finalIncome = value.evaluation.offer.fare) else value
        require(!stored.evaluation.offer.simulated) { "La simulación no se registra" }
        require(stored.automaticTracking == null || stored.evaluation.offer.fare.signum() == 1) { "Falta el importe ofrecido" }
        require(stored.status != TripStatus.COMPLETED || stored.finalIncome?.signum() == 1) { "Confirma el ingreso del viaje" }
        put(stored.id, "trip", stored.evaluation.offer.timestamp, stored)
        if(stored.status in setOf(TripStatus.ACTIVE,TripStatus.COMPLETED)) outbox?.enqueue(owner(),stored.evaluation,if(stored.status==TripStatus.COMPLETED)MarketState.COMPLETED_CONFIRMED else MarketState.ACCEPTED_CONFIRMED)
    }
    suspend fun pending(value: Evaluation, automatic: Boolean = false) = database.withTransaction {
        require(!value.offer.simulated)
        val owner=owner()
        if (dao.trip(scopedId(owner,value.offer.id),owner) == null) {
            val shift = dao.lastShift(owner)?.let { codec.decodeFromString<Shift>(it.payload) }?.takeIf { it.endedAt == null }
            trip(Trip(id = value.offer.id, evaluation = value, shiftId = shift?.id,
                automaticTracking = if(automatic) AutomaticTripTracking(System.currentTimeMillis()) else null))
        }
    }
    /** Only a unique automatically recorded trip in the current shift may consume a ride screen. */
    suspend fun observeDidiTrip(screen: DidiTripScreen, now: Long = System.currentTimeMillis()): Trip? = database.withTransaction {
        val selected = owner()
        val shift = dao.lastShift(selected)?.let { codec.decodeFromString<Shift>(it.payload) }?.takeIf { it.endedAt == null }
        val tracked = dao.trips(selected).map { codec.decodeFromString<Trip>(it.payload) }.filter {
            it.automaticTracking != null && it.evaluation.offer.platform == Platform.DIDI && (shift == null || it.shiftId == shift.id)
        }
        val candidates = tracked.filter { it.status in setOf(TripStatus.PENDING, TripStatus.ACTIVE) }
        if(candidates.isEmpty() && screen.stage == DidiTripStage.RATING) return@withTransaction tracked.singleOrNull {
            it.status == TripStatus.COMPLETED && it.finishedAt?.let { at -> now - at in 0..120_000 } == true
        }
        val current = candidates.singleOrNull() ?: return@withTransaction null
        val updated = DidiTripLifecycle.advance(current, screen, now)
        if(updated != current) trip(updated)
        updated
    }
    suspend fun expense(value: Expense) {
        require(value.amount.signum() > 0) { "El gasto debe ser positivo" }
        require(value.quantity?.let { it.isFinite() && it > 0 } != false)
        require(value.odometer?.let { it.isFinite() && it >= 0 } != false)
        put(value.id, "expense", value.timestamp, value)
    }
    suspend fun extra(value: ExtraIncome) { require(value.amount.signum() > 0); put(value.id, "extra", value.timestamp, value) }
    suspend fun toggleShift() = database.withTransaction {
        val last = dao.lastShift(owner())?.let { codec.decodeFromString<Shift>(it.payload) }
        val shift = if (last != null && last.endedAt == null) last.copy(endedAt = System.currentTimeMillis()) else Shift(startedAt = System.currentTimeMillis())
        put(shift.id, "shift", shift.startedAt, shift)
        shift
    }
    suspend fun delete(id: String, kind: String) { val owner=owner(); dao.delete(scopedId(owner,id),kind,owner) }
    suspend fun clear() = dao.clear(owner())
}
