package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.After
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.*
import io.ktor.server.testing.*
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*

class PushStoreTest {
    private lateinit var market: MarketStore
    private lateinit var commerce: CommerceStore
    private lateinit var push: PushStore
    private val root=MarketPrincipal("user_pushroot","admin")
    private val leader=MarketPrincipal("user_pushleader","driver")
    private val seller=MarketPrincipal("user_pushseller","driver")
    private val other=MarketPrincipal("user_pushother","driver")
    private lateinit var own: Customer
    private lateinit var foreign: Customer
    private lateinit var device: String
    private val token="fixture-device-token-"+UUID.randomUUID()
    private fun id()=UUID.randomUUID().toString()
    @Before fun prepare() {
        val url=System.getenv("MARKET_TEST_JDBC_URL")
        assumeTrue("An isolated PostgreSQL test database is required",url!=null)
        require(url!!.matches(Regex("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/conviene_test_[a-z0-9_]+")))
        java.sql.DriverManager.getConnection(url,"conviene_test","").use {c->c.createStatement().use {it.execute("DROP SCHEMA IF EXISTS market CASCADE")}}
        market=MarketStore(url,"conviene_test","",ContributorIds("push-tests-isolated-01234567890123456789"));market.initialize()
        commerce=CommerceStore(market,setOf(root.subject));push=PushStore(market,commerce)
        commerce.saveStaff(root,StaffMember(leader.subject,"Líder","LEADER",Country.MX,root.subject))
        commerce.saveStaff(leader,StaffMember(seller.subject,"Vendedor","SELLER",Country.MX,leader.subject))
        commerce.saveStaff(root,StaffMember(other.subject,"Otro","LEADER",Country.CL,root.subject))
        own=commerce.saveCustomer(seller,CustomerInput(id(),"user_pushclient","Cliente",Country.MX,"own@example.test"))
        foreign=commerce.saveCustomer(other,CustomerInput(id(),"user_pushforeign"+id().replace("-",""),"Otro cliente",Country.CL,"foreign@example.test"))
        device=id();push.register(own.subject,device,PushRegistration(token))
        push.register(foreign.subject,id(),PushRegistration("foreign-device-token-"+id()))
    }
    @After fun close() {if(::market.isInitialized)market.close()}
    private fun draft(email: String?=null)=NotificationDraft(id(),"Novedades","Tu cuenta está lista",email)
    @Test fun operatorsCanOnlyPreviewAndSendWithinTheirCurrentScope() {
        assertEquals(1,push.preview(seller,NotificationAudience()).accounts)
        assertEquals(0,push.preview(seller,NotificationAudience("foreign@example.test")).devices)
        assertEquals(2,push.preview(root,NotificationAudience()).accounts)
        assertEquals(1,push.preview(leader,NotificationAudience()).accounts)
        assertFailsWith<MarketFailure> {push.preview(MarketPrincipal(own.subject,"driver"),NotificationAudience())}
        assertFailsWith<MarketFailure> {push.enqueue(seller,draft("foreign@example.test"))}
        val job=push.enqueue(seller,draft())
        assertEquals(1,job.total)
        val delivery=push.claim()!!
        assertEquals(own.subject,delivery.subject)
        push.finish(delivery,PushResult.ACCEPTED)
        assertEquals(1,push.jobs(seller).single().sent)
        assertTrue(push.jobs(other).isEmpty())
    }
    @Test fun repeatedSubmissionDoesNotSendAgainAndChangedContentIsRejected() {
        val input=draft("own@example.test")
        val first=push.enqueue(seller,input)
        assertEquals(first,push.enqueue(seller,input))
        val delivery=push.claim()!!;push.finish(delivery,PushResult.ACCEPTED)
        assertEquals(1,push.enqueue(seller,input).sent)
        assertNull(push.claim())
        assertEquals("PUSH_REQUEST_CONFLICT",assertFailsWith<MarketFailure> {push.enqueue(seller,input.copy(body="Otro mensaje"))}.code)
    }
    @Test fun switchingAccountsOrRotatingTokenInvalidatesQueuedMessages() {
        push.enqueue(seller,draft("own@example.test"))
        push.register(foreign.subject,device,PushRegistration(token))
        push.unregister(own.subject,device)
        assertEquals(2,push.preview(other,NotificationAudience()).devices)
        assertNull(push.claim())
        assertEquals(1,push.jobs(seller).single().skipped)
    }
    @Test fun disablingSenderAfterEnqueueStopsDelivery() {
        push.enqueue(seller,draft())
        commerce.saveStaff(leader,StaffMember(seller.subject,"Vendedor","SELLER",Country.MX,leader.subject,false))
        assertNull(push.claim())
        assertFailsWith<MarketFailure> {push.jobs(seller)}
    }
    @Test fun retryUsesSameMessageAndInvalidTokenIsRemoved() {
        push.enqueue(seller,draft())
        val first=push.claim()!!;push.finish(first,PushResult.RETRY)
        assertNull(push.claim())
        market.transaction {c->c.createStatement().use {it.execute("UPDATE market.push_deliveries SET next_attempt=0 WHERE state='QUEUED'")}}
        val second=push.claim()!!;assertEquals(first.campaign,second.campaign);assertEquals(2,second.attempts)
        push.finish(second,PushResult.INVALID_TOKEN)
        assertEquals(1,push.jobs(seller).single().failed)
        assertEquals(0,push.preview(seller,NotificationAudience()).devices)
    }
    @Test fun processCrashAfterClaimIsReportedAsUncertainWithoutAutomaticDuplicate() {
        push.enqueue(seller,draft());assertNotNull(push.claim())
        market.transaction {c->c.createStatement().use {it.execute("UPDATE market.push_deliveries SET updated_at=0 WHERE state='SENDING'")}}
        assertNull(push.claim())
        assertEquals(1,push.jobs(seller).single().unknown)
    }
    @Test fun httpRoutesRequireAuthenticationAndCommercialScopeEvenWhenDisabled() = testApplication {
        application {
            subscriptionApi({error("No purchases")},{_,_,_->error("No purchases")},{false},"com.fadetechs.conviene",false)
            pushApi(push,{ header ->when(header) {
                "Bearer seller"->seller
                "Bearer driver"->MarketPrincipal(own.subject,"driver")
                "Bearer root"->root
                else->throw MarketFailure(401,"UNAUTHORIZED")
            }},false,commerce::actor)
        }
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/admin/notifications").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/notifications") {header(HttpHeaders.Authorization,"Bearer driver")}.status)
        val body="""{"id":"${id()}","title":"Aviso","body":"Mensaje"}"""
        assertEquals(HttpStatusCode.Forbidden,client.post("/v1/admin/notifications") {header(HttpHeaders.Authorization,"Bearer driver");contentType(ContentType.Application.Json);setBody(body)}.status)
        assertEquals(HttpStatusCode.ServiceUnavailable,client.post("/v1/admin/notifications") {header(HttpHeaders.Authorization,"Bearer root");contentType(ContentType.Application.Json);setBody(body)}.status)
        val preview=client.post("/v1/admin/notifications/preview") {header(HttpHeaders.Authorization,"Bearer seller");contentType(ContentType.Application.Json);setBody("""{"email":"foreign@example.test"}""")}
        assertEquals(HttpStatusCode.OK,preview.status)
        assertTrue(preview.bodyAsText().contains("\"devices\":0"))
        assertTrue(push.jobs(root).isEmpty())
    }
    @Test fun manualAndExpiredPlayHistoryRemainPremiumHistory() = runBlocking {
        assertFalse(commerce.premiumHistory(own.subject).everPremium)
        commerce.recordSale(seller,SaleInput(id(),own.id,"100","MXN","CASH",90))
        assertTrue(commerce.premiumHistory(own.subject).everPremium)
        val url=System.getenv("MARKET_TEST_JDBC_URL")!!
        PurchaseStore(url,"conviene_test","").use {purchases->
            purchases.initialize()
            assertFalse(purchases.hasEverPremium(foreign.subject))
            val now=System.currentTimeMillis()
            val value=VerifiedPurchase(Entitlement(false,now-1,now,"SUBSCRIPTION_STATE_EXPIRED"),PRODUCT,false).forAccount(foreign.subject)
            purchases.save("expired-purchase-"+id(),value)
            assertTrue(purchases.hasEverPremium(foreign.subject))
            assertTrue(CommerceStore(market,setOf(root.subject),purchases).premiumHistory(foreign.subject).everPremium)
        }
    }
}
