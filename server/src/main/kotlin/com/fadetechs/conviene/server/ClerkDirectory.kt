package com.fadetechs.conviene.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class ClerkAccount(val subject: String, val name: String, val email: String, val createdAt: Long)
@Serializable data class DirectorySyncStatus(val configured: Boolean, val running: Boolean = false, val lastSuccess: Long? = null, val error: String? = null)

/** Read-only Clerk access. Credentials and provider response bodies never enter logs or HTTP errors. */
class ClerkDirectory(private val secret: String, private val commerce: CommerceStore) : AutoCloseable {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val executor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "clerk-directory").apply { isDaemon = true } }
    private val running = AtomicBoolean(false)
    @Volatile private var lastSuccess: Long? = null
    @Volatile private var error: String? = null
    fun status() = DirectorySyncStatus(true, running.get(), lastSuccess, error)
    fun start() { executor.scheduleWithFixedDelay({ sync() }, 0, 60, TimeUnit.SECONDS) }
    fun sync() {
        if (!running.compareAndSet(false, true)) return
        try {
            var offset = 0
            do {
                val request = HttpRequest.newBuilder(URI("https://api.clerk.com/v1/users?limit=100&offset=$offset&order_by=%2Bcreated_at"))
                    .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer $secret").GET().build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() != 200) throw MarketFailure(503, "CLERK_DIRECTORY_UNAVAILABLE")
                val page = Json.parseToJsonElement(response.body()).jsonArray
                page.forEach { commerce.syncAccount(parseClerkAccount(it.jsonObject)) }
                offset += page.size
            } while (page.size == 100 && !Thread.currentThread().isInterrupted)
            lastSuccess = System.currentTimeMillis(); error = null
        } catch (_: Exception) { error = "CLERK_DIRECTORY_UNAVAILABLE" }
        finally { running.set(false) }
    }
    override fun close() { executor.shutdownNow() }
}

internal fun parseClerkAccount(user: JsonObject): ClerkAccount {
    fun value(key: String) = user[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    val subject = value("id")
    require(subject.matches(Regex("user_[A-Za-z0-9]{1,190}")))
    val email = user["email_addresses"]?.jsonArray.orEmpty().map { it.jsonObject }
        .firstOrNull { it["id"]?.jsonPrimitive?.contentOrNull == value("primary_email_address_id") &&
            it["verification"]?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull == "verified" }
        ?.get("email_address")?.jsonPrimitive?.contentOrNull.orEmpty()
    val name = listOf(value("first_name"), value("last_name")).filter { it.isNotBlank() }.joinToString(" ")
        .ifBlank { value("username").ifBlank { email.substringBefore('@').ifBlank { "Cuenta de Conviene" } } }
    return ClerkAccount(subject, name.take(120), email.take(254), user["created_at"]!!.jsonPrimitive.long)
}
