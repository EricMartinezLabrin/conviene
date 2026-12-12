package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.*
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.AfterClass
import io.ktor.server.testing.*
import io.ktor.client.request.*
import io.ktor.http.*
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.*

class CommerceStoreTest {
    companion object {
        private lateinit var market: MarketStore
        private lateinit var commerce: CommerceStore
        private val root = MarketPrincipal("user_super", "admin")
        private val mx = MarketPrincipal("user_mxleader", "driver")
        private val other = MarketPrincipal("user_otherleader", "driver")
        private val seller = MarketPrincipal("user_seller", "driver")
        private val direct = MarketPrincipal("user_direct", "driver")
        @JvmStatic @BeforeClass fun setup() {
            val url = System.getenv("MARKET_TEST_JDBC_URL")
            assumeTrue("An isolated PostgreSQL test database is required", url != null)
            require(url!!.matches(Regex("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/conviene_test_[a-z0-9_]+")))
            java.sql.DriverManager.getConnection(url,"conviene_test","").use { c -> c.createStatement().use { it.execute("DROP SCHEMA IF EXISTS market CASCADE") } }
            market = MarketStore(url,"conviene_test","",ContributorIds("isolated-commerce-tests-01234567890123456789")); market.initialize()
            commerce = CommerceStore(market,setOf(root.subject))
            commerce.saveStaff(root,StaffMember(mx.subject,"Líder MX","LEADER",Country.MX,root.subject))
            commerce.saveStaff(root,StaffMember(other.subject,"Otro líder MX","LEADER",Country.MX,root.subject))
            commerce.saveStaff(mx,StaffMember(seller.subject,"Vendedor","SELLER",Country.MX,mx.subject))
            commerce.saveStaff(root,StaffMember(direct.subject,"Directo","SELLER",Country.MX,root.subject))
        }
        @JvmStatic @AfterClass fun close() { if (::market.isInitialized) market.close() }
    }
    private fun customer(who: MarketPrincipal, country: Country = Country.MX, subject: String = "user_" + UUID.randomUUID().toString().replace("-","")) =
        commerce.saveCustomer(who,CustomerInput(UUID.randomUUID().toString(),subject,"Cliente de prueba",country))
    private fun input(customer: Customer, amount: String="100", method: String="CASH", days: Int=30) = SaleInput(UUID.randomUUID().toString(),customer.id,amount,customer.country.currency,method,days)
    private fun report(who: MarketPrincipal) = commerce.report(who,System.currentTimeMillis()-86_400_000L,System.currentTimeMillis()+10000,null,null)
    private fun inviteInput(kind: String = "CUSTOMER", country: Country = Country.MX) = RegistrationInvitationInput(
        UUID.randomUUID().toString(), "invite-${UUID.randomUUID()}@example.test", "Persona invitada", country, kind
    )
    @Test fun invitationRequiresTrustedReferenceAndVerifiedEmailThenBindsOnlyOnceWithoutFreeDays() {
        val input = inviteInput(); commerce.prepareInvitation(seller,input)
        val account = ClerkAccount("user_"+UUID.randomUUID().toString().replace("-",""),"Registro",input.email,123,input.id)
        commerce.syncAccount(account.copy(invitationId=null))
        commerce.syncAccount(account.copy(verifiedEmails=emptyList()))
        commerce.syncAccount(account.copy(email="wrong@example.test",verifiedEmails=listOf("wrong@example.test")))
        assertTrue(commerce.customers(seller,account.subject).isEmpty())
        // A lost send response can leave DRAFT even though Clerk delivered the email.
        commerce.syncAccount(account)
        val client = commerce.customers(seller,account.subject).single()
        assertEquals(seller.subject,client.seller); assertEquals(Country.MX,client.country)
        assertEquals("ACCEPTED",commerce.invitations(seller).single {it.id==input.id}.status)
        commerce.syncAccount(account)
        assertEquals(1,commerce.customers(seller,account.subject).size)
        assertFalse(commerce.entitlement(account.subject).active)
        commerce.recordSale(seller,this.input(client,"0","GIFT",30))
        assertTrue(commerce.entitlement(account.subject).active)
    }
    @Test fun invitationScopeIdempotencyAndPendingEmailCannotBeStolenByAnotherTeam() {
        val input=inviteInput(); val first=commerce.prepareInvitation(mx,input)
        assertEquals(first,commerce.prepareInvitation(mx,input.copy(email=input.email.uppercase())))
        assertEquals("INVITATION_REQUEST_CONFLICT",assertFailsWith<MarketFailure> {commerce.prepareInvitation(mx,input.copy(name="Otro"))}.code)
        assertEquals("INVITATION_ALREADY_PENDING",assertFailsWith<MarketFailure> {commerce.prepareInvitation(other,input.copy(id=UUID.randomUUID().toString()))}.code)
        assertFalse(commerce.invitations(other).any {it.id==input.id})
        assertFailsWith<MarketFailure> {commerce.invitationInput(other,input.id)}
        assertFailsWith<MarketFailure> {commerce.prepareInvitation(seller,inviteInput("LEADER"))}
        assertFailsWith<MarketFailure> {commerce.prepareInvitation(mx,inviteInput("SELLER",Country.CL))}
        assertFailsWith<MarketFailure> {commerce.prepareInvitation(MarketPrincipal("user_ordinary","driver"),inviteInput())}
    }
    @Test fun staffInvitationsAssignCurrentPermittedHierarchyAndDisabledSendersAreBlocked() {
        val leaderInput=inviteInput("LEADER")
        commerce.prepareInvitation(root,leaderInput)
        val leaderSubject="user_"+UUID.randomUUID().toString().replace("-","")
        commerce.syncAccount(ClerkAccount(leaderSubject,"Líder nuevo",leaderInput.email,123,leaderInput.id))
        val leader=MarketPrincipal(leaderSubject,"driver")
        assertEquals("LEADER",commerce.actor(leader).role)
        val staffInput=inviteInput("SELLER"); commerce.prepareInvitation(leader,staffInput)
        val staffSubject="user_"+UUID.randomUUID().toString().replace("-","")
        commerce.syncAccount(ClerkAccount(staffSubject,"Vendedor nuevo",staffInput.email,123,staffInput.id))
        assertEquals(leaderSubject,commerce.actor(MarketPrincipal(staffSubject,"driver")).parent)
        val pending=inviteInput(); commerce.prepareInvitation(leader,pending)
        commerce.saveStaff(root,StaffMember(leaderSubject,leaderInput.name,"LEADER",Country.MX,root.subject,false))
        val blockedSubject="user_"+UUID.randomUUID().toString().replace("-","")
        commerce.syncAccount(ClerkAccount(blockedSubject,"No asignar",pending.email,123,pending.id))
        assertTrue(commerce.customers(root,blockedSubject).isEmpty())
        assertEquals("BLOCKED",commerce.invitations(root).single {it.id==pending.id}.status)
    }
    @Test fun officialInvitationSendsEmailAndRecoversLostResponseWithoutDuplicateDelivery() {
        val input=inviteInput(); val posts=AtomicInteger(); var remote: JsonObject?=null
        val provider=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        provider.createContext("/v1/invitations") { exchange ->
            assertEquals("Bearer test-secret",exchange.requestHeaders.getFirst("Authorization"))
            val body: String; val status: Int
            if(exchange.requestMethod=="POST") {
                posts.incrementAndGet()
                val sent=Json.parseToJsonElement(exchange.requestBody.bufferedReader().readText()).jsonObject
                assertEquals(true,sent["notify"]!!.jsonPrimitive.boolean)
                assertEquals(false,sent["ignore_existing"]!!.jsonPrimitive.boolean)
                assertNull(sent["redirect_url"])
                assertEquals(setOf(INVITATION_METADATA_KEY),sent["public_metadata"]!!.jsonObject.keys)
                remote=buildJsonObject {
                    put("id","inv_test"); put("email_address",input.email); put("status","pending")
                    put("created_at",System.currentTimeMillis()); put("expires_at",System.currentTimeMillis()+30L*86_400_000)
                    put("public_metadata",sent["public_metadata"]!!)
                }
                // Clerk committed, but the transport failed before the caller could see success.
                status=503; body="{}"
            } else { status=200; body=JsonArray(listOfNotNull(remote)).toString() }
            val bytes=body.toByteArray(); exchange.sendResponseHeaders(status,bytes.size.toLong()); exchange.responseBody.use {it.write(bytes)}
        }
        provider.start()
        try {
            ClerkDirectory("test-secret",commerce,"http://127.0.0.1:${provider.address.port}/v1").use { directory ->
                val value=directory.invite(root,input)
                assertEquals("PENDING",value.status)
                assertEquals("PENDING",directory.invite(root,input).status)
                assertEquals(1,posts.get())
                assertFalse(commerce.entitlement("user_nonexistent").active)
            }
        } finally {provider.stop(0)}
    }
    @Test fun customerSearchMatchesPartialEmailIgnoringCaseAndPreservesScope() {
        val email = "Ana_Email+${UUID.randomUUID()}@example.test"
        val client = commerce.saveCustomer(seller,CustomerInput(UUID.randomUUID().toString(),"user_"+UUID.randomUUID().toString().replace("-",""),"Nombre exclusivo",Country.MX,email))
        for (query in listOf(email, "  ${email.uppercase()}  ", email.substringBefore('@'), "nombre exclusivo", client.subject)) {
            assertTrue(commerce.customers(root,query).any {it.id==client.id})
            assertTrue(commerce.customers(mx,query).any {it.id==client.id})
            assertTrue(commerce.customers(seller,query).any {it.id==client.id})
            assertTrue(commerce.customers(other,query).any {it.id==client.id}) // Country leaders can view MX clients.
            assertFalse(commerce.customers(direct,query).any {it.id==client.id})
        }
        assertTrue(commerce.customers(seller,"%").isEmpty())
        assertFalse(commerce.customers(seller,client.subject.dropLast(1)).any {it.id==client.id})
    }
    @Test fun scopesProtectSalesAndCustomersEvenAcrossCountriesAndSameCountryLeaders() {
        val superClient=customer(root); val crossBorder=customer(mx,Country.CL); val own=customer(seller); val rival=customer(other); val directClient=customer(direct)
        val superSale=commerce.recordSale(root,input(superClient))
        val crossSale=commerce.recordSale(mx,input(crossBorder,"200"))
        val ownSale=commerce.recordSale(seller,input(own,"300","CARD"))
        val rivalSale=commerce.recordSale(other,input(rival,"400"))
        val directSale=commerce.recordSale(direct,input(directClient,"500"))
        val leaderIds=report(mx).sales.map {it.id}
        assertTrue(crossSale.id in leaderIds && ownSale.id in leaderIds)
        assertTrue(superSale.id !in leaderIds && rivalSale.id !in leaderIds && directSale.id !in leaderIds)
        assertEquals(listOf(ownSale.id),report(seller).sales.filter { it.id in listOf(superSale.id,crossSale.id,ownSale.id,rivalSale.id,directSale.id) }.map {it.id})
        assertTrue(report(direct).sales.any {it.id==superSale.id})
        assertFalse(report(direct).sales.any {it.id==ownSale.id || it.id==rivalSale.id})
        assertTrue(commerce.customers(direct,superClient.subject).any {it.id==superClient.id})
        assertTrue(commerce.customers(mx,superClient.subject).any { it.id==superClient.id })
        assertTrue(commerce.customerAccess(direct,superClient.id).active)
        assertTrue(commerce.customerAccess(mx,superClient.id).active)
        assertFailsWith<MarketFailure> {commerce.auditPage(mx,Long.MAX_VALUE)}
        assertFailsWith<MarketFailure> {commerce.recordSale(mx,input(superClient))}
        assertFailsWith<MarketFailure> {commerce.void(direct,superSale.id,"No tengo permiso para anular esto")}
        assertTrue(report(root).sales.any {it.id==rivalSale.id})
    }
    @Test fun giftsExtendOnceAndVoidingDoesNotRemoveIndependentAccess() {
        val client=customer(root)
        val paid=commerce.recordSale(root,input(client,"200",days=10))
        val giftInput=input(client,"0","GIFT",5)
        val gift=commerce.recordSale(root,giftInput)
        assertEquals(paid.expiresAt,gift.startsAt)
        assertEquals(5*86_400_000L,gift.expiresAt-paid.expiresAt)
        assertEquals(gift,commerce.recordSale(root,giftInput))
        assertEquals(gift.expiresAt,commerce.entitlement(client.subject).expiresAt)
        assertFalse(commerce.entitlement("user_unrelated").active)
        commerce.void(root,gift.id,"Regalo registrado por error")
        assertEquals(paid.expiresAt,commerce.entitlement(client.subject).expiresAt)
        assertFailsWith<IllegalArgumentException>{commerce.recordSale(root,input(client,"1","GIFT"))}
        assertFailsWith<IllegalArgumentException>{commerce.recordSale(root,input(client,"0","CASH"))}
        assertFailsWith<MarketFailure>{commerce.recordSale(root,giftInput.copy(days=20))}
        commerce.void(root,paid.id,"Venta anulada sin devolución automática")
        assertFalse(commerce.entitlement(client.subject).active)
    }
    @Test fun registeredAccountsWaitForCountryAndKeepConfirmedCountryWhenClerkUpdates() {
        val account="user_"+UUID.randomUUID().toString().replace("-","")
        commerce.syncAccount(ClerkAccount(account,"Registro nuevo","new@example.test",123))
        assertNull(commerce.registeredAccounts(root,account).items.single().country)
        assertTrue(commerce.registeredAccounts(seller,account).items.isEmpty())
        assertFailsWith<MarketFailure> {commerce.assignAccount(root,account,seller.subject)}
        commerce.confirmCountry(MarketPrincipal(account,"driver"),Country.MX)
        commerce.syncAccount(ClerkAccount(account,"Nombre actualizado","updated@example.test",123))
        val visible=commerce.registeredAccounts(seller,account).items.single()
        assertEquals(Country.MX,visible.country);assertEquals("Nombre actualizado",visible.name)
        assertTrue(commerce.registeredAccounts(other,account).items.isNotEmpty())
        val chile=MarketPrincipal("user_chiledirectory","driver")
        commerce.saveStaff(root,StaffMember(chile.subject,"Chile","LEADER",Country.CL,root.subject))
        assertTrue(commerce.registeredAccounts(chile,account).items.isEmpty())
        assertFailsWith<MarketFailure> {commerce.assignAccount(chile,account,chile.subject)}
        assertFailsWith<MarketFailure> {commerce.assignAccount(seller,account,direct.subject)}
        assertFailsWith<MarketFailure> {commerce.assignAccount(mx,account,direct.subject)}
        val assigned=commerce.assignAccount(mx,account,seller.subject)
        assertEquals(assigned,commerce.assignAccount(mx,account,seller.subject))
        assertTrue(commerce.registeredAccounts(root,account).items.isEmpty())
        assertTrue(commerce.customers(seller,account).any {it.id==assigned.id})
        assertFalse(commerce.entitlement(account).active)
        assertFailsWith<MarketFailure> {commerce.assignAccount(root,account,direct.subject)}
        assertFailsWith<MarketFailure> {customer(direct,subject=account)}
    }
    @Test fun competingSellersCannotClaimTheSameRegistration() {
        val account="user_"+UUID.randomUUID().toString().replace("-","")
        commerce.syncAccount(ClerkAccount(account,"Concurrente","",123))
        commerce.confirmCountry(MarketPrincipal(account,"driver"),Country.MX)
        val executor=Executors.newFixedThreadPool(2)
        try {
            val results=listOf(seller,direct).map { who -> executor.submit<Boolean> {
                try { commerce.assignAccount(who,account,who.subject);true }
                catch(e:MarketFailure) { assertEquals("ACCOUNT_ALREADY_ASSIGNED",e.code);false }
            } }.map { it.get() }
            assertEquals(1,results.count {it})
            assertEquals(1,commerce.customers(root,account).size)
        } finally {executor.shutdownNow()}
    }
    @Test fun registrationPaginationHandlesEqualTimestampsWithoutSkippingAccounts() {
        val prefix=UUID.randomUUID().toString().replace("-","")
        repeat(103) { commerce.syncAccount(ClerkAccount("user_${prefix}$it","Pagination $prefix","",123)) }
        val first=commerce.registeredAccounts(root,prefix)
        assertEquals(100,first.items.size);assertNotNull(first.nextBefore)
        val second=commerce.registeredAccounts(root,prefix,first.nextBefore)
        assertEquals(3,second.items.size)
        assertEquals(103,(first.items+second.items).map {it.subject}.distinct().size)
        assertFailsWith<IllegalArgumentException> {commerce.registeredAccounts(root,"","invalid")}
    }
    @Test fun hierarchyAndAnalyticsCannotBeEscalated() {
        val filter=AnalyticsFilter(Country.MX,Platform.UBER,MarketMetric.OFFER_PER_KM,0,1000)
        commerce.limitAnalytics(mx,filter)
        assertFailsWith<MarketFailure>{commerce.limitAnalytics(mx,filter.copy(country=Country.CL))}
        assertFailsWith<MarketFailure>{commerce.limitAnalytics(seller,filter)}
        commerce.limitAnalytics(root,filter.copy(country=Country.CL))
        assertFailsWith<MarketFailure>{commerce.saveStaff(seller,StaffMember("user_hacker","Hacker","LEADER",Country.MX,root.subject))}
        assertFailsWith<MarketFailure>{commerce.saveStaff(mx,StaffMember("user_hacker","Hacker","SELLER",Country.MX,other.subject))}
        assertFailsWith<MarketFailure>{commerce.saveStaff(root,StaffMember(seller.subject,"Mover","SELLER",Country.MX,root.subject))}
        val disabled=commerce.saveStaff(mx,StaffMember("user_disabled","Desactivado","SELLER",Country.MX,mx.subject, false))
        assertFailsWith<MarketFailure>{commerce.actor(MarketPrincipal(disabled.subject,"driver"))}
        assertFailsWith<MarketFailure>{commerce.actor(MarketPrincipal("user_driver","driver"))}
    }
    @Test fun currencyAndPaymentFiltersUseScopedFullReportTotals() {
        val who=MarketPrincipal("user_filterleader","driver")
        commerce.saveStaff(root,StaffMember(who.subject,"Filtros","LEADER",Country.MX,root.subject))
        commerce.recordSale(who,input(customer(who),"50","CASH"))
        commerce.recordSale(who,input(customer(who,Country.CL),"9000","TRANSFER"))
        commerce.recordSale(who,input(customer(who),"0","GIFT",2))
        val totals=report(who).totals.associateBy {it.currency}
        assertEquals("50.00",totals["MXN"]!!.received); assertEquals(1L,totals["MXN"]!!.gifts)
        assertEquals("9000.00",totals["CLP"]!!.received)
        val filtered=commerce.report(who,System.currentTimeMillis()-86_400_000L,System.currentTimeMillis()+10000,Country.CL,"TRANSFER")
        assertEquals(1,filtered.sales.size);assertEquals(1,filtered.totals.size)
    }
    @Test fun concurrentExtensionsAreSerializedForTheAccount() {
        val client=customer(root);val executor=Executors.newFixedThreadPool(4)
        try {
            val futures=(1..8).map {executor.submit<Sale>{commerce.recordSale(root,input(client,"0","GIFT",1))}}
            val sales=futures.map {it.get()}.sortedBy {it.startsAt}
            sales.zipWithNext().forEach {(a,b)->assertEquals(a.expiresAt,b.startsAt)}
            assertEquals(sales.last().expiresAt,commerce.entitlement(client.subject).expiresAt)
        }finally{executor.shutdownNow()}
    }
    @Test fun cursorDoesNotSkipSalesWithEqualTimestamps() {
        val who=MarketPrincipal("user_pageleader","driver")
        commerce.saveStaff(root,StaffMember(who.subject,"Paginación","LEADER",Country.MX,root.subject))
        val client=customer(who);repeat(103){commerce.recordSale(who,input(client,"1",days=1))}
        val timestamp=System.currentTimeMillis()
        market.transaction {c->c.prepareStatement("UPDATE market.sales SET created_at=? WHERE seller=?").use {s->s.setLong(1,timestamp);s.setString(2,who.subject);s.executeUpdate()}}
        val first=report(who)
        assertEquals(100,first.sales.size);assertNotNull(first.nextBefore)
        val second=commerce.report(who,timestamp-86_400_000L,timestamp+10000,null,null,first.nextBefore)
        assertEquals(3,second.sales.size);assertEquals(103,(first.sales+second.sales).map {it.id}.distinct().size)
        assertEquals("103.00",first.totals.single().received)
    }
    @Test fun httpRejectsForeignScopeAndExposesOnlyOwnEntitlement() = testApplication {
        application {
            subscriptionApi({error("Unused")},{_,_,_->error("Unused")},{false},"com.fadetechs.conviene",false)
            val authenticate:(String?)->MarketPrincipal={header->when(header){"Bearer leader"->mx;"Bearer seller"->seller;"Bearer viewer-leader"->MarketPrincipal(mx.subject,"viewer");else->throw MarketFailure(401,"AUTH_REQUIRED")}}
            marketApi(market,authenticate,commerce=commerce);commerceApi(commerce,authenticate)
        }
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/admin/commerce/sales").status)
        assertEquals(HttpStatusCode.Unauthorized,client.get("/v1/admin/commerce/registrations").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/commerce/registrations/sync"){bearerAuth("seller")}.status)
        assertEquals(HttpStatusCode.OK,client.put("/v1/account/profile"){bearerAuth("seller");contentType(ContentType.Application.Json);setBody("""{"country":"MX"}""")}.status)
        assertEquals(HttpStatusCode.BadRequest,client.put("/v1/account/profile"){bearerAuth("seller");contentType(ContentType.Application.Json);setBody("""{"country":"US"}""")}.status)
        assertEquals(HttpStatusCode.OK,client.get("/v1/account/access"){bearerAuth("seller")}.status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/v1/admin/market/health"){bearerAuth("viewer-leader")}.status)
        assertEquals(HttpStatusCode.Forbidden,client.post("/v1/analytics/query"){bearerAuth("leader");contentType(ContentType.Application.Json);setBody("""{"country":"CL","platform":"UBER","metric":"OFFER_PER_KM","from":0,"until":1000}""")}.status)
        assertEquals(HttpStatusCode.Forbidden,client.put("/v1/admin/commerce/team"){bearerAuth("seller");contentType(ContentType.Application.Json);setBody("""{"subject":"user_bad","name":"Bad","role":"LEADER","country":"MX","parent":"user_super"}""")}.status)
    }
}
