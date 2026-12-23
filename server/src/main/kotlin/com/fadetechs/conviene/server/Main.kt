package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.io.ByteArrayOutputStream

private val wireJson = Json { ignoreUnknownKeys = true }
private suspend fun ApplicationCall.boundedBody(max: Int): String {
    val input = receiveChannel()
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while(true) {
        val read = input.readAvailable(buffer, 0, buffer.size)
        if(read < 0) break
        require(output.size() + read <= max) { "Request too large" }
        output.write(buffer, 0, read)
    }
    return output.toString(Charsets.UTF_8.name())
}

@Serializable data class PubSubMessage(val data: String, val messageId: String)
@Serializable data class PubSubEnvelope(val message: PubSubMessage)

/** Fixed bounded buckets; forwarding headers are not trusted. Put a rate limiter at the public proxy as well. */
class RateLimit {
    private val buckets = ConcurrentHashMap<String, Pair<Long, Int>>()
    @Synchronized fun allow(key: String, now: Long): Boolean {
        if(buckets.size > 10_000) buckets.entries.removeIf { now - it.value.first > 60_000 }
        if(buckets.size > 10_000 && !buckets.containsKey(key)) return false
        val previous = buckets[key]
        val current = if(previous == null || now - previous.first >= 60_000) now to 1 else previous.first to previous.second + 1
        buckets[key] = current
        return current.second <= 30
    }
}

