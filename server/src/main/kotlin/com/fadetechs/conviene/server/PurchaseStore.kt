package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.Entitlement
import com.zaxxer.hikari.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Only hashes and subscription state are stored. Raw purchase tokens never enter SQL/logs. */
class PurchaseStore(url: String, user: String, password: String) : AutoCloseable {
    private val pool = HikariDataSource(HikariConfig().apply { jdbcUrl = url; username = user; this.password = password; maximumPoolSize = 5 })
    fun initialize() {
        pool.connection.use { connection -> connection.createStatement().use { s ->
            s.execute("CREATE TABLE IF NOT EXISTS subscriptions (token_hash TEXT PRIMARY KEY, product TEXT NOT NULL, active BOOLEAN NOT NULL, expires_at BIGINT NOT NULL, checked_at BIGINT NOT NULL, state TEXT NOT NULL)")
            s.execute("CREATE TABLE IF NOT EXISTS notification_receipts (message_id TEXT PRIMARY KEY, received_at BIGINT NOT NULL)")
        } }
    }
    suspend fun save(token: String, value: VerifiedPurchase, messageId: String? = null): Entitlement = withContext(Dispatchers.IO) {
        pool.connection.use { c ->
            c.autoCommit = false
            try {
                if (messageId != null) c.prepareStatement("INSERT INTO notification_receipts(message_id,received_at) VALUES (?,?) ON CONFLICT DO NOTHING").use { s ->
                    s.setString(1, messageId); s.setLong(2, System.currentTimeMillis()); s.executeUpdate()
                }
                c.prepareStatement("INSERT INTO subscriptions(token_hash,product,active,expires_at,checked_at,state) VALUES (?,?,?,?,?,?) ON CONFLICT(token_hash) DO UPDATE SET product=EXCLUDED.product, active=EXCLUDED.active, expires_at=EXCLUDED.expires_at, checked_at=EXCLUDED.checked_at, state=EXCLUDED.state WHERE subscriptions.checked_at <= EXCLUDED.checked_at").use { s ->
                    s.setString(1, hash(token)); s.setString(2, value.product); s.setBoolean(3, value.entitlement.active)
                    s.setLong(4, value.entitlement.expiresAt); s.setLong(5, value.entitlement.verifiedAt); s.setString(6, value.entitlement.status); s.executeUpdate()
                }
                val result = c.prepareStatement("SELECT active,expires_at,checked_at,state FROM subscriptions WHERE token_hash=?").use { s ->
                    s.setString(1, hash(token)); s.executeQuery().use { r -> check(r.next()); Entitlement(r.getBoolean(1), r.getLong(2), r.getLong(3), r.getString(4)) }
                }
                c.commit(); result
            } catch(e: Exception) { c.rollback(); throw e }
        }
    }
    override fun close() = pool.close()
    companion object { fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) } }
}
