package com.fadetechs.conviene.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.sql.SQLException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class ClerkAccount(val subject: String, val name: String, val email: String, val createdAt: Long,
    val invitationId: String? = null, val verifiedEmails: List<String> = listOf(email), val displayEmail: String = email)
internal class DirectoryProfileFailure(val field: String) : IllegalArgumentException("Invalid directory profile field")
@Serializable data class DirectorySyncStatus(val configured: Boolean, val running: Boolean = false, val lastSuccess: Long? = null, val error: String? = null)

/** Clerk directory and official invitations. Credentials, invitation URLs and provider bodies never enter logs or HTTP errors. */
class ClerkDirectory(private val secret: String, private val commerce: CommerceStore,
    private val baseUrl: String = "https://api.clerk.com/v1") : AutoCloseable {
    private val logger = org.slf4j.LoggerFactory.getLogger(ClerkDirectory::class.java)
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val executor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "clerk-directory").apply { isDaemon = true } }
    private val running = AtomicBoolean(false)
    @Volatile private var lastSuccess: Long? = null
    @Volatile private var error: String? = null
    fun status() = DirectorySyncStatus(true, running.get(), lastSuccess, error)
    fun start() { executor.scheduleWithFixedDelay({ sync() }, 0, 60, TimeUnit.SECONDS) }
    private fun request(path: String, body: JsonObject? = null): JsonElement {
        // Never log paths/queries, response bodies, exception messages or stack traces: they can contain personal data.
        val operation = if (path.startsWith("/users?")) "users" else "invitations"
        try {
            val builder = HttpRequest.newBuilder(URI(baseUrl + path)).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer $secret")
            if(body == null) builder.GET() else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            val response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) {
                logger.warn("Clerk directory request failed: operation={} httpStatus={}", operation, response.statusCode())
            }
            if(response.statusCode() == 429) throw MarketFailure(429,"CLERK_INVITATION_RATE_LIMIT")
            if(response.statusCode() in setOf(400,409,422)) throw MarketFailure(409,"CLERK_INVITATION_CONFLICT")
            if(response.statusCode() !in 200..299) throw MarketFailure(503,"CLERK_DIRECTORY_UNAVAILABLE")
            return Json.parseToJsonElement(response.body())
        } catch(e: MarketFailure) { throw e }
        catch(e: InterruptedException) {
            logger.warn("Clerk directory request interrupted: operation={}", operation)
            Thread.currentThread().interrupt(); throw MarketFailure(503,"CLERK_DIRECTORY_UNAVAILABLE")
        }
        catch(e: Exception) {
            logger.warn("Clerk directory request failed: operation={} failureType={}", operation, e.javaClass.simpleName)
            throw MarketFailure(503,"CLERK_DIRECTORY_UNAVAILABLE")
        }
    }
    private fun findInvitation(value: RegistrationInvitation): JsonObject? {
        val response = request("/invitations?email_address=${URLEncoder.encode(value.email, Charsets.UTF_8)}&limit=100")
        val page = if(response is JsonArray) response else response.jsonObject["data"]!!.jsonArray
        return page.map { it.jsonObject }.firstOrNull {
            it["email_address"]?.jsonPrimitive?.content?.equals(value.email,ignoreCase=true) == true &&
                it["public_metadata"]?.jsonObject?.get(INVITATION_METADATA_KEY)?.jsonPrimitive?.contentOrNull == value.id
        }
    }
    fun invite(principal: MarketPrincipal, input: RegistrationInvitationInput): RegistrationInvitation {
        val value = commerce.prepareInvitation(principal,input)
        if(value.status != "DRAFT") return value
        val body = buildJsonObject {
            put("email_address",value.email); put("notify",true); put("ignore_existing",false); put("expires_in_days",30)
            // This opaque reference is safe to expose. Roles, country and ownership stay exclusively in PostgreSQL.
            put("public_metadata",buildJsonObject { put(INVITATION_METADATA_KEY,value.id) })
            // No redirect_url: Clerk Hosted Pages handles the invitation ticket and complete sign-up flow.
        }
        val invitation = findInvitation(value) ?: try { request("/invitations",body).jsonObject }
            catch(e: MarketFailure) { findInvitation(value) ?: throw e }
        if(invitation["status"]?.jsonPrimitive?.contentOrNull !in setOf("pending","accepted")) throw MarketFailure(409,"CLERK_INVITATION_CONFLICT")
        val providerId = invitation["id"]!!.jsonPrimitive.content
        val expiresAt = invitation["expires_at"]?.jsonPrimitive?.longOrNull
            ?: invitation["created_at"]!!.jsonPrimitive.long + 30L * 86_400_000
        commerce.invitationSent(value.id,providerId,expiresAt)
        return value.copy(status="PENDING",expiresAt=expiresAt)
    }
    fun sync() {
        if (!running.compareAndSet(false, true)) return
        var offset = 0
        var processed = 0
        var stage = "fetch"
        try {
            do {
                stage = "fetch"
                val page = request("/users?limit=100&offset=$offset&order_by=%2Bcreated_at").jsonArray
                page.forEach {
                    stage = "parse"
                    val account = parseClerkAccount(it.jsonObject)
                    stage = "persist"
                    commerce.syncAccount(account)
                    processed++
                }
                offset += page.size
            } while (page.size == 100 && !Thread.currentThread().isInterrupted)
            if (lastSuccess == null || error != null) {
                logger.info("Clerk directory sync succeeded: processed={}", processed)
            }
            lastSuccess = System.currentTimeMillis(); error = null
        } catch (e: Exception) {
            error = "CLERK_DIRECTORY_UNAVAILABLE"
            val sqlState = (e as? SQLException)?.sqlState?.takeIf { it.matches(Regex("[A-Z0-9]{5}")) }
            logger.warn("Clerk directory sync failed: stage={} offset={} processed={} failureType={} sqlState={} profileField={}",
                stage, offset, processed, e.javaClass.simpleName, sqlState ?: "none", (e as? DirectoryProfileFailure)?.field ?: "none")
        }
        finally { running.set(false) }
    }
    override fun close() { executor.shutdownNow() }
}