fun Application.subscriptionApi(verify: suspend (String) -> VerifiedPurchase,
    save: suspend (String, VerifiedPurchase, String?) -> Entitlement,
    authenticate: (String?) -> Boolean, packageName: String, billingEnabled: Boolean = true,
    authenticateAccount: ((String?) -> MarketPrincipal)? = null) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; encodeDefaults=true }) }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            if(cause is kotlinx.coroutines.TimeoutCancellationException) {call.respond(HttpStatusCode.GatewayTimeout,ApiError("QUERY_TIMEOUT"));return@exception}
            if(cause is kotlinx.coroutines.CancellationException)throw cause
            if(cause is MarketFailure) {
                call.respond(HttpStatusCode.fromValue(cause.status), ApiError(cause.code))
                return@exception
            }
            val status = if(cause is IllegalArgumentException || cause is kotlinx.serialization.SerializationException) HttpStatusCode.BadRequest else HttpStatusCode.ServiceUnavailable
            if(status==HttpStatusCode.ServiceUnavailable)call.application.environment.log.error("API failure type={} sqlState={}",cause.javaClass.simpleName,(cause as? java.sql.SQLException)?.sqlState ?: "none")
            call.respond(status, ApiError(if(status == HttpStatusCode.BadRequest) "Invalid request" else "Verification temporarily unavailable"))
        }
    }
    val limiter = RateLimit()
    routing {
        get("/health") { call.respondText("ok") }
        post("/v1/purchases/verify") {
            if(!billingEnabled) { call.respond(HttpStatusCode.ServiceUnavailable,ApiError("BILLING_DISABLED"));return@post }
            if(!limiter.allow(call.request.local.remoteHost, System.currentTimeMillis())) { call.respond(HttpStatusCode.TooManyRequests, ApiError("Try later")); return@post }
            val body = call.boundedBody(16_384)
            val request = Json.decodeFromString<PurchaseRequest>(body)
            require(request.productId == PRODUCT && request.purchaseToken.length in 10..8192)
            val header = call.request.headers[HttpHeaders.Authorization]
            val account = if (header != null && authenticateAccount != null) authenticateAccount(header) else null
            val purchase = verify(request.purchaseToken)
            call.respond(save(request.purchaseToken, account?.let { purchase.forAccount(it.subject) } ?: purchase, null))
        }
        post("/v1/google/rtdn") {
            if(!billingEnabled) { call.respond(HttpStatusCode.ServiceUnavailable,ApiError("BILLING_DISABLED"));return@post }
            if(!authenticate(call.request.headers[HttpHeaders.Authorization])) { call.respond(HttpStatusCode.Unauthorized, ApiError("Unauthorized")); return@post }
            val body = call.boundedBody(32_768)
            val envelope = wireJson.decodeFromString<PubSubEnvelope>(body)
            require(envelope.message.messageId.length in 1..256)
            val payload = Json.parseToJsonElement(String(Base64.getDecoder().decode(envelope.message.data), Charsets.UTF_8)).jsonObject
            require(payload["packageName"]?.jsonPrimitive?.content == packageName)
            val notification = payload["subscriptionNotification"]?.jsonObject
            if(notification != null) {
                val token = notification["purchaseToken"]?.jsonPrimitive?.content ?: throw IllegalArgumentException()
                require(token.length in 10..8192)
                // Fetch current authoritative state; notification type/order alone never grants access.
                save(token, verify(token), envelope.message.messageId)
            } else {
                // Test messages are acknowledged; voided purchases also trigger an authoritative lookup.
                val voided = payload["voidedPurchaseNotification"]?.jsonObject
                val token = voided?.get("purchaseToken")?.jsonPrimitive?.content
                if(token != null) { require(token.length in 10..8192); save(token, verify(token), envelope.message.messageId) }
                else require(payload["testNotification"] != null)
            }
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
fun main() {
    val settings=ServerEnvironment.load()
    fun env(name: String) = settings.required(name)
    fun envSet(name:String)=settings.list(name)
    val billingEnabled=settings.flag("BILLING_ENABLED",true)
    val marketEnabled=settings.flag("MARKET_ENABLED",false)
    val pushEnabled=settings.flag("FCM_ENABLED",false)
    require(!pushEnabled || marketEnabled) {"FCM_ENABLED requires MARKET_ENABLED"}
    val port=settings.value("PORT")?.toInt() ?: 8080
    require(port in 1..65535) {"PORT must be between 1 and 65535"}
    val host=settings.value("HOST") ?: "0.0.0.0"
    val packageName = "com.fadetechs.conviene"
    // Validate external configuration before opening pools or initializing persistent tables.
    val appRelease = configuredAppRelease(settings)
    val pushSender=if(pushEnabled) FirebasePush(env("FCM_PROJECT_ID"),settings.value("FCM_CREDENTIALS_FILE")) else null
    val directoryKey = if(marketEnabled) settings.value("CLERK_SECRET_KEY") else null
    require(directoryKey==null || directoryKey.startsWith("sk_live_")) { "CLERK_SECRET_KEY must belong to the production Clerk instance" }
    val auth = if(billingEnabled) PubSubAuth(env("PUBSUB_AUDIENCE"),env("PUBSUB_SERVICE_ACCOUNT")) else null
    val play = if(billingEnabled) GooglePlay(packageName,settings.value("GOOGLE_APPLICATION_CREDENTIALS")) else null
    val clerk = if(marketEnabled) MarketAuth(env("CLERK_ISSUER"),settings.value("CLERK_AUDIENCE"),envSet("CLERK_AUTHORIZED_PARTIES"),envSet("CLERK_ADMIN_SUBJECTS"),envSet("CLERK_VIEWER_SUBJECTS")) else null
    val ids = if(marketEnabled) ContributorIds(env("MARKET_HMAC_SECRET")) else null
    val store = if(billingEnabled) PurchaseStore(env("JDBC_URL"),env("DB_USER"),env("DB_PASSWORD")).also {it.initialize()} else null
    val market = ids?.let {MarketStore(env("JDBC_URL"),env("DB_USER"),env("DB_PASSWORD"),it).also { db->db.initialize() }}
    val jobs=market?.let { MarketJobs(it).also { job -> job.start() } }
    val commerce=market?.let { CommerceStore(it, envSet("CLERK_ADMIN_SUBJECTS"), store) }
    val push=market?.let { PushStore(it,checkNotNull(commerce)) }
    val pushJobs=if(pushSender!=null && push!=null) PushDispatcher(push,pushSender::send).also {it.start()} else null
    val directory=commerce?.let { db -> directoryKey?.let { key ->
        ClerkDirectory(key,db).also { it.start() }
    } }
    val server = embeddedServer(Netty, port = port, host = host) {
        subscriptionApi({token->checkNotNull(play).verify(token)}, {token,purchase,message->checkNotNull(store).save(token,purchase,message)}, {header->auth?.accepts(header)==true}, packageName, billingEnabled, clerk?.let { it::authenticate })
        appUpdateApi(appRelease)
        playCatalogApi(play?.let { PlayCatalog(it::catalogRequest) }, clerk?.let { it::authenticate })
        if(market!=null && clerk!=null) {
            marketApi(market,clerk::authenticate,envSet("ADMIN_ORIGINS"),commerce)
            commerceApi(checkNotNull(commerce),clerk::authenticate,directory)
            pushApi(checkNotNull(push),clerk::authenticate,pushEnabled,checkNotNull(commerce)::actor)
        }
    }
    Runtime.getRuntime().addShutdownHook(Thread { directory?.close(); jobs?.close(); pushJobs?.close(); server.stop(1000, 3000); market?.close(); store?.close() })
    server.start(wait = true)
}
