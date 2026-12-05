package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import com.zaxxer.hikari.*
import java.math.BigDecimal
import java.math.MathContext
import java.sql.Connection
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import org.flywaydb.core.Flyway

internal val marketJson = Json { encodeDefaults = true; ignoreUnknownKeys = false }
private val hourMetrics = listOf(MarketMetric.OFFER_PER_KM, MarketMetric.OFFER_PER_HOUR)
data class AggregateKey(val region: String, val country: Country, val platform: Platform, val service: ServiceType,
    val basis: FareBasis, val state: MarketState, val metric: MarketMetric, val hour: Int, val weekday: Int)
@Serializable data class MarketHealth(val rawRows: Long, val pendingHours: Long, val storageBytes: Long,
    val partitions: Int, val jobs: List<JobHealth>,val acceptedLastMinute:Long=0,val duplicatesLastMinute:Long=0,
    val receivedToday:Long=0,val oldestPendingAt:Long?=null,val activeConnections:Int=0,val idleConnections:Int=0,val indexBytes:Long=0)
@Serializable data class JobHealth(val name: String, val lastSuccess: Long?, val lastFailure: Long?, val errorCode: String?)
@Serializable data class MarketAudit(val id:Long,val actor:String,val action:String,val resource:String,val createdAt:Long)
@Serializable data class ReceiptGroup(val country:String,val platform:String,val regionId:String,
    val serviceType:String,val fareBasis:String,val offers:Long,val latestAt:Long)
@Serializable data class ReceiptSummary(val from:Long,val until:Long,val groups:List<ReceiptGroup>,val truncated:Boolean)
@Serializable data class OfferRecord(val key:String,val offer:MarketOffer,val offeredPerKm:String?,val offeredPerHour:String?)
@Serializable data class OfferRecordsPage(val total:Long,val unclassified:Long,val platforms:Int,val latestAt:Long?,val items:List<OfferRecord>,val nextCursor:String?)
@Serializable private data class OfferRecordsCursor(val observedAt:Long,val key:String)