internal fun parseClerkAccount(user: JsonObject): ClerkAccount {
    fun <T> field(name: String, read: () -> T): T = try { read() }
        catch (e: DirectoryProfileFailure) { throw e }
        catch (_: IllegalArgumentException) { throw DirectoryProfileFailure(name) }
        catch (_: NullPointerException) { throw DirectoryProfileFailure(name) }
    fun value(key: String) = field(key) { user[key]?.jsonPrimitive?.contentOrNull.orEmpty() }
    val subject = field("id") { value("id").also { require(it.matches(Regex("user_[A-Za-z0-9]{1,190}"))) } }
    val addresses = field("email_addresses") { user["email_addresses"]?.jsonArray.orEmpty().map { it.jsonObject } }
    // The provider explicitly permits verification=null. It does not establish a verified email.
    val verified = addresses.filter { address -> field("email_addresses.verification") {
        address["verification"]?.takeUnless { it == JsonNull }?.jsonObject
            ?.get("status")?.jsonPrimitive?.contentOrNull == "verified"
    } }
    val primaryId = value("primary_email_address_id")
    val displayEmail = field("email_addresses.primary") {
        addresses.firstOrNull { it["id"]?.jsonPrimitive?.contentOrNull == primaryId }
            ?.get("email_address")?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    val email = field("email_addresses.primary") {
        verified.firstOrNull { it["id"]?.jsonPrimitive?.contentOrNull == primaryId }
            ?.get("email_address")?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    val name = listOf(value("first_name"), value("last_name")).filter { it.isNotBlank() }.joinToString(" ")
        .ifBlank { value("username").ifBlank { displayEmail.substringBefore('@').ifBlank { "Cuenta de Conviene" } } }
    val invitationId = field("public_metadata.invitation") { (user["public_metadata"] as? JsonObject)?.get(INVITATION_METADATA_KEY)?.jsonPrimitive?.contentOrNull }
    val verifiedEmails = field("email_addresses.email_address") { verified.mapNotNull { it["email_address"]?.jsonPrimitive?.contentOrNull } }
    val createdAt = field("created_at") { user["created_at"]!!.jsonPrimitive.long }
    return ClerkAccount(subject, name.take(120), email.take(254), createdAt, invitationId, verifiedEmails, displayEmail.take(254))
}
