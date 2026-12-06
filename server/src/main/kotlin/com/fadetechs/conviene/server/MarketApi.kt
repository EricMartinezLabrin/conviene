package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.io.ByteArrayOutputStream

@Serializable data class MarketMe(val id: String, val role: String)
@Serializable data class GoalRequest(val config: DriverConfig, val platform: Platform)
@Serializable data class AlternativeRequest(val config: DriverConfig, val platform: Platform, val shiftRevenuePerHour: String, val kilometresPerWorkingHour: String)

internal suspend inline fun <reified T> ApplicationCall.marketBody(): T {
    val input=receiveChannel(); val output=ByteArrayOutputStream(); val chunk=ByteArray(4096)
    while(true) { val n=input.readAvailable(chunk,0,chunk.size); if(n<0) break; if(output.size()+n>262144) throw MarketFailure(413,"BODY_TOO_LARGE"); output.write(chunk,0,n) }
    return marketJson.decodeFromString(output.toString(Charsets.UTF_8))
}
/** Authentication is injected for route tests; production always supplies the Clerk verifier. */
fun Application.marketApi(store: MarketStore, authenticate: (String?) -> MarketPrincipal, origins: Set<String> = emptySet(), commerce: CommerceStore? = null) {
    if(origins.isNotEmpty()) install(CORS) {
        origins.forEach { origin -> val uri=java.net.URI(origin); require(uri.scheme in setOf("http","https") && uri.host!=null); allowHost(uri.authority,schemes=listOf(uri.scheme)) }
        allowHeader(HttpHeaders.Authorization); allowHeader(HttpHeaders.ContentType)
        // Public catalog GETs are anonymous; the landing needs its own origin in ADMIN_ORIGINS.
        allowMethod(HttpMethod.Post); allowMethod(HttpMethod.Put); allowMethod(HttpMethod.Delete)
    }
    val reads=RateLimit(); val writes=RateLimit()
    fun ApplicationCall.principal(admin: Boolean = false, write: Boolean = false): MarketPrincipal {
        val who=authenticate(request.headers[HttpHeaders.Authorization])
        if(admin && who.role=="viewer" && commerce?.hasStaff(who.subject)==true) throw MarketFailure(403,"COMMERCIAL_SCOPE_REQUIRED")
        if(admin && who.role !in setOf("admin","viewer")) throw MarketFailure(403,"ADMIN_REQUIRED")
        if(admin && write && who.role!="admin") throw MarketFailure(403,"ADMIN_WRITE_REQUIRED")
        if(!(if(write) writes else reads).allow(who.subject,System.currentTimeMillis())) throw MarketFailure(429,"RATE_LIMIT")
        return who
    }
    suspend fun ApplicationCall.analytics(): AnalyticsResult {
        val who = principal()
        val filter=marketBody<AnalyticsFilter>()
        commerce?.limitAnalytics(who, filter)
        return withTimeout(20_000) {withContext(Dispatchers.IO) { store.cachedQuery(filter) }}
    }
    routing {
        route("/v1/market") {
            get("/me") { val who=call.principal(); call.respond(MarketMe(who.subject,who.role)) }
            get("/regions") { call.principal(); call.respond(withContext(Dispatchers.IO) { store.regions() }) }
            get("/policy") {call.principal();call.respond(withContext(Dispatchers.IO){store.policy()})}
            get("/consent") { val who=call.principal(); call.respond(withContext(Dispatchers.IO) { store.consent(who.subject) }) }
            put("/consent") { val who=call.principal(write=true); val body=call.marketBody<ContributionConsent>(); call.respond(withContext(Dispatchers.IO) { store.consent(who.subject,body) }) }
            delete("/contributions") { val who=call.principal(write=true); withContext(Dispatchers.IO) { store.deleteContributions(who.subject) }; call.respond(HttpStatusCode.Accepted,ApiError("DELETION_QUEUED")) }
            post("/offers/batch") { val who=call.principal(write=true); val batch=call.marketBody<OfferBatch>(); call.respond(withContext(Dispatchers.IO) { store.ingest(who.subject,batch) }) }
            post("/statistics") { call.respond(call.analytics()) }
            post("/goals") { call.principal(); val body=call.marketBody<GoalRequest>(); call.respond(FinancialPlanning.recommend(body.config,body.platform)) }
            post("/alternatives") { call.principal(); val body=call.marketBody<AlternativeRequest>(); call.respond(FinancialPlanning.alternative(body.config,body.platform,decimal(body.shiftRevenuePerHour),decimal(body.kilometresPerWorkingHour))) }
        }
        route("/v1/analytics") {
            post("/query") { call.respond(call.analytics()) }
            post("/compare") {
                val who=call.principal(); val filters=call.marketBody<List<AnalyticsFilter>>(); require(filters.size in 2..5)
                filters.forEach { commerce?.limitAnalytics(who,it) }
                require(filters.map { it.country to it.metric }.distinct().size==1) { "Compara la misma moneda y métrica" }
                call.respond(withTimeout(20_000) {withContext(Dispatchers.IO) { filters.map {ensureActive();store.cachedQuery(it) } }})
            }
            post("/series") {
                val who=call.principal(); val filters=call.marketBody<List<AnalyticsFilter>>(); require(filters.size in 1..31)
                filters.forEach { commerce?.limitAnalytics(who,it) }
                require(filters.map { it.country to it.metric }.distinct().size==1)
                call.respond(withTimeout(20_000) {withContext(Dispatchers.IO) { filters.map {ensureActive();store.cachedQuery(it) } }})
            }
        }
        route("/v1/admin/market") {
            get("/me") { val who=call.principal(admin=true); call.respond(MarketMe(who.subject,who.role)) }
            get("/health") { call.principal(admin=true); call.respond(withContext(Dispatchers.IO) { store.health() }) }
            get("/receipts") { call.principal(admin=true); call.respond(withContext(Dispatchers.IO) { store.receipts() }) }
            get("/offers") {
                call.principal(admin=true)
                val params=call.request.queryParameters
                val limit=params["limit"]?.toInt() ?: 50
                val country=params["country"]?.let(Country::valueOf)
                val platform=params["platform"]?.let(Platform::valueOf)
                call.respond(withContext(Dispatchers.IO) { store.offerRecords(limit,params["cursor"],country,platform) })
            }
            get("/audit") {call.principal(admin=true);val before=call.request.queryParameters["before"]?.toLong() ?: Long.MAX_VALUE;val limit=call.request.queryParameters["limit"]?.toInt() ?: 50;call.respond(withContext(Dispatchers.IO){store.auditPage(before,limit)})}
            get("/policy") { call.principal(admin=true); call.respond(withContext(Dispatchers.IO) { store.policy() }) }
            put("/policy") { val who=call.principal(admin=true,write=true); val body=call.marketBody<MarketPolicy>(); withContext(Dispatchers.IO) { store.savePolicy(body,who.subject) }; call.respond(body) }
            get("/references") { call.principal(admin=true); call.respond(withContext(Dispatchers.IO) { store.references() }) }
            put("/references") { val who=call.principal(admin=true,write=true); val body=call.marketBody<MarketReference>(); withContext(Dispatchers.IO) { store.saveReference(body,who.subject) }; call.respond(body) }
            put("/regions") { val who=call.principal(admin=true,write=true); val body=call.marketBody<MarketRegion>(); withContext(Dispatchers.IO) { store.saveRegion(body,who.subject) }; call.respond(body) }
        }
    }
}
class MarketJobs(private val store: MarketStore) : AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    fun start() {
        scope.launch {
            var nextMaintenance=0L
            while(isActive) {
                try {
                    if(System.currentTimeMillis()>=nextMaintenance) {
                        try {store.maintainPartitions()}catch(e:Exception){store.recordFailure("partitions");throw e}
                        nextMaintenance=System.currentTimeMillis()+3_600_000
                    }
                    store.aggregatePending()
                    try {store.cleanup()}catch(e:Exception){store.recordFailure("cleanup");throw e}
                }
                catch(e: kotlinx.coroutines.CancellationException) { throw e }
                catch(_:Exception) { org.slf4j.LoggerFactory.getLogger(MarketJobs::class.java).error("Market maintenance failed; inspect market.jobs and aggregation backlog") }
                delay(60_000)
            }
        }
    }
    override fun close() { scope.cancel() }
}
