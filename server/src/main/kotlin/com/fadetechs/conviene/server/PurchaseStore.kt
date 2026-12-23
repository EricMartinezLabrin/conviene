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
            s.execute("ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS account_hash TEXT, ADD COLUMN IF NOT EXISTS access_kind TEXT NOT NULL DEFAULT 'UNKNOWN', ADD COLUMN IF NOT EXISTS promotion BOOLEAN NOT NULL DEFAULT FALSE, ADD COLUMN IF NOT EXISTS test_purchase BOOLEAN NOT NULL DEFAULT FALSE")
            s.execute("CREATE INDEX IF NOT EXISTS subscriptions_account_hash ON subscriptions(account_hash)")
            s.execute("ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS ever_active BOOLEAN NOT NULL DEFAULT FALSE")
            s.execute("UPDATE subscriptions SET ever_active=TRUE WHERE NOT ever_active AND (active OR state IN ('SUBSCRIPTION_STATE_EXPIRED','SUBSCRIPTION_STATE_CANCELED','SUBSCRIPTION_STATE_IN_GRACE_PERIOD','SUBSCRIPTION_STATE_ON_HOLD','SUBSCRIPTION_STATE_PAUSED'))")
        } }
    }
    suspend fun save(token: String, value: VerifiedPurchase, messageId: String? = null): Entitlement = withContext(Dispatchers.IO) {
        pool.connection.use { c ->
            c.autoCommit = false
            try {
                // The token is a purchase credential. First authenticated restoration may bind legacy tokens;
                // subsequent requests and notifications must never move that purchase to another account.
                c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,53))").use { s -> s.setString(1, hash(token)); s.execute() }
                val owner = c.prepareStatement("SELECT account_hash FROM subscriptions WHERE token_hash=?").use { s ->
                    s.setString(1, hash(token)); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null }
                }
                if (owner != null && value.accountHash != null && owner != value.accountHash) throw MarketFailure(409, "PURCHASE_ACCOUNT_CONFLICT")
                // Ownership is independent of snapshot ordering: a newer RTDN may arrive before restoration finishes.
                if (value.accountHash != null) c.prepareStatement("UPDATE subscriptions SET account_hash=? WHERE token_hash=? AND account_hash IS NULL").use { s ->
                    s.setString(1,value.accountHash); s.setString(2,hash(token)); s.executeUpdate()
                }
                if (messageId != null) c.prepareStatement("INSERT INTO notification_receipts(message_id,received_at) VALUES (?,?) ON CONFLICT DO NOTHING").use { s ->
                    s.setString(1, messageId); s.setLong(2, System.currentTimeMillis()); s.executeUpdate()
                }
                c.prepareStatement("INSERT INTO subscriptions(token_hash,product,active,expires_at,checked_at,state,account_hash,access_kind,promotion,test_purchase) VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT(token_hash) DO UPDATE SET product=EXCLUDED.product, active=EXCLUDED.active, expires_at=EXCLUDED.expires_at, checked_at=EXCLUDED.checked_at, state=EXCLUDED.state, account_hash=COALESCE(subscriptions.account_hash,EXCLUDED.account_hash),access_kind=EXCLUDED.access_kind,promotion=EXCLUDED.promotion,test_purchase=EXCLUDED.test_purchase WHERE subscriptions.checked_at <= EXCLUDED.checked_at").use { s ->
                    s.setString(1, hash(token)); s.setString(2, value.product); s.setBoolean(3, value.entitlement.active)
                    s.setLong(4, value.entitlement.expiresAt); s.setLong(5, value.entitlement.verifiedAt); s.setString(6, value.entitlement.status)
                    s.setString(7, value.accountHash); s.setString(8, value.kind); s.setBoolean(9, value.promotion); s.setBoolean(10, value.testPurchase); s.executeUpdate()
                }
                val result = c.prepareStatement("SELECT active,expires_at,checked_at,state FROM subscriptions WHERE token_hash=?").use { s ->
                    s.setString(1, hash(token)); s.executeQuery().use { r -> check(r.next()); Entitlement(r.getBoolean(1), r.getLong(2), r.getLong(3), r.getString(4)) }
                }
                if(value.entitlement.active || result.active || value.entitlement.status in setOf("SUBSCRIPTION_STATE_EXPIRED","SUBSCRIPTION_STATE_CANCELED","SUBSCRIPTION_STATE_IN_GRACE_PERIOD","SUBSCRIPTION_STATE_ON_HOLD","SUBSCRIPTION_STATE_PAUSED")) c.prepareStatement("UPDATE subscriptions SET ever_active=TRUE WHERE token_hash=?").use { s ->
                    s.setString(1,hash(token)); s.executeUpdate()
                }
                c.commit(); result
            } catch(e: Exception) { c.rollback(); throw e }
        }
    }
    internal fun hasEverPremium(subject: String): Boolean = pool.connection.use { c ->
        c.prepareStatement("SELECT EXISTS(SELECT 1 FROM subscriptions WHERE account_hash=? AND product=? AND ever_active)").use { s ->
            s.setString(1,hash(subject)); s.setString(2,PRODUCT)
            s.executeQuery().use { r -> r.next(); r.getBoolean(1) }
        }
    }
    internal fun accountSources(subjects: List<String>): Map<String, List<AccessSource>> {
        if (subjects.isEmpty()) return emptyMap()
        val byHash = subjects.associateBy(::hash)
        return pool.connection.use { c ->
            c.prepareStatement("SELECT account_hash,active,expires_at,checked_at,access_kind,promotion,test_purchase FROM subscriptions WHERE product=? AND account_hash=ANY(?)").use { s ->
                s.setString(1, PRODUCT); s.setArray(2, c.createArrayOf("text", byHash.keys.toTypedArray()))
                s.executeQuery().use { r ->
                    val result = mutableMapOf<String, MutableList<AccessSource>>()
                    while (r.next()) {
                        val subject = byHash.getValue(r.getString(1))
                        result.getOrPut(subject) { mutableListOf() }.add(AccessSource("GOOGLE_PLAY", r.getString(5), r.getBoolean(2) && r.getLong(3) > System.currentTimeMillis(),
                            0, r.getLong(3), r.getLong(4), r.getBoolean(6), r.getBoolean(7)))
                    }
                    result
                }
            }
        }
    }
    override fun close() = pool.close()
    companion object { fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) } }
}
