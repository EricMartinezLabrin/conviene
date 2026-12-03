package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import io.ktor.server.testing.*
import io.ktor.client.request.*
import io.ktor.http.*
import java.io.File
import java.lang.management.ManagementFactory
import java.time.*
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import kotlin.test.*

/** Opt-in synthetic benchmark. Never accepts production database names or remote addresses. */
class MarketLoadTest {
    @Test fun syntheticHttpAndPostgresProfile() = runBlocking {withTimeout(900_000) {runTestApplication {
        val users=System.getenv("MARKET_LOAD_USERS")?.toIntOrNull()
        assumeTrue("Opt-in isolated load profile",users!=null)
        require(users in setOf(100,1000,10000,100000))
        val url=System.getenv("MARKET_LOAD_JDBC_URL") ?: error("MARKET_LOAD_JDBC_URL required")
        require(url.matches(Regex("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/conviene_test_load")))
        java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.createStatement().use {it.execute("DROP SCHEMA IF EXISTS market CASCADE")}}
        val store=MarketStore(url,"conviene_test","",ContributorIds("synthetic-load-only-012345678901234567890"))
        store.initialize()
        application {
            subscriptionApi({error("Unused")},{_,_,_->error("Unused")},{false},"com.fadetechs.conviene")
            marketApi(store,{h->require(h!=null && h.matches(Regex("Bearer synthetic-[0-9]+")));MarketPrincipal(h.removePrefix("Bearer "),"driver")})
        }
        val observed=System.currentTimeMillis()-3600000
        val cpu=ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean
        val cpuStart=cpu?.processCpuTime ?: 0L
        val retries=AtomicInteger()
        val walStart=java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.createStatement().use {s->s.executeQuery("SELECT pg_current_wal_lsn()::text").use {r->r.next();r.getString(1)}}}
        val latency=ConcurrentLinkedQueue<Long>();val next=AtomicInteger();val start=System.nanoTime()
        try {
            coroutineScope {repeat(8) {launch(Dispatchers.IO) {
                while(true) {
                    val user=next.getAndIncrement();if(user>=users!!)break
                    val subject="synthetic-$user"
                    val region=listOf("mx-tampico","mx-cdmx","mx-guadalajara")[user%3]
                    val consent=store.consent(subject,ContributionConsent(true,region))
                    repeat(2) {
                        val offers=List(100) {MarketOffer(UUID.randomUUID().toString(),1,observed,region,Country.MX,Platform.UBER,ServiceType.RIDE,FareBasis.DRIVER_PAYMENT,decimal((50+user%150).toString()),1.0,9.0,2.0,18.0)}
                        val before=System.nanoTime()
                        val body=marketJson.encodeToString(OfferBatch(consent.version!!,offers))
                        suspend fun send()=client.post("/v1/market/offers/batch") {bearerAuth(subject);contentType(ContentType.Application.Json);setBody(body)}
                        var response=send();var attempt=0
                        while(response.status==HttpStatusCode.ServiceUnavailable && attempt<3) {retries.incrementAndGet();delay(100L shl attempt);attempt++;response=send()}
                        assertEquals(HttpStatusCode.OK,response.status,"synthetic account $user")
                        latency+=(System.nanoTime()-before)/1_000_000
                    }
                }
            }}}
            val ingestMs=(System.nanoTime()-start)/1_000_000
            val aggregateStart=System.nanoTime();store.aggregatePending(48);val aggregateMs=(System.nanoTime()-aggregateStart)/1_000_000
            val day=Instant.ofEpochMilli(observed).atZone(ZoneOffset.UTC).toLocalDate()
            val filter=AnalyticsFilter(Country.MX,Platform.UBER,MarketMetric.OFFER_PER_KM,day.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),serviceType=ServiceType.RIDE)
            val queryStart=System.nanoTime();val result=store.query(filter);val queryMs=(System.nanoTime()-queryStart)/1_000_000
            assertEquals(users!!.toLong()*200,result.sampleSize)
            val health=store.health();val sorted=latency.sorted()
            val walBytes=java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.prepareStatement("SELECT pg_wal_lsn_diff(pg_current_wal_lsn(),?::pg_lsn)").use {s->s.setString(1,walStart);s.executeQuery().use {r->r.next();r.getLong(1)}}}
            val plan=java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.createStatement().use {s->s.executeQuery("EXPLAIN (ANALYZE,BUFFERS) SELECT valid_count FROM market.aggregates WHERE grain='DAY' AND country='MX' AND platform='UBER' AND metric='OFFER_PER_KM' AND bucket_day>='$day'::date-1 AND bucket_day<='$day'::date+1").use {r->buildList {while(r.next())add(r.getString(1))}}}}
            val report=buildJsonObject {
                put("synthetic",true);put("users",users);put("offers",users*200);put("httpConcurrency",8);put("ingestMs",ingestMs);put("offersPerSecond",users*200000.0/ingestMs)
                put("batchP50Ms",sorted[sorted.size/2]);put("batchP95Ms",sorted[(sorted.size*.95).toInt().coerceAtMost(sorted.lastIndex)])
                put("aggregateMs",aggregateMs);put("queryMs",queryMs);put("marketBytes",health.storageBytes)
                put("jvmHeapUsedBytes",ManagementFactory.getMemoryMXBean().heapMemoryUsage.used);put("availableProcessors",Runtime.getRuntime().availableProcessors())
                put("jvmPeakHeapBytes",ManagementFactory.getMemoryPoolMXBeans().filter {it.type==java.lang.management.MemoryType.HEAP}.sumOf {it.peakUsage.used})
                put("jvmProcessCpuMs",((cpu?.processCpuTime ?: cpuStart)-cpuStart)/1_000_000);put("clusterWalBytes",walBytes);put("httpRetries",retries.get())
                put("explain",JsonArray(plan.map(::JsonPrimitive)))
            }
            File("../.gradle/market-load-$users.json").writeText(Json {prettyPrint=true}.encodeToString(report))
        }finally {store.close()}
    }}}
}
