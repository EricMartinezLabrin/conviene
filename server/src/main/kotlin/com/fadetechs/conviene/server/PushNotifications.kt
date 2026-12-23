package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import com.google.auth.oauth2.GoogleCredentials
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.*
import java.nio.file.*
import java.time.Duration

enum class PushResult { ACCEPTED, INVALID_TOKEN, RETRY, FAILED, UNKNOWN }

internal fun pushResult(status: Int, body: String): PushResult {
    if(status in 200..299)return PushResult.ACCEPTED
    val unregistered=runCatching {
        Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("details")?.jsonArray.orEmpty()
            .any {it.jsonObject["errorCode"]?.jsonPrimitive?.content=="UNREGISTERED"}
    }.getOrDefault(false)
    return when {unregistered->PushResult.INVALID_TOKEN;status==429 || status in 500..599->PushResult.RETRY;else->PushResult.FAILED}
}

class FirebasePush(project: String, credentialsFile: String?) {
    init {require(project.matches(Regex("[a-z][a-z0-9-]{4,61}[a-z0-9]"))) {"Invalid FCM_PROJECT_ID"}}
    private val endpoint=URI("https://fcm.googleapis.com/v1/projects/$project/messages:send")
    private val credentials=(if(credentialsFile==null) GoogleCredentials.getApplicationDefault()
        else Files.newInputStream(Path.of(credentialsFile)).use {GoogleCredentials.fromStream(it)})
        .createScoped("https://www.googleapis.com/auth/firebase.messaging")
    private val client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
    internal fun send(delivery: PushDelivery): PushResult {
        val access=try {synchronized(credentials) {credentials.refreshIfExpired();credentials.accessToken.tokenValue}} catch(_:Exception) {return PushResult.RETRY}
        val payload=buildJsonObject {putJsonObject("message") {
            put("token",delivery.token)
            putJsonObject("data") {
                put("id",delivery.campaign);put("account",PurchaseStore.hash(delivery.subject));put("title",delivery.title);put("body",delivery.body)
            }
            putJsonObject("android") {put("priority","HIGH");put("ttl","86400s");put("restricted_package_name","com.fadetechs.conviene")}
        }}
        val request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(20))
            .header("Authorization","Bearer $access").header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build()
        return try {val response=client.send(request,HttpResponse.BodyHandlers.ofString());pushResult(response.statusCode(),response.body())}
        catch(e:InterruptedException) {Thread.currentThread().interrupt();PushResult.UNKNOWN}
        catch(_:Exception) {PushResult.UNKNOWN}
    }
}

internal class PushDispatcher(private val store: PushStore, private val send: (PushDelivery) -> PushResult): AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    fun start() {scope.launch {
        while(isActive) {
            try {
                val delivery=store.claim()
                if(delivery==null)delay(2000)
                else store.finish(delivery,send(delivery))
            } catch(e:CancellationException) {throw e}
            catch(_:Exception) {
                // Provider responses, device addresses and message bodies must never enter logs.
                org.slf4j.LoggerFactory.getLogger(PushDispatcher::class.java).warn("Notification delivery will resume after a temporary failure")
                delay(5000)
            }
        }
    }}
    override fun close() {scope.cancel()}
}

@Serializable data class NotificationStatus(val available: Boolean)
fun Application.pushApi(store: PushStore, authenticate: (String?) -> MarketPrincipal, enabled: Boolean, authorize: (MarketPrincipal) -> CommerceActor) {
    val limits=RateLimit()
    fun ApplicationCall.who(): MarketPrincipal {
        val principal=authenticate(request.headers[HttpHeaders.Authorization])
        if(!limits.allow(principal.subject,System.currentTimeMillis()))throw MarketFailure(429,"RATE_LIMIT")
        return principal
    }
    routing {
        put("/v1/account/push-installations/{id}") {
            val who=call.who();val body=call.marketBody<PushRegistration>();val id=call.parameters["id"]!!
            if(!enabled)throw MarketFailure(503,"PUSH_DISABLED")
            withContext(Dispatchers.IO) {store.register(who.subject,id,body)}
            call.respond(PushRegistered())
        }
        delete("/v1/account/push-installations/{id}") {
            val who=call.who();val id=call.parameters["id"]!!
            withContext(Dispatchers.IO) {store.unregister(who.subject,id)}
            call.respond(PushRegistered(false))
        }
        get("/v1/admin/notifications/status") {
            withContext(Dispatchers.IO) {authorize(call.who())}
            call.respond(NotificationStatus(enabled))
        }
        post("/v1/admin/notifications/preview") {
            val who=call.who();val body=call.marketBody<NotificationAudience>()
            call.respond(withContext(Dispatchers.IO) {store.preview(who,body)})
        }
        get("/v1/admin/notifications") {
            val who=call.who()
            call.respond(withContext(Dispatchers.IO) {store.jobs(who)})
        }
        post("/v1/admin/notifications") {
            val who=call.who();val body=call.marketBody<NotificationDraft>()
            // Authorization is enforced even while sending is disabled.
            withContext(Dispatchers.IO) {authorize(who)}
            if(!enabled)throw MarketFailure(503,"PUSH_DISABLED")
            call.respond(HttpStatusCode.Accepted,withContext(Dispatchers.IO) {store.enqueue(who,body)})
        }
    }
}