/** Statistics use their own bounded pool. All transaction ownership remains here, never in HTTP/UI code. */
class MarketStore(url: String, user: String, password: String, private val ids: ContributorIds) : AutoCloseable {
    private val cache = object:LinkedHashMap<AnalyticsFilter,Pair<Long,AnalyticsResult>>(32,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<AnalyticsFilter,Pair<Long,AnalyticsResult>>) = size>256
    }
    private var cacheGeneration=0L
    private fun invalidateCache() = synchronized(cache) {cache.clear();cacheGeneration++}
    fun cachedQuery(filter:AnalyticsFilter):AnalyticsResult {
        val now=System.currentTimeMillis()
        val generation=synchronized(cache) {
            cache[filter]?.let {if(now-it.first<30_000)return it.second}
            cacheGeneration
        }
        val value=query(filter,now)
        synchronized(cache) {if(generation==cacheGeneration)cache[filter]=now to value}
        return value
    }
    private val pool = HikariDataSource(HikariConfig().apply {
        jdbcUrl = url; username = user; this.password = password
        maximumPoolSize = 8; connectionTimeout = 5000; poolName = "market"
    })
    internal fun <T> transaction(readOnly: Boolean = false, timeoutSeconds:Int=if(readOnly)5 else 15,operation: (Connection) -> T): T = pool.connection.use { c ->
        c.autoCommit = false; c.isReadOnly = readOnly
        try {
            c.createStatement().use { it.execute("SET LOCAL statement_timeout = '${timeoutSeconds}s'"); it.execute("SET LOCAL lock_timeout = '5s'") }
            val value = operation(c); c.commit(); value
        } catch(e: Exception) {
            if(e is org.postgresql.util.PSQLException && e.sqlState=="55P03")org.slf4j.LoggerFactory.getLogger(MarketStore::class.java).warn("Market lock timeout: {}",e.serverErrorMessage?.where?.take(200) ?: "no relation context")
            c.rollback(); throw e
        }
    }
    fun initialize() {
        Flyway.configure().dataSource(pool).schemas("market").defaultSchema("market")
            .locations("classpath:db/market").load().migrate()
        transaction { c ->
            initialRegions.forEach { r -> c.prepareStatement("INSERT INTO market.regions VALUES (?,?,?,?) ON CONFLICT DO NOTHING").use {
                it.setString(1,r.id); it.setString(2,r.country.name); it.setString(3,r.name); it.setString(4,r.timeZone); it.executeUpdate()
            } }
            c.prepareStatement("INSERT INTO market.policy(id,payload) VALUES (1,?::jsonb) ON CONFLICT DO NOTHING").use {
                it.setString(1,marketJson.encodeToString(MarketPolicy())); it.executeUpdate()
            }
        }
        maintainPartitions()
    }
    fun regions(): List<MarketRegion> = transaction(true) { c -> c.createStatement().use { s ->
        s.executeQuery("SELECT id,country,name,time_zone FROM market.regions ORDER BY country,name").use { r -> buildList {
            while(r.next()) add(MarketRegion(r.getString(1),Country.valueOf(r.getString(2)),r.getString(3),r.getString(4)))
        } }
    } }
    fun saveRegion(region: MarketRegion, actor: String) {
        require(region.id.matches(Regex("[a-z]{2}-[a-z0-9-]{1,60}")) && region.id.startsWith(region.country.name.lowercase()+"-"))
        require(region.name.length in 2..120); ZoneId.of(region.timeZone)
        transaction { c ->
            c.prepareStatement("INSERT INTO market.regions VALUES (?,?,?,?) ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name WHERE market.regions.country=EXCLUDED.country AND market.regions.time_zone=EXCLUDED.time_zone").use {
                it.setString(1,region.id); it.setString(2,region.country.name); it.setString(3,region.name); it.setString(4,region.timeZone)
                require(it.executeUpdate()==1) { "No se puede cambiar país/zona de una región histórica" }
            }; audit(c,actor,"REGION",region.id)
        }
    }
    private fun policy(c: Connection): MarketPolicy = c.createStatement().use { s -> s.executeQuery("SELECT payload FROM market.policy WHERE id=1").use { r -> check(r.next()); marketJson.decodeFromString(r.getString(1)) } }
    fun policy() = transaction(true, operation=::policy)
    fun savePolicy(value: MarketPolicy, actor: String) {
        value.validate()
        transaction { c -> c.prepareStatement("UPDATE market.policy SET payload=?::jsonb,revision=revision+1 WHERE id=1").use {
            it.setString(1,marketJson.encodeToString(value)); it.executeUpdate()
        }; audit(c,actor,"POLICY","1") }
        invalidateCache()
    }
    fun consent(subject: String): ContributionConsent = transaction(true) { c ->
        c.prepareStatement("SELECT enabled,region_id,version,updated_at FROM market.consent WHERE contributor=?").use { s ->
            s.setString(1,ids.of(subject)); s.executeQuery().use { r -> if(r.next()) ContributionConsent(r.getBoolean(1),r.getString(2),r.getString(3),if(r.getBoolean(1))r.getTimestamp(4).time else null) else ContributionConsent(false,null) }
        }
    }
    fun consent(subject: String, request: ContributionConsent): ContributionConsent {
        if(request.enabled) require(regions().any { it.id == request.regionId }) { "Selecciona una ciudad válida" }
        val result = request.copy(version = UUID.randomUUID().toString(),enabledAt=if(request.enabled)System.currentTimeMillis() else null)
        transaction { c ->
            val contributor=ids.of(subject)
            c.prepareStatement("SELECT version FROM market.consent WHERE contributor=? FOR UPDATE").use { s ->
                s.setString(1,contributor);s.executeQuery().use {r->if(r.next() && request.version!=null && r.getString(1)!=request.version)throw MarketFailure(409,"CONSENT_CHANGED")}
            }
            c.prepareStatement("INSERT INTO market.consent(contributor,enabled,version,region_id) VALUES (?,?,?::uuid,?) ON CONFLICT(contributor) DO UPDATE SET enabled=EXCLUDED.enabled,version=EXCLUDED.version,region_id=EXCLUDED.region_id,updated_at=now()").use {
                it.setString(1,contributor); it.setBoolean(2,result.enabled); it.setString(3,result.version); it.setString(4,result.regionId); it.executeUpdate()
            }; audit(c,subject,if(result.enabled) "CONSENT_ENABLED" else "CONSENT_WITHDRAWN",contributor)
        }
        return result
    }
    fun ingest(subject: String, batch: OfferBatch, now: Long = System.currentTimeMillis()): BatchReceipt {
        val started=System.nanoTime()
        require(batch.offers.size in 1..100 && batch.offers.map { it.eventId }.distinct().size == batch.offers.size)
        val catalog=regions().associateBy {it.id}
        batch.offers.forEach {it.validate(now,catalog[it.regionId] ?: throw IllegalArgumentException("Región desconocida"))}
        return transaction { c ->
            val contributor=ids.of(subject)
            c.prepareStatement("SELECT enabled,version,region_id FROM market.consent WHERE contributor=? FOR UPDATE").use {s->
                s.setString(1,contributor);s.executeQuery().use {r->
                    if(!r.next() || !r.getBoolean(1) || r.getString(2)!=batch.consentVersion)throw MarketFailure(409,"CONSENT_CHANGED")
                    require(batch.offers.all {it.regionId==r.getString(3)})
                }
            }
            val policy=policy(c)
            val cutoff=Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().minusDays(policy.rawDays.toLong()).atStartOfDay(ZoneOffset.UTC).toInstant()
            c.prepareStatement("SELECT EXISTS(SELECT 1 FROM market.dirty_hours WHERE bucket<?)").use {s->s.setTimestamp(1,java.sql.Timestamp.from(cutoff));s.executeQuery().use {r->r.next();if(r.getBoolean(1))throw MarketFailure(503,"INGEST_PAUSED_RETENTION")}}
            val previous=mutableMapOf<String,Pair<String,MarketOffer>>()
            val array=c.createArrayOf("uuid",batch.offers.map {UUID.fromString(it.eventId)}.toTypedArray())
            try {
                c.prepareStatement("SELECT k.event_id,k.payload_hash,e.payload FROM market.event_keys k JOIN market.events e USING(observed_day,contributor,event_id) WHERE k.contributor=? AND k.event_id=ANY(?)").use {s->
                    s.setString(1,contributor);s.setArray(2,array);s.executeQuery().use {r->while(r.next())previous[r.getString(1)]=r.getString(2) to marketJson.decodeFromString(r.getString(3))}
                }
            } finally {array.free()}
            val accepted=mutableListOf<MarketOffer>()
            var duplicates=0
            batch.offers.forEach {offer->
                val old=previous[offer.eventId]
                if(old!=null) {
                    require(old.second.observedAt==offer.observedAt && old.second.regionId==offer.regionId && old.second.platform==offer.platform && old.second.country==offer.country) {"La identidad de una oferta no puede cambiar"}
                    if(old.second.revision>=offer.revision) {
                        if(old.second.revision==offer.revision)require(old.first==PurchaseStore.hash(marketJson.encodeToString(offer))) {"Revisión contradictoria"}
                        duplicates++
                    } else {require(offer.state.ordinal>=old.second.state.ordinal) {"Una confirmación no puede convertirse en una oferta sin confirmar"};accepted+=offer}
                } else accepted+=offer
            }
            val oldest=Instant.ofEpochMilli(batch.offers.minOf {it.observedAt}).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
            val counts=mutableMapOf<LocalDate,Int>()
            c.prepareStatement("SELECT observed_day,count(*) FROM market.event_keys WHERE contributor=? AND observed_day>=? GROUP BY observed_day").use {s->
                s.setString(1,contributor);s.setObject(2,oldest);s.executeQuery().use {r->while(r.next())counts[r.getObject(1,LocalDate::class.java)]=r.getInt(2)}
            }
            data class Sample(val region:String,val platform:Platform,val date:LocalDate)
            val sampleCounts=mutableMapOf<Sample,Int>()
            c.prepareStatement("SELECT region_id,platform,local_day,count(*) FROM market.events WHERE contributor=? AND observed_day>=? GROUP BY region_id,platform,local_day").use {s->
                s.setString(1,contributor);s.setObject(2,oldest);s.executeQuery().use {r->while(r.next())sampleCounts[Sample(r.getString(1),Platform.valueOf(r.getString(2)),r.getObject(3,LocalDate::class.java))]=r.getInt(4)}
            }
            val dirty=mutableSetOf<Instant>()
            val reweightedDays=mutableSetOf<LocalDate>()
            val keysSql="INSERT INTO market.event_keys VALUES (?,?::uuid,?,?,?,?) ON CONFLICT(contributor,event_id) DO UPDATE SET revision=EXCLUDED.revision,payload_hash=EXCLUDED.payload_hash"
            val eventsSql="INSERT INTO market.events VALUES (?,?,?,?::uuid,?,?,?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(observed_day,contributor,event_id) DO UPDATE SET revision=EXCLUDED.revision,service=EXCLUDED.service,basis=EXCLUDED.basis,state=EXCLUDED.state,payload=EXCLUDED.payload"
            c.prepareStatement(keysSql).use {keys->c.prepareStatement(eventsSql).use {events->
                accepted.forEach {offer->
                    val day=Instant.ofEpochMilli(offer.observedAt).atZone(ZoneOffset.UTC).toLocalDate()
                    val local=offer.localTime(catalog.getValue(offer.regionId));val sample=Sample(offer.regionId,offer.platform,local.toLocalDate())
                    if(offer.eventId !in previous) {
                        counts[day]=(counts[day] ?: 0)+1
                        if(counts.getValue(day)>5000)throw MarketFailure(429,"ACCOUNT_DAILY_LIMIT")
                        sampleCounts[sample]=(sampleCounts[sample] ?: 0)+1
                    }
                    val payload=marketJson.encodeToString(offer)
                    keys.setString(1,contributor);keys.setString(2,offer.eventId);keys.setObject(3,day);keys.setTimestamp(4,java.sql.Timestamp(offer.observedAt));keys.setLong(5,offer.revision);keys.setString(6,PurchaseStore.hash(payload));keys.addBatch()
                    events.setObject(1,day);events.setTimestamp(2,java.sql.Timestamp(offer.observedAt));events.setString(3,contributor);events.setString(4,offer.eventId);events.setLong(5,offer.revision)
                    events.setString(6,offer.regionId);events.setString(7,offer.country.name);events.setString(8,offer.platform.name);events.setString(9,offer.serviceType.name);events.setString(10,offer.fareBasis.name);events.setString(11,offer.state.name)
                    events.setObject(12,local.toLocalDate());events.setInt(13,local.hour);events.setInt(14,local.dayOfWeek.value);events.setString(15,payload);events.addBatch()
                    // Every new observation changes that account/day's histogram weights, even below the cap.
                    if(offer.eventId !in previous) {
                        reweightedDays+=local.toLocalDate()
                    }
                    dirty+=Instant.ofEpochMilli(offer.observedAt).truncatedTo(ChronoUnit.HOURS)
                }
                if(accepted.isNotEmpty()){keys.executeBatch();events.executeBatch()}
            }}
            if(reweightedDays.isNotEmpty()) {
                val days=c.createArrayOf("date",reweightedDays.toTypedArray())
                try {c.prepareStatement("SELECT DISTINCT date_trunc('hour',observed_at) FROM market.events WHERE contributor=? AND observed_day>=? AND local_day=ANY(?)").use {s->
                    s.setString(1,contributor);s.setObject(2,oldest);s.setArray(3,days);s.executeQuery().use {r->while(r.next())dirty+=r.getTimestamp(1).toInstant()}
                }}finally{days.free()}
            }
            c.prepareStatement("INSERT INTO market.dirty_hours VALUES (?) ON CONFLICT DO NOTHING").use {s->dirty.forEach {s.setTimestamp(1,java.sql.Timestamp.from(it));s.addBatch()};if(dirty.isNotEmpty())s.executeBatch()}
            c.prepareStatement("INSERT INTO market.ingest_metrics(bucket,accepted,duplicates,batches,duration_ms,shard) VALUES(date_trunc('minute',now()),?,?,1,?,?) ON CONFLICT(bucket,shard) DO UPDATE SET accepted=market.ingest_metrics.accepted+EXCLUDED.accepted,duplicates=market.ingest_metrics.duplicates+EXCLUDED.duplicates,batches=market.ingest_metrics.batches+1,duration_ms=market.ingest_metrics.duration_ms+EXCLUDED.duration_ms").use {s->
                s.setLong(1,accepted.size.toLong());s.setLong(2,duplicates.toLong());s.setLong(3,(System.nanoTime()-started)/1_000_000);s.setInt(4,contributor.take(2).toInt(16)%64);s.executeUpdate()
            }
            BatchReceipt(accepted.size,duplicates)
        }
    }
    fun references(): List<MarketReference> = transaction(true) { c -> c.createStatement().use { s ->
        s.executeQuery("SELECT payload FROM market.references ORDER BY updated_at DESC LIMIT 500").use { r -> buildList { while(r.next()) add(marketJson.decodeFromString<MarketReference>(r.getString(1))) } }
    } }
    fun saveReference(value: MarketReference, actor: String) {
        value.validate()
        transaction { c -> c.prepareStatement("INSERT INTO market.references(id,country,platform,metric,payload) VALUES (?::uuid,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET country=EXCLUDED.country,platform=EXCLUDED.platform,metric=EXCLUDED.metric,payload=EXCLUDED.payload,updated_at=now()").use {
            it.setString(1,value.id); it.setString(2,value.country.name); it.setString(3,value.platform.name); it.setString(4,value.metric.name); it.setString(5,marketJson.encodeToString(value)); it.executeUpdate()
        }; audit(c,actor,"REFERENCE",value.id) }
        invalidateCache()
    }
    private fun audit(c: Connection, actor: String, action: String, resource: String) {
        c.prepareStatement("INSERT INTO market.audit(actor,action,resource) VALUES (?,?,?)").use { s -> s.setString(1,ids.of(actor)); s.setString(2,action); s.setString(3,resource); s.executeUpdate() }
    }
    override fun close() = pool.close()
    fun auditPage(before:Long=Long.MAX_VALUE,limit:Int=50):List<MarketAudit> = transaction(true) {c->
        require(before>0 && limit in 1..100)
        c.prepareStatement("SELECT id,actor,action,resource,created_at FROM market.audit WHERE id<? ORDER BY id DESC LIMIT ?").use {s->
            s.setLong(1,before);s.setInt(2,limit);s.executeQuery().use {r->buildList {while(r.next())add(MarketAudit(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getTimestamp(5).time))}}
        }
    }
    fun recordFailure(name:String) {require(name in setOf("cleanup","partitions"));transaction {job(it,name,false,0)}}

    private fun partition(c: Connection, parent: String, name: String, start: LocalDate, end: LocalDate) {
        require(parent in setOf("events","aggregate_hour","aggregate_day","aggregate_month") && name.matches(Regex("[a-z_]+[0-9]{8}")))
        c.createStatement().use { it.execute("CREATE TABLE IF NOT EXISTS market.$name PARTITION OF market.$parent FOR VALUES FROM ('$start') TO ('$end')") }
    }
    fun maintainPartitions(now: Instant = Instant.now()) = transaction { c ->
        c.createStatement().use { s -> s.executeQuery("SELECT pg_try_advisory_xact_lock(8117421)").use { if(!it.next() || !it.getBoolean(1)) return@transaction } }
        val p=policy(c); val today=now.atZone(ZoneOffset.UTC).toLocalDate(); val stamp=DateTimeFormatter.BASIC_ISO_DATE
        for(offset in -p.rawDays..7) { val d=today.plusDays(offset.toLong()); partition(c,"events","events_"+d.format(stamp),d,d.plusDays(1)) }
        for(offset in -p.hourlyDays..7) { val d=today.plusDays(offset.toLong()); partition(c,"aggregate_hour","agg_h_"+d.format(stamp),d,d.plusDays(1)) }
        for(offset in -p.dailyMonths..1) { val d=today.withDayOfMonth(1).plusMonths(offset.toLong()); partition(c,"aggregate_day","agg_d_"+d.format(stamp),d,d.plusMonths(1)) }
        for(offset in -(p.monthlyYears*12)..1) { val d=today.withDayOfMonth(1).plusMonths(offset.toLong()); partition(c,"aggregate_month","agg_m_"+d.format(stamp),d,d.plusMonths(1)) }
        job(c,"partitions",true,0)
    }

    fun aggregatePending(limit: Int = 24) {
        require(limit in 1..48)
        val started=System.currentTimeMillis()
        try {
            transaction(timeoutSeconds=120) { c ->
                c.createStatement().use { s -> s.executeQuery("SELECT pg_try_advisory_xact_lock(8117422)").use { if(!it.next() || !it.getBoolean(1)) return@transaction } }
                val pending=c.createStatement().use { s -> s.executeQuery("SELECT bucket FROM market.dirty_hours ORDER BY bucket LIMIT $limit FOR UPDATE SKIP LOCKED").use { r -> buildList { while(r.next()) add(r.getTimestamp(1).toInstant()) } } }
                for(hour in pending) {
                    rebuildHour(c,hour)
                    c.prepareStatement("DELETE FROM market.dirty_hours WHERE bucket=?").use { it.setTimestamp(1,java.sql.Timestamp.from(hour)); it.executeUpdate() }
                }
                job(c,"aggregate",true,System.currentTimeMillis()-started)
            }
            invalidateCache()
        } catch(e: Exception) { runCatching { transaction { job(it,"aggregate",false,System.currentTimeMillis()-started) } }; throw e }
    }
    private fun loadValue(r: java.sql.ResultSet, offset: Int) = AggregateValue(r.getLong(offset),r.getLong(offset+1),r.getBigDecimal(offset+2),r.getBigDecimal(offset+3),r.getBigDecimal(offset+4),marketJson.decodeFromString(r.getString(offset+5)),marketJson.decodeFromString(r.getString(offset+6)),r.getTimestamp("updated_at").time,marketJson.decodeFromString(r.getString("covered_days")),setOf(r.getString("region_id")),r.getBigDecimal("minimum"),r.getBigDecimal("maximum"))
    private val valueColumns="valid_count,excluded_count,sum_ratios,sum_fares,sum_denominator,histogram,contributors,covered_days,minimum,maximum"
    private val keyColumns="region_id,country,platform,service,basis,state,metric,local_hour,local_weekday"
    private fun key(r: java.sql.ResultSet) = AggregateKey(r.getString(1),Country.valueOf(r.getString(2)),Platform.valueOf(r.getString(3)),ServiceType.valueOf(r.getString(4)),FareBasis.valueOf(r.getString(5)),MarketState.valueOf(r.getString(6)),MarketMetric.valueOf(r.getString(7)),r.getInt(8),r.getInt(9))
    private fun write(c: Connection, grain: String, bucket: Instant, key: AggregateKey, value: AggregateValue) {
        c.prepareStatement("INSERT INTO market.aggregates(grain,bucket,bucket_day,$keyColumns,$valueColumns) VALUES (?,?,?, ?,?,?,?,?,?,?,?,?, ?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?,?)").use { s ->
            s.setString(1,grain); s.setTimestamp(2,java.sql.Timestamp.from(bucket)); s.setObject(3,bucket.atZone(ZoneOffset.UTC).toLocalDate())
            s.setString(4,key.region); s.setString(5,key.country.name); s.setString(6,key.platform.name); s.setString(7,key.service.name); s.setString(8,key.basis.name); s.setString(9,key.state.name); s.setString(10,key.metric.name); s.setInt(11,key.hour); s.setInt(12,key.weekday)
            s.setLong(13,value.valid); s.setLong(14,value.excluded); s.setBigDecimal(15,value.sumRatios); s.setBigDecimal(16,value.sumFares); s.setBigDecimal(17,value.denominator); s.setString(18,marketJson.encodeToString(value.histogram)); s.setString(19,marketJson.encodeToString(value.contributors));s.setString(20,marketJson.encodeToString(value.days));s.setBigDecimal(21,value.minimum);s.setBigDecimal(22,value.maximum);s.executeUpdate()
        }
    }
    private fun deleteBucket(c: Connection, grain: String, bucket: Instant, region: String? = null) {
        c.prepareStatement("DELETE FROM market.aggregates WHERE grain=? AND bucket_day=? AND bucket=?"+(if(region!=null) " AND region_id=?" else "")).use {
            it.setString(1,grain); it.setObject(2,bucket.atZone(ZoneOffset.UTC).toLocalDate()); it.setTimestamp(3,java.sql.Timestamp.from(bucket)); if(region!=null) it.setString(4,region); it.executeUpdate()
        }
    }
    private fun rebuildHour(c: Connection, hour: Instant) {
        val day=hour.atZone(ZoneOffset.UTC).toLocalDate(); val cap=policy(c).dailyAccountCap
        val groups=mutableMapOf<AggregateKey,AggregateValue>()
        val touched=mutableSetOf<String>()
        c.prepareStatement("SELECT DISTINCT region_id FROM market.aggregates WHERE grain='HOUR' AND bucket_day=? AND bucket=?").use { s -> s.setObject(1,day); s.setTimestamp(2,java.sql.Timestamp.from(hour)); s.executeQuery().use { r -> while(r.next()) touched.add(r.getString(1)) } }
        // Stable sample across a local day: similar fares are distinct UUIDs, never duplicate keys.
        c.prepareStatement("WITH ranked AS (SELECT contributor,payload,observed_at,region_id,platform,local_day,row_number() OVER (PARTITION BY contributor,region_id,platform,local_day ORDER BY md5(event_id::text)) AS rank FROM market.events WHERE observed_day BETWEEN ? AND ?), sampled AS (SELECT *,count(*) OVER(PARTITION BY contributor,region_id,platform,local_day) AS sample_count FROM ranked WHERE rank<=?) SELECT contributor,payload,sample_count FROM sampled WHERE observed_at>=? AND observed_at<?").use { s ->
            s.setObject(1,day.minusDays(1)); s.setObject(2,day.plusDays(1)); s.setInt(3,cap); s.setTimestamp(4,java.sql.Timestamp.from(hour)); s.setTimestamp(5,java.sql.Timestamp.from(hour.plus(1,ChronoUnit.HOURS)))
            val regions=regionMap(c)
            s.fetchSize=500
            s.executeQuery().use { r -> while(r.next()) {
                val offer=marketJson.decodeFromString<MarketOffer>(r.getString(2)); val local=offer.localTime(regions.getValue(offer.regionId)); touched.add(offer.regionId)
                hourMetrics.forEach { metric ->
                    val key=AggregateKey(offer.regionId,offer.country,offer.platform,offer.serviceType,offer.fareBasis,offer.state,metric,local.hour,local.dayOfWeek.value)
                    val previous=groups[key] ?: AggregateValue()
                    groups[key]=previous.add(offer,r.getString(1),metric,(1_000_000L/r.getLong(3)).coerceAtLeast(1)).copy(days=previous.days+local.toLocalDate().toString())
                }
            } }
        }
        deleteBucket(c,"HOUR",hour); groups.forEach { (k,v) -> write(c,"HOUR",hour,k,v) }
        val regions=regionMap(c)
        touched.forEach { region ->
            val zone=ZoneId.of(regions.getValue(region).timeZone); val local=hour.atZone(zone).toLocalDate()
            val begin=local.atStartOfDay(zone).toInstant(); val end=local.plusDays(1).atStartOfDay(zone).toInstant()
            consolidate(c,"HOUR","DAY",begin,end,region)
            consolidate(c,"DAY","MONTH",local.withDayOfMonth(1).atStartOfDay(zone).toInstant(),local.withDayOfMonth(1).plusMonths(1).atStartOfDay(zone).toInstant(),region)
        }
    }
    private fun regionMap(c: Connection): Map<String,MarketRegion> = c.createStatement().use { s -> s.executeQuery("SELECT id,country,name,time_zone FROM market.regions").use { r -> buildMap {
        while(r.next()) { val v=MarketRegion(r.getString(1),Country.valueOf(r.getString(2)),r.getString(3),r.getString(4)); put(v.id,v) }
    } } }
    private fun consolidate(c: Connection, source: String, target: String, start: Instant, end: Instant, region: String) {
        val groups=mutableMapOf<AggregateKey,AggregateValue>()
        c.prepareStatement("SELECT $keyColumns,$valueColumns,updated_at,bucket_day FROM market.aggregates WHERE grain=? AND bucket_day BETWEEN ? AND ? AND bucket>=? AND bucket<? AND region_id=?").use { s ->
            s.setString(1,source); s.setObject(2,start.atZone(ZoneOffset.UTC).toLocalDate()); s.setObject(3,end.atZone(ZoneOffset.UTC).toLocalDate()); s.setTimestamp(4,java.sql.Timestamp.from(start)); s.setTimestamp(5,java.sql.Timestamp.from(end)); s.setString(6,region)
            s.executeQuery().use { r -> while(r.next()) { val k=key(r); groups[k]=(groups[k] ?: AggregateValue()).merge(loadValue(r,10)) } }
        }
        deleteBucket(c,target,start,region); groups.forEach { (k,v) -> write(c,target,start,k,v) }
    }
    private fun job(c: Connection, name: String, success: Boolean, duration: Long) {
        c.prepareStatement("INSERT INTO market.jobs(name,last_success,last_failure,error_code,duration_ms) VALUES (?,CASE WHEN ? THEN now() END,CASE WHEN NOT ? THEN now() END,?,?) ON CONFLICT(name) DO UPDATE SET last_success=coalesce(EXCLUDED.last_success,market.jobs.last_success),last_failure=coalesce(EXCLUDED.last_failure,market.jobs.last_failure),error_code=EXCLUDED.error_code,duration_ms=EXCLUDED.duration_ms").use {
            it.setString(1,name); it.setBoolean(2,success); it.setBoolean(3,success); it.setString(4,if(success) null else "JOB_FAILED"); it.setLong(5,duration); it.executeUpdate()
        }
    }
    fun cleanup(now: Instant = Instant.now()) = transaction { c ->
        c.createStatement().use { s -> s.executeQuery("SELECT pg_try_advisory_xact_lock(8117422)").use { if(!it.next() || !it.getBoolean(1)) return@transaction } }
        val p=policy(c); val day=now.atZone(ZoneOffset.UTC).toLocalDate()
        val partitions=c.createStatement().use { s -> s.executeQuery("SELECT relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='market' AND c.relispartition").use { r -> buildList { while(r.next()) add(r.getString(1)) } } }
        val pending=c.createStatement().use { s -> s.executeQuery("SELECT min(bucket) FROM market.dirty_hours").use { r -> r.next(); r.getTimestamp(1)?.toInstant() } }
        for(name in partitions) {
            val match=Regex("(events_|agg_h_|agg_d_|agg_m_)([0-9]{8})").matchEntire(name) ?: continue
            val start=LocalDate.parse(match.groupValues[2],DateTimeFormatter.BASIC_ISO_DATE)
            val prefix=match.groupValues[1]
            val end=if(prefix in setOf("events_","agg_h_")) start.plusDays(1) else start.plusMonths(1)
            val cutoff=when(prefix) { "events_" -> day.minusDays(p.rawDays.toLong()); "agg_h_" -> day.minusDays(p.hourlyDays.toLong()); "agg_d_" -> day.withDayOfMonth(1).minusMonths(p.dailyMonths.toLong()); else -> day.withDayOfMonth(1).minusYears(p.monthlyYears.toLong()) }
            if(end<=cutoff) {
                if(pending!=null && pending<end.atStartOfDay(ZoneOffset.UTC).toInstant()) throw MarketFailure(503,"RETENTION_BLOCKED_BY_AGGREGATION")
                c.createStatement().use { it.execute("DROP TABLE market.$name") }
            }
        }
        c.prepareStatement("DELETE FROM market.event_keys WHERE observed_day<?").use { it.setObject(1,day.minusDays(p.rawDays.toLong())); it.executeUpdate() }
        c.prepareStatement("DELETE FROM market.audit WHERE created_at<?").use { it.setTimestamp(1,java.sql.Timestamp.from(now.minus(90,ChronoUnit.DAYS))); it.executeUpdate() }
        c.prepareStatement("DELETE FROM market.ingest_metrics WHERE bucket<?").use {it.setTimestamp(1,java.sql.Timestamp.from(now.minus(30,ChronoUnit.DAYS)));it.executeUpdate()}
        job(c,"cleanup",true,0)
        invalidateCache()
    }
    fun deleteContributions(subject: String) {
        consent(subject,ContributionConsent(false,null))
        transaction { c ->
            val contributor=ids.of(subject)
            c.prepareStatement("SELECT contributor FROM market.consent WHERE contributor=? FOR UPDATE").use {s->s.setString(1,contributor);s.executeQuery().close()}
            c.prepareStatement("UPDATE market.consent SET enabled=false,version=?::uuid,updated_at=now() WHERE contributor=?").use {s->s.setString(1,UUID.randomUUID().toString());s.setString(2,contributor);s.executeUpdate()}
            c.prepareStatement("INSERT INTO market.dirty_hours SELECT DISTINCT date_trunc('hour',observed_at) FROM market.events WHERE contributor=? ON CONFLICT DO NOTHING").use { it.setString(1,contributor); it.executeUpdate() }
            c.prepareStatement("DELETE FROM market.events WHERE contributor=?").use { it.setString(1,contributor); it.executeUpdate() }
            c.prepareStatement("DELETE FROM market.event_keys WHERE contributor=?").use { it.setString(1,contributor); it.executeUpdate() }
            audit(c,subject,"DELETE_CONTRIBUTIONS",contributor)
        }
        invalidateCache()
    }
    fun health(): MarketHealth = transaction(true) { c ->
        fun number(sql:String)=c.createStatement().use { s -> s.executeQuery(sql).use { r -> r.next(); r.getLong(1) } }
        val jobs=c.createStatement().use { s -> s.executeQuery("SELECT name,last_success,last_failure,error_code FROM market.jobs ORDER BY name").use { r -> buildList { while(r.next()) add(JobHealth(r.getString(1),r.getTimestamp(2)?.time,r.getTimestamp(3)?.time,r.getString(4))) } } }
        val oldest=c.createStatement().use {s->s.executeQuery("SELECT min(bucket) FROM market.dirty_hours").use {r->r.next();r.getTimestamp(1)?.time}}
        MarketHealth(number("SELECT coalesce(sum(n_live_tup),0) FROM pg_stat_user_tables WHERE schemaname='market' AND relname LIKE 'events_%'"),number("SELECT count(*) FROM market.dirty_hours"),number("SELECT coalesce(sum(pg_total_relation_size(relid)),0) FROM pg_stat_user_tables WHERE schemaname='market'"),number("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='market' AND c.relispartition").toInt(),jobs,
            number("SELECT coalesce(sum(accepted),0) FROM market.ingest_metrics WHERE bucket>=now()-interval '1 minute'"),number("SELECT coalesce(sum(duplicates),0) FROM market.ingest_metrics WHERE bucket>=now()-interval '1 minute'"),
            number("SELECT coalesce(sum(accepted),0) FROM market.ingest_metrics WHERE bucket>=date_trunc('day',now() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC'"),oldest,pool.hikariPoolMXBean.activeConnections,pool.hikariPoolMXBean.idleConnections,
            number("SELECT coalesce(sum(pg_indexes_size(relid)),0) FROM pg_stat_user_tables WHERE schemaname='market'"))
    }
    /** Operational counts include unclassified offers; they are never market references. */
    fun receipts(now:Long=System.currentTimeMillis()):ReceiptSummary = transaction(true) { c ->
        val day=Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        val from=day.minusDays(6).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val until=day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        c.prepareStatement("SELECT country,platform,region_id,service,basis,count(*),max(observed_at) FROM market.events WHERE observed_day>=? AND observed_day<? GROUP BY country,platform,region_id,service,basis ORDER BY count(*) DESC,country,platform,region_id,service,basis LIMIT 501").use { s ->
            s.setObject(1,day.minusDays(6));s.setObject(2,day.plusDays(1))
            s.executeQuery().use { r ->
                val groups=buildList { while(r.next()) add(ReceiptGroup(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getLong(6),r.getTimestamp(7).time)) }
                ReceiptSummary(from,until,groups.take(500),groups.size>500)
            }
        }
    }
    /** Inventory for global administration. Unknown categories are retained, without inferring driver income. */
    fun offerRecords(limit:Int=50,cursor:String?=null,country:Country?=null,platform:Platform?=null):OfferRecordsPage {
        require(limit in 1..5000) { "El límite debe estar entre 1 y 5000" }
        val position=cursor?.let {
            require(it.length in 1..512)
            marketJson.decodeFromString<OfferRecordsCursor>(java.util.Base64.getUrlDecoder().decode(it).toString(Charsets.UTF_8)).also { value ->
                require(value.observedAt in 0..4102444800000L && value.key.matches(Regex("[a-f0-9]{64}")))
            }
        }
        return transaction(true) { c ->
            val clauses=mutableListOf<String>()
            if(country!=null) clauses+="country=?"
            if(platform!=null) clauses+="platform=?"
            fun bind(statement:java.sql.PreparedStatement):Int {
                var index=1
                country?.let {statement.setString(index++,it.name)}
                platform?.let {statement.setString(index++,it.name)}
                return index
            }
            val where=if(clauses.isEmpty()) "" else " WHERE "+clauses.joinToString(" AND ")
            var total=0L;var unclassified=0L;var platforms=0;var latest:Long?=null
            c.prepareStatement("SELECT count(*),count(*) FILTER (WHERE basis='UNKNOWN' OR service='UNKNOWN'),count(DISTINCT platform),max(observed_at) FROM market.events$where").use { s ->
                bind(s)
                s.executeQuery().use {r->r.next();total=r.getLong(1);unclassified=r.getLong(2);platforms=r.getInt(3);latest=r.getTimestamp(4)?.time}
            }
            // The record key is specific to one event. Never expose contributor/account identifiers in cursors.
            val key="encode(sha256(convert_to(contributor || ':' || event_id::text,'UTF8')),'hex')"
            val pageClauses=clauses.toMutableList()
            if(position!=null) pageClauses+="(observed_at,$key)<(?,?)"
            val pageWhere=if(pageClauses.isEmpty()) "" else " WHERE "+pageClauses.joinToString(" AND ")
            val rows=c.prepareStatement("SELECT $key AS record_key,payload FROM market.events$pageWhere ORDER BY observed_at DESC,$key DESC LIMIT ?").use { s ->
                var index=bind(s)
                if(position!=null) {s.setTimestamp(index++,java.sql.Timestamp(position.observedAt));s.setString(index++,position.key)}
                s.setInt(index,limit+1)
                s.executeQuery().use {r->buildList {while(r.next()) {
                    val offer=marketJson.decodeFromString<MarketOffer>(r.getString(2))
                    add(OfferRecord(r.getString(1),offer,offer.ratio(MarketMetric.OFFER_PER_KM)?.toPlainString(),offer.ratio(MarketMetric.OFFER_PER_HOUR)?.toPlainString()))
                }}}
            }
            val items=rows.take(limit)
            val next=if(rows.size>limit) items.last().let { row ->
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(marketJson.encodeToString(OfferRecordsCursor(row.offer.observedAt,row.key)).toByteArray(Charsets.UTF_8))
            } else null
            OfferRecordsPage(total,unclassified,platforms,latest,items,next)
        }
    }
    fun query(filter: AnalyticsFilter, now: Long = System.currentTimeMillis()): AnalyticsResult {
        filter.validate()
        val deadline=System.nanoTime()+10_000_000_000L
        if(filter.metric==MarketMetric.SHIFT_REVENUE_PER_HOUR) {
            val external=references().filter {filter.hour==null && filter.weekday==null && filter.state==null && filter.until>=now-2*86_400_000L && filter.from<=now && it.published && !it.provisional && it.country==filter.country && it.platform==filter.platform && it.metric==filter.metric && it.serviceType==filter.serviceType && it.fareBasis==filter.fareBasis && it.validFrom<=now && it.validUntil>now}.maxByOrNull{it.validFrom}
            return if(external==null) AnalyticsResult(filter,Availability.UNSUPPORTED,limitations=listOf("No se recopilan ingresos personales ni jornadas reales, y no existe una referencia externa comparable verificada."))
            else AnalyticsResult(filter,Availability.AVAILABLE,MarketSource.EXTERNAL_NATIONAL,median=external.value,updatedAt=external.validFrom,confidence=external.confidence,approximate=false,reference=external,limitations=listOf(external.methodology,"Referencia externa; no son ingresos personales de usuarios de Conviene."))
        }
        val p=policy()
        val local=readAggregate(filter,deadline=deadline)
        val national=if(filter.regionId!=null) readAggregate(filter.copy(regionId=null),deadline=deadline) else local
        val sufficient={ v:AggregateValue -> v.valid>=p.minimumOffers && v.contributors.lowerBound>=p.minimumAccounts }
        val ref=references().filter { filter.hour==null && filter.weekday==null && filter.state==null && filter.until>=now-2*86_400_000L && filter.from<=now && it.published && !it.provisional && it.country==filter.country && it.platform==filter.platform && it.metric==filter.metric && it.serviceType==filter.serviceType && it.fareBasis==filter.fareBasis && it.validFrom<=now && it.validUntil>now }.maxByOrNull { it.validFrom }
        val source=when {
            filter.regionId!=null && local.valid>=p.localOffers && local.contributors.lowerBound>=p.localAccounts && local.days.size>=p.localDays -> MarketSource.LOCAL
            sufficient(local) && filter.regionId!=null && sufficient(national) && national.regions.size>=p.minimumRegions -> MarketSource.BLENDED
            sufficient(national) && national.regions.size>=p.minimumRegions -> MarketSource.NATIONAL
            ref!=null -> MarketSource.EXTERNAL_NATIONAL
            else -> null
        }
        if(source==null) {
            val observed=if(filter.regionId==null) readAggregate(filter,deadline=deadline,eligibleRegionsOnly=false) else local
            val provisional=references().filter {filter.hour==null && filter.weekday==null && filter.state==null && filter.until>=now-2*86_400_000L && filter.from<=now && it.published && it.provisional && it.country==filter.country && it.platform==filter.platform && it.metric==filter.metric && it.serviceType==filter.serviceType && it.fareBasis==filter.fareBasis && it.validFrom<=now && it.validUntil>now}.maxByOrNull {it.validFrom}
            return if(provisional==null) AnalyticsResult(filter,if(observed.valid==0L && observed.excluded==0L) Availability.MISSING else Availability.INSUFFICIENT,
                sampleSize=observed.valid,contributors=observed.contributors.lowerBound,excluded=observed.excluded,
                limitations=listOf("No hay una muestra comparable y diversa suficiente. Los conteos corresponden a los filtros; no se publica una tarifa hasta cumplir los requisitos de calidad."))
            else AnalyticsResult(filter,Availability.INSUFFICIENT,MarketSource.PROVISIONAL,sampleSize=observed.valid,contributors=observed.contributors.lowerBound,excluded=observed.excluded,median=provisional.value,updatedAt=provisional.validFrom,reference=provisional,approximate=false,limitations=listOf("Estimación administrativa, solo para simulación orientativa; no respalda advertencias sobre viabilidad.",provisional.methodology))
        }
        if(source==MarketSource.EXTERNAL_NATIONAL) return AnalyticsResult(filter,Availability.AVAILABLE,source,median=ref!!.value,updatedAt=ref.validFrom,confidence=ref.confidence,approximate=false,reference=ref,limitations=listOf(ref.methodology),warningPercent=p.warningPercent)
        // National rows already include local observations: merge national excluding the target region to avoid double counting.
        val rest=if(source==MarketSource.BLENDED) readAggregate(filter.copy(regionId=null),exclude=filter.regionId,deadline=deadline) else AggregateValue()
        val selected=when(source) { MarketSource.LOCAL -> local; MarketSource.BLENDED -> blend(local,rest,p); else -> national }
        val actual=if(source==MarketSource.BLENDED) local.merge(rest) else selected
        val bounds=selected.histogram.percentile(filter.percentile); val median=selected.histogram.percentile(50)
        val mc=MathContext.DECIMAL128
        val availability=if(filter.until>=now-2*86_400_000L && actual.updatedAt<now-2*86_400_000L) Availability.STALE else Availability.AVAILABLE
        return AnalyticsResult(filter,availability,source,actual.valid,actual.contributors.lowerBound,
            median?.let { (it.first+it.second).divide(BigDecimal(2),mc) },bounds?.let { (it.first+it.second).divide(BigDecimal(2),mc) },
            if(actual.valid>0) actual.sumRatios.divide(BigDecimal(actual.valid),mc) else null,
            if(actual.denominator>BigDecimal.ZERO) actual.sumFares.divide(actual.denominator,mc) else null,
            bounds?.first,bounds?.second,actual.updatedAt,if(source==MarketSource.LOCAL) "MEDIUM" else "LOW",limitations=listOf("Muestra voluntaria de ofertas, no ingresos de jornada.","Contribuyentes: cota inferior conservadora por cuentas; no personas verificadas.","Percentiles aproximados: intervalo de valor del 1%.","Los filtros seleccionan intervalos por fecha de inicio; los intervalos en curso pueden estar incompletos.",if(source==MarketSource.BLENDED) "Distribuciones ponderadas por tamaño y diversidad locales; el tamaño publicado es real, no el pseudotamaño de ponderación." else "La selección local exige días representados suficientes.","Medianas ponderadas por cuenta/día; medias y cocientes de totales sobre observaciones muestreadas."),excluded=actual.excluded,minimum=actual.minimum,maximum=actual.maximum,warningPercent=p.warningPercent)
    }
    private fun blend(local: AggregateValue, rest: AggregateValue, p: MarketPolicy): AggregateValue {
        if(rest.valid==0L) return local
        // Reweight whole distributions to an integer pseudo-sample. Expose approximation; never average percentiles.
        val weight=minOf(local.valid.toDouble()/p.localOffers,local.contributors.lowerBound.toDouble()/p.localAccounts,local.days.size.toDouble()/p.localDays).coerceIn(0.0,1.0)
        fun scale(value:AggregateValue, target:Long):AggregateValue {
            val f=BigDecimal(target).divide(BigDecimal(value.valid),MathContext.DECIMAL128)
            return value.copy(valid=target,sumRatios=value.sumRatios*f,sumFares=value.sumFares*f,denominator=value.denominator*f,
                histogram=value.histogram.rescale(target))
        }
        return scale(local,(weight*100000).toLong().coerceAtLeast(1)).merge(scale(rest,((1-weight)*100000).toLong().coerceAtLeast(1)))
    }
    private fun readAggregate(filter:AnalyticsFilter,exclude:String?=null,deadline:Long,eligibleRegionsOnly:Boolean=true):AggregateValue = transaction(true) { c ->
        if(System.nanoTime()>deadline)throw MarketFailure(504,"QUERY_TIMEOUT")
        val thresholds=policy(c)
        val clauses=mutableListOf("grain=?","country=?","platform=?","metric=?","basis=?","service=?","bucket_day BETWEEN ? AND ?","bucket>=?","bucket<?")
        if(filter.regionId!=null) clauses.add("region_id=?"); if(exclude!=null) clauses.add("region_id<>?")
        if(filter.hour!=null) clauses.add("local_hour=?"); if(filter.weekday!=null) clauses.add("local_weekday=?");if(filter.state!=null)clauses.add("state=?")
        c.prepareStatement("SELECT $valueColumns,updated_at,bucket_day,region_id FROM market.aggregates WHERE "+clauses.joinToString(" AND ")).use { s ->
            var i=1
            s.setString(i++,filter.granularity); s.setString(i++,filter.country.name); s.setString(i++,filter.platform.name); s.setString(i++,filter.metric.name); s.setString(i++,filter.fareBasis.name); s.setString(i++,filter.serviceType.name)
            s.setObject(i++,Instant.ofEpochMilli(filter.from).atZone(ZoneOffset.UTC).toLocalDate()); s.setObject(i++,Instant.ofEpochMilli(filter.until).atZone(ZoneOffset.UTC).toLocalDate()); s.setTimestamp(i++,java.sql.Timestamp(filter.from)); s.setTimestamp(i++,java.sql.Timestamp(filter.until))
            if(filter.regionId!=null) s.setString(i++,filter.regionId); if(exclude!=null) s.setString(i++,exclude); filter.hour?.let { s.setInt(i++,it) }; filter.weekday?.let { s.setInt(i++,it) };filter.state?.let{s.setString(i,it.name)}
            s.fetchSize=500
            s.executeQuery().use { r ->
                val regional=mutableMapOf<String,AggregateValue>();var count=0
                while(r.next()) {if(System.nanoTime()>deadline)throw MarketFailure(504,"QUERY_TIMEOUT");require(++count<=100000) {"Reduce el periodo o los filtros"};val region=r.getString("region_id");regional[region]=(regional[region] ?: AggregateValue()).merge(loadValue(r,1))}
                regional.values.filter {!eligibleRegionsOnly || filter.regionId!=null || (it.valid>=thresholds.minimumOffers && it.contributors.lowerBound>=thresholds.minimumAccounts)}.fold(AggregateValue(),AggregateValue::merge)
            }
        }
    }
}
