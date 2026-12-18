package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.Entitlement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.*

class PurchaseStoreTest {
    @Test fun legacyBindingIsPermanentNotificationsPreserveItAndOlderStatesCannotRevokeNewerAccess() = runBlocking {
        val url = System.getenv("MARKET_TEST_JDBC_URL")
        assumeTrue("An isolated PostgreSQL test database is required", url != null)
        require(url!!.matches(Regex("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/conviene_test_[a-z0-9_]+")))
        PurchaseStore(url, "conviene_test", "").use { store ->
            store.initialize(); store.initialize() // Additive schema remains safe on restart.
            val token = "purchase-${UUID.randomUUID()}"
            val subject = "user_" + UUID.randomUUID().toString().replace("-", "")
            val now = System.currentTimeMillis()
            val trial = VerifiedPurchase(Entitlement(true, now + 86_400_000, now, "SUBSCRIPTION_STATE_ACTIVE"), PRODUCT, false, kind="TRIAL")
            store.save(token, trial.copy(entitlement=trial.entitlement.copy(verifiedAt=now+500)))
            assertTrue(store.accountSources(listOf(subject)).isEmpty())
            store.save(token, trial.forAccount(subject))
            assertEquals("TRIAL", store.accountSources(listOf(subject)).getValue(subject).single().kind)
            assertEquals(now+500,store.accountSources(listOf(subject)).getValue(subject).single().verifiedAt)
            val conflict = assertFailsWith<MarketFailure> { store.save(token, trial.forAccount("user_someoneelse")) }
            assertEquals("PURCHASE_ACCOUNT_CONFLICT", conflict.code)
            assertTrue(store.accountSources(listOf("user_someoneelse")).isEmpty())
            val renewal = trial.copy(entitlement = trial.entitlement.copy(verifiedAt=now+2000, expiresAt=now+172_800_000), kind="SALE")
            store.save(token, renewal, "notification-${UUID.randomUUID()}")
            store.save(token, trial.copy(entitlement=Entitlement(false,0,now+1000,"SUBSCRIPTION_STATE_EXPIRED")))
            val source = store.accountSources(listOf(subject)).getValue(subject).single()
            assertTrue(source.active); assertEquals("SALE",source.kind)
            assertEquals(now+172_800_000,source.expiresAt)
            assertEquals(now+2000,source.verifiedAt)

            val raceToken = "purchase-race-${UUID.randomUUID()}"
            val contenders = listOf("user_first${UUID.randomUUID().toString().replace("-", "")}", "user_second${UUID.randomUUID().toString().replace("-", "")}")
            val attempts = contenders.map { subject -> async { runCatching { store.save(raceToken,trial.forAccount(subject)) } } }.awaitAll()
            assertEquals(1, attempts.count { it.isSuccess })
            assertEquals("PURCHASE_ACCOUNT_CONFLICT", (attempts.single { it.isFailure }.exceptionOrNull() as MarketFailure).code)
            assertEquals(1,store.accountSources(contenders).size)
        }
    }
}
