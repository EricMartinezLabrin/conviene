package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.*
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.AfterClass
import io.ktor.server.testing.*
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.encodeToString

class MarketStoreTest {
    companion object {
        private lateinit var store:MarketStore
        @JvmStatic @BeforeClass fun setup() {
            val url=System.getenv("MARKET_TEST_JDBC_URL")
            assumeTrue("An isolated PostgreSQL test database is required",url!=null)
            require(url!!.matches(Regex("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/conviene_test_[a-z0-9_]+")))
            java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.createStatement().use {it.execute("DROP SCHEMA IF EXISTS market CASCADE")}}
            store=MarketStore(url,"conviene_test","",ContributorIds("only-for-isolated-tests-01234567890123456789"))
            store.initialize()
            store.savePolicy(MarketPolicy(localOffers=100,localAccounts=10,localDays=1),"test-admin")
        }
        @JvmStatic @AfterClass fun close() { if(::store.isInitialized) store.close() }
    }
    @Test fun fullIngestAggregationRevisionRetentionAndPrivacyPath() {
        val now=System.currentTimeMillis()
        val offers=mutableListOf<MarketOffer>()
        repeat(12) { user ->
            val consent=store.consent("test-$user",ContributionConsent(true,"mx-tampico"))
            val batch=(0 until 10).map { MarketOffer(UUID.randomUUID().toString(),1,now,"mx-tampico",Country.MX,Platform.UBER,ServiceType.RIDE,FareBasis.DRIVER_PAYMENT,decimal("100"),1.0,9.0,2.0,18.0) }
            offers+=batch
            assertEquals(BatchReceipt(10,0),store.ingest("test-$user",OfferBatch(consent.version!!,batch),now))
            assertEquals(BatchReceipt(0,10),store.ingest("test-$user",OfferBatch(consent.version!!,batch),now))
        }
        val utc=Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        val filter=AnalyticsFilter(Country.MX,Platform.UBER,MarketMetric.OFFER_PER_KM,utc.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),utc.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),"mx-tampico",ServiceType.RIDE)
        assertEquals(Availability.MISSING,store.query(filter).availability)
        assertFailsWith<MarketFailure> { store.cleanup(Instant.ofEpochMilli(now).plus(32,ChronoUnit.DAYS)) }
        store.aggregatePending(24)
        val before=store.query(filter)
        assertEquals(Availability.AVAILABLE,before.availability)
        assertEquals(120,before.sampleSize)
        assertTrue(before.contributors>=10)
        assertTrue(before.percentileLower!!<=decimal("10") && before.percentileUpper!!>=decimal("10"))
        assertEquals(Availability.MISSING,store.query(filter.copy(country=Country.CL,regionId="cl-santiago")).availability)
        assertEquals(Availability.UNSUPPORTED,store.query(filter.copy(metric=MarketMetric.SHIFT_REVENUE_PER_HOUR)).availability)
        val previous=store.consent("test-0")
        val changed=offers.first().copy(revision=2,fare=decimal("200"))
        assertEquals(BatchReceipt(1,0),store.ingest("test-0",OfferBatch(previous.version!!,listOf(changed)),now))
        assertFailsWith<IllegalArgumentException> { store.ingest("test-0",OfferBatch(previous.version!!,listOf(changed.copy(fare=decimal("201")))),now) }
        store.aggregatePending(24)
        assertEquals(120,store.query(filter).sampleSize)
        store.consent("test-0",ContributionConsent(false,null))
        assertFailsWith<MarketFailure> { store.ingest("test-0",OfferBatch(previous.version!!,listOf(changed)),now) }
        store.cleanup(Instant.ofEpochMilli(now).plus(32,ChronoUnit.DAYS))
        assertEquals(before.sampleSize,store.query(filter).sampleSize)
        store.maintainPartitions(Instant.ofEpochMilli(now).plus(32,ChronoUnit.DAYS))
    }
    @Test fun referencesAreValidatedAndProvisionalCannotSupportWarnings() {
        val now=System.currentTimeMillis()
        val provisional=MarketReference(country=Country.CL,platform=Platform.INDRIVE,serviceType=ServiceType.RIDE,fareBasis=FareBasis.DRIVER_PAYMENT,metric=MarketMetric.OFFER_PER_KM,value=decimal("1000"),source="Estimación administrativa",sourceUrl="",methodology="Solo una simulación provisional sin datos verificados",validFrom=now-1000,validUntil=now+86400000,published=true)
        store.saveReference(provisional,"admin-test")
        val filter=AnalyticsFilter(Country.CL,Platform.INDRIVE,MarketMetric.OFFER_PER_KM,now-86400000,now,serviceType=ServiceType.RIDE)
        assertEquals(MarketSource.PROVISIONAL,store.query(filter).source)
        assertNull(MarketRecommendations.warning(decimal("5000"),store.query(filter)))
        assertFailsWith<IllegalArgumentException> { store.saveReference(provisional.copy(provisional=false),"admin-test") }
    }
    @Test fun receiptCountsIncludeUnknownButNeverTurnSmallSamplesIntoReferences() {
        val now=System.currentTimeMillis()
        val region="cl-valparaiso"
        val consent=store.consent("receipt-test",ContributionConsent(true,region))
        val unknown=MarketOffer(UUID.randomUUID().toString(),1,now,region,Country.CL,Platform.UBER,ServiceType.UNKNOWN,FareBasis.UNKNOWN,decimal("1000"),1.0,9.0,2.0,18.0)
        val known=unknown.copy(eventId=UUID.randomUUID().toString(),serviceType=ServiceType.DELIVERY,fareBasis=FareBasis.DRIVER_PAYMENT)
        store.ingest("receipt-test",OfferBatch(consent.version!!,listOf(unknown,known)))
        // Replayed batches do not inflate receipt counts.
        store.ingest("receipt-test",OfferBatch(consent.version!!,listOf(unknown,known)))
        val receipts=store.receipts(now).groups.filter {it.regionId==region && it.platform=="UBER"}
        assertEquals(2,receipts.sumOf {it.offers})
        assertEquals(1,receipts.single {it.fareBasis=="UNKNOWN"}.offers)
        store.aggregatePending(48)
        val day=Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        val filter=AnalyticsFilter(Country.CL,Platform.UBER,MarketMetric.OFFER_PER_KM,
            day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),serviceType=ServiceType.DELIVERY)
        for(scope in listOf(filter,filter.copy(regionId=region))) {
            val result=store.query(scope)
            assertEquals(Availability.INSUFFICIENT,result.availability)
            assertEquals(1,result.sampleSize)
            assertNull(result.median)
            assertNull(MarketRecommendations.warning(decimal("10000"),result))
        }
        assertEquals(Availability.MISSING,store.query(filter.copy(serviceType=ServiceType.RIDE_PLUS)).availability)
    }
    @Test fun httpAuthorizationBodyLimitsAndPrivacyBoundary() = testApplication {
        application {
            subscriptionApi({error("Unused billing")},{_,_,_->error("Unused billing")},{false},"com.fadetechs.conviene")
            marketApi(store,{header->when(header){"Bearer synthetic-admin"->MarketPrincipal("http-admin","admin");"Bearer synthetic-viewer"->MarketPrincipal("http-viewer","viewer");"Bearer synthetic-driver"->MarketPrincipal("http-driver","driver");else->throw MarketFailure(401,"AUTH_REQUIRED")}})
        }
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/market/regions").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/market/health"){bearerAuth("synthetic-driver")}.status)
        assertEquals(HttpStatusCode.OK,client.get("/v1/admin/market/health"){bearerAuth("synthetic-viewer")}.status)
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/admin/market/receipts").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/market/receipts"){bearerAuth("synthetic-driver")}.status)
        assertEquals(HttpStatusCode.OK,client.get("/v1/admin/market/receipts"){bearerAuth("synthetic-admin")}.status)
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/admin/market/offers").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/market/offers"){bearerAuth("synthetic-driver")}.status)
        assertEquals(HttpStatusCode.OK,client.get("/v1/admin/market/offers?limit=5000"){bearerAuth("synthetic-admin")}.status)
        assertEquals(HttpStatusCode.BadRequest,client.get("/v1/admin/market/offers?limit=5001"){bearerAuth("synthetic-admin")}.status)
        assertEquals(HttpStatusCode.BadRequest,client.get("/v1/admin/market/offers?cursor=invalid"){bearerAuth("synthetic-admin")}.status)
        assertEquals(HttpStatusCode.Forbidden,client.put("/v1/admin/market/policy"){bearerAuth("synthetic-viewer");setBody("{}");contentType(ContentType.Application.Json)}.status)
        assertEquals(HttpStatusCode.OK,client.get("/v1/admin/market/audit?limit=5"){bearerAuth("synthetic-admin")}.status)
        val forbidden=client.post("/v1/analytics/query"){bearerAuth("synthetic-driver");contentType(ContentType.Application.Json);setBody("{\"sql\":\"select * from market.events\"}")}
        assertEquals(HttpStatusCode.BadRequest,forbidden.status)
        assertEquals(HttpStatusCode.PayloadTooLarge,client.post("/v1/market/offers/batch"){bearerAuth("synthetic-driver");setBody("x".repeat(262145))}.status)
        repeat(31) {index->val response=client.get("/v1/market/me"){bearerAuth("synthetic-driver")};if(index==30)assertEquals(HttpStatusCode.TooManyRequests,response.status)}
    }
    @Test fun rawInventoryIncludesUnclassifiedOffersAndPagesWithoutLosingTimestampTies() {
        val now=System.currentTimeMillis()
        val sharedId=UUID.randomUUID().toString()
        repeat(3) { account ->
            val who="raw-inventory-$account"
            val consent=store.consent(who,ContributionConsent(true,"cl-concepcion"))
            val one=MarketOffer(sharedId,1,now,"cl-concepcion",Country.CL,Platform.INDRIVE,ServiceType.UNKNOWN,FareBasis.UNKNOWN,decimal("1000"),1.0,9.0,null,null)
            val two=one.copy(eventId=UUID.randomUUID().toString())
            store.ingest(who,OfferBatch(consent.version!!,listOf(one,two)),now)
        }
        val collected=mutableListOf<OfferRecord>()
        var cursor:String?=null
        do {
            val page=store.offerRecords(2,cursor,Country.CL,Platform.INDRIVE)
            assertEquals(6,page.total);assertEquals(6,page.unclassified);assertEquals(1,page.platforms)
            assertEquals(2,page.items.size)
            collected+=page.items;cursor=page.nextCursor
        } while(cursor!=null)
        assertEquals(6,collected.size);assertEquals(6,collected.map {it.key}.distinct().size)
        assertTrue(collected.all {it.offer.fareBasis==FareBasis.UNKNOWN&&it.offeredPerKm!!.toBigDecimal().compareTo(decimal("100"))==0&&it.offeredPerHour==null})
        val payload=marketJson.encodeToString(store.offerRecords(5000,country=Country.CL,platform=Platform.INDRIVE))
        assertFalse(payload.contains("contributor"));assertFalse(payload.contains("raw-inventory-"))
        assertFailsWith<IllegalArgumentException>{store.offerRecords(5001)}
        assertFailsWith<IllegalArgumentException>{store.offerRecords(cursor="invalid")}
    }
    @Test fun concurrentIdempotentBatchesAndConfirmedStates() {
        val now=System.currentTimeMillis()
        val consent=store.consent("concurrent",ContributionConsent(true,"mx-tampico"))
        val offer=MarketOffer(UUID.randomUUID().toString(),1,now-3600000,"mx-tampico",Country.MX,Platform.INDRIVE,ServiceType.RIDE,FareBasis.DRIVER_PAYMENT,decimal("100"),1.0,9.0,null,null)
        val executor=java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val receipts=executor.invokeAll((1..4).map {java.util.concurrent.Callable {store.ingest("concurrent",OfferBatch(consent.version!!,listOf(offer)),now)}}).map {it.get()}
            assertEquals(1,receipts.sumOf {it.accepted});assertEquals(3,receipts.sumOf {it.duplicates})
            store.ingest("concurrent",OfferBatch(consent.version!!,listOf(offer.copy(revision=2,state=MarketState.COMPLETED_CONFIRMED))),now)
            assertFailsWith<IllegalArgumentException>{store.ingest("concurrent",OfferBatch(consent.version!!,listOf(offer.copy(revision=3))),now)}
            val jobs=executor.invokeAll((1..2).map {java.util.concurrent.Callable {store.aggregatePending(48)}})
            jobs.forEach{it.get()}
        }finally {executor.shutdownNow()}
    }
    @Test fun progressiveNationalLocalAndHistoricalDistributionsUseRealSamples() {
        val saved=store.policy();val now=System.currentTimeMillis()-7200000
        try {
            store.savePolicy(saved.copy(localOffers=1000,localAccounts=30,localDays=7),"test")
            listOf("mx-tampico","mx-cdmx","mx-guadalajara").forEachIndexed {regionIndex,region->repeat(12){user->
                val subject="progress-$regionIndex-$user";val consent=store.consent(subject,ContributionConsent(true,region))
                val offers=List(10){MarketOffer(UUID.randomUUID().toString(),1,now,region,Country.MX,Platform.DIDI,ServiceType.RIDE,FareBasis.DRIVER_PAYMENT,decimal((100+regionIndex*10).toString()),1.0,9.0,2.0,18.0)}
                store.ingest(subject,OfferBatch(consent.version!!,offers))
            }}
            store.aggregatePending(48)
            val day=Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
            val filter=AnalyticsFilter(Country.MX,Platform.DIDI,MarketMetric.OFFER_PER_KM,day.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),day.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),serviceType=ServiceType.RIDE)
            assertEquals(MarketSource.NATIONAL,store.query(filter).source)
            val blended=store.query(filter.copy(regionId="mx-tampico"))
            assertEquals(MarketSource.BLENDED,blended.source);assertEquals(360,blended.sampleSize)
            assertEquals(0,store.query(filter.copy(state=MarketState.COMPLETED_CONFIRMED)).sampleSize)
            val month=filter.copy(granularity="MONTH",from=day.withDayOfMonth(1).minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),until=day.withDayOfMonth(1).plusMonths(1).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            assertEquals(store.query(filter).median,store.query(month).median)
            assertEquals(0,decimal("10").compareTo(store.query(month).minimum!!))
            store.savePolicy(saved,"test")
            assertEquals(MarketSource.LOCAL,store.query(filter.copy(regionId="mx-tampico")).source)
        }finally{store.savePolicy(saved,"test")}
    }
}
