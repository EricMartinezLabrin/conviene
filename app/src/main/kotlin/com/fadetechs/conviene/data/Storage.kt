package com.fadetechs.conviene.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.billing.DEVELOPMENT_ACCESS_MS
import com.fadetechs.conviene.billing.effectiveEntitlement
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

val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
const val SCREEN_READING_CONSENT_VERSION = 1
private val Context.preferences by preferencesDataStore("conviene")

@Entity(tableName = "records", primaryKeys = ["id", "kind"], indices = [Index(value = ["kind", "timestamp"])])
data class Record(val id: String, val kind: String, val timestamp: Long, val payload: String)
@Dao interface RecordDao {
    @Query("SELECT * FROM records ORDER BY timestamp DESC") fun observe(): Flow<List<Record>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(value: Record)
    @Query("DELETE FROM records WHERE id = :id AND kind = :kind") suspend fun delete(id: String, kind: String)
    @Query("DELETE FROM records") suspend fun clear()
    @Query("SELECT * FROM records WHERE kind = 'trip' AND id = :id") suspend fun trip(id: String): Record?
    @Query("SELECT * FROM records WHERE kind = 'shift' ORDER BY timestamp DESC LIMIT 1") suspend fun lastShift(): Record?
}
@Database(entities = [Record::class], version = 1, exportSchema = true)
abstract class ConvieneDatabase : RoomDatabase() { abstract fun records(): RecordDao }
@Module @InstallIn(SingletonComponent::class) object StorageModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context): ConvieneDatabase =
        Room.databaseBuilder(context, ConvieneDatabase::class.java, "conviene.db").build()
    @Provides fun dao(database: ConvieneDatabase) = database.records()
}

@Singleton class Preferences @Inject constructor(@ApplicationContext private val context: Context) {
    private val configKey = stringPreferencesKey("config")
    private val entitlementKey = stringPreferencesKey("entitlement")
    private val developmentUntilKey = longPreferencesKey("debug_premium_until")
    private val parkingKey = stringPreferencesKey("parking")
    private val screenReadingConsentKey = intPreferencesKey("screen_reading_consent_version")
    val screenReadingConsent: Flow<Boolean> = context.preferences.data.map { it[screenReadingConsentKey] == SCREEN_READING_CONSENT_VERSION }
    val config: Flow<DriverConfig> = context.preferences.data.map { p -> p[configKey]?.let { runCatching { codec.decodeFromString<DriverConfig>(it) }.getOrNull() } ?: DriverConfig() }
    val entitlement: Flow<Entitlement> = context.preferences.data.map { p ->
        val verified = p[entitlementKey]?.let { runCatching { codec.decodeFromString<Entitlement>(it) }.getOrNull() } ?: Entitlement()
        effectiveEntitlement(verified, p[developmentUntilKey], System.currentTimeMillis(), BuildConfig.DEBUG)
    }
    val parking: Flow<Parking?> = context.preferences.data.map { p -> p[parkingKey]?.let { runCatching { codec.decodeFromString<Parking>(it) }.getOrNull() } }
    suspend fun saveConfig(config: DriverConfig) { config.validate(); context.preferences.edit { it[configKey] = codec.encodeToString(config.copy(configured = true)) } }
    suspend fun savePosition(x: Int, y: Int) { context.preferences.edit { p ->
        val config = p[configKey]?.let { codec.decodeFromString<DriverConfig>(it) } ?: DriverConfig()
        p[configKey] = codec.encodeToString(config.copy(overlayX = x, overlayY = y))
    } }
    suspend fun saveEntitlement(value: Entitlement) { context.preferences.edit { it[entitlementKey] = codec.encodeToString(value) } }
    suspend fun setScreenReadingConsent(accepted: Boolean) {
        context.preferences.edit { p ->
            if (accepted) p[screenReadingConsentKey] = SCREEN_READING_CONSENT_VERSION
            else p.remove(screenReadingConsentKey)
        }
    }
    suspend fun setDevelopmentAccess(enabled: Boolean) {
        check(BuildConfig.DEBUG) { "El acceso de desarrollo solo existe en APK debug" }
        context.preferences.edit { p ->
            if (enabled) p[developmentUntilKey] = System.currentTimeMillis() + DEVELOPMENT_ACCESS_MS
            else p.remove(developmentUntilKey)
        }
    }
    suspend fun saveParking(value: Parking?) { context.preferences.edit { if (value == null) it.remove(parkingKey) else it[parkingKey] = codec.encodeToString(value) } }
}

data class Ledger(val offers: List<Evaluation> = emptyList(), val trips: List<Trip> = emptyList(), val expenses: List<Expense> = emptyList(), val extras: List<ExtraIncome> = emptyList(), val shifts: List<Shift> = emptyList())

@Singleton class LedgerRepository @Inject constructor(private val database: ConvieneDatabase, private val dao: RecordDao) {
    val ledger = dao.observe().map { records ->
        fun <T> decode(kind: String, serializer: KSerializer<T>) = records.filter { it.kind == kind }.map { codec.decodeFromString(serializer, it.payload) }
        Ledger(decode("offer", Evaluation.serializer()), decode("trip", Trip.serializer()), decode("expense", Expense.serializer()), decode("extra", ExtraIncome.serializer()), decode("shift", Shift.serializer()))
    }
    private suspend inline fun <reified T> put(id: String, kind: String, at: Long, value: T) = dao.put(Record(id, kind, at, codec.encodeToString(value)))
    suspend fun offer(value: Evaluation) { if (!value.offer.simulated) put(value.offer.id, "offer", value.offer.timestamp, value) }
    suspend fun trip(value: Trip) {
        require(!value.evaluation.offer.simulated) { "La simulación no se registra" }
        require(value.status != TripStatus.COMPLETED || value.finalIncome?.signum() == 1) { "Confirma el ingreso final recibido" }
        put(value.id, "trip", value.evaluation.offer.timestamp, value)
    }
    suspend fun pending(value: Evaluation) = database.withTransaction {
        require(!value.offer.simulated)
        if (dao.trip(value.offer.id) == null) {
            val shift = dao.lastShift()?.let { codec.decodeFromString<Shift>(it.payload) }?.takeIf { it.endedAt == null }
            trip(Trip(id = value.offer.id, evaluation = value, shiftId = shift?.id))
        }
    }
    suspend fun expense(value: Expense) {
        require(value.amount.signum() > 0) { "El gasto debe ser positivo" }
        require(value.quantity?.let { it.isFinite() && it > 0 } != false)
        require(value.odometer?.let { it.isFinite() && it >= 0 } != false)
        put(value.id, "expense", value.timestamp, value)
    }
    suspend fun extra(value: ExtraIncome) { require(value.amount.signum() > 0); put(value.id, "extra", value.timestamp, value) }
    suspend fun toggleShift() = database.withTransaction {
        val last = dao.lastShift()?.let { codec.decodeFromString<Shift>(it.payload) }
        val shift = if (last != null && last.endedAt == null) last.copy(endedAt = System.currentTimeMillis()) else Shift(startedAt = System.currentTimeMillis())
        put(shift.id, "shift", shift.startedAt, shift)
    }
    suspend fun delete(id: String, kind: String) = dao.delete(id, kind)
    suspend fun clear() = dao.clear()
}
