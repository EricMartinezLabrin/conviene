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
    authenticate: (String?) -> Boolean, packageName: String) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            val status = if(cause is IllegalArgumentException || cause is kotlinx.serialization.SerializationException) HttpStatusCode.BadRequest else HttpStatusCode.ServiceUnavailable
            call.respond(status, ApiError(if(status == HttpStatusCode.BadRequest) "Invalid request" else "Verification temporarily unavailable"))
        }
    }
    val limiter = RateLimit()
    routing {
        get("/health") { call.respondText("ok") }
        post("/v1/purchases/verify") {
            if(!limiter.allow(call.request.local.remoteHost, System.currentTimeMillis())) { call.respond(HttpStatusCode.TooManyRequests, ApiError("Try later")); return@post }
            val body = call.boundedBody(16_384)
            val request = Json.decodeFromString<PurchaseRequest>(body)
            require(request.productId == PRODUCT && request.purchaseToken.length in 10..8192)
            call.respond(save(request.purchaseToken, verify(request.purchaseToken), null))
        }
        post("/v1/google/rtdn") {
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
    fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("Missing environment variable: $name")
    val packageName = "com.fadetechs.conviene"
    val store = PurchaseStore(env("JDBC_URL"), env("DB_USER"), env("DB_PASSWORD"))
    store.initialize()
    val play = GooglePlay(packageName)
    val auth = PubSubAuth(env("PUBSUB_AUDIENCE"), env("PUBSUB_SERVICE_ACCOUNT"))
    val server = embeddedServer(Netty, port = System.getenv("PORT")?.toInt() ?: 8080, host = "0.0.0.0") {
        subscriptionApi(play::verify, store::save, auth::accepts, packageName)
    }
    Runtime.getRuntime().addShutdownHook(Thread { server.stop(1000, 3000); store.close() })
    server.start(wait = true)
}
