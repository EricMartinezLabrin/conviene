package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.Country
import com.fadetechs.conviene.core.AccountCountry
import com.fadetechs.conviene.core.ApiError
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Application.commerceApi(store: CommerceStore, authenticate: (String?) -> MarketPrincipal, directory: ClerkDirectory? = null) {
    val limits = RateLimit()
    fun ApplicationCall.who(): MarketPrincipal {
        val principal = authenticate(request.headers[HttpHeaders.Authorization])
        if (!limits.allow(principal.subject, System.currentTimeMillis())) throw MarketFailure(429, "RATE_LIMIT")
        return principal
    }
    routing {
        get("/v1/account/premium-history") {
            val who=call.who()
            call.respond(withContext(Dispatchers.IO) { store.premiumHistory(who.subject) })
        }
        put("/v1/account/profile") {
            val who=call.who(); val input=call.marketBody<AccountCountry>()
            withContext(Dispatchers.IO) { store.confirmCountry(who,input.country) }
            call.respond(input)
        }
        get("/v1/account/access") {
            val who = call.who()
            call.respond(withContext(Dispatchers.IO) { store.entitlement(who.subject) })
        }
        route("/v1/admin/commerce") {
            get("/invitations") {
                val who=call.who()
                call.respond(withContext(Dispatchers.IO) { store.invitations(who) })
            }
            post("/invitations") {
                val who=call.who(); val input=call.marketBody<RegistrationInvitationInput>()
                val clerk=directory ?: throw MarketFailure(503,"CLERK_INVITATIONS_DISABLED")
                call.respond(withContext(Dispatchers.IO) { clerk.invite(who,input) })
            }
            post("/invitations/{id}/retry") {
                val who=call.who(); val id=call.parameters["id"]!!
                val clerk=directory ?: throw MarketFailure(503,"CLERK_INVITATIONS_DISABLED")
                call.respond(withContext(Dispatchers.IO) { clerk.invite(who,store.invitationInput(who,id)) })
            }
            get("/registrations") {
                val who=call.who()
                val params=call.request.queryParameters
                call.respond(withContext(Dispatchers.IO) {
                    if (params["includeAccess"] == "true") store.registeredAccountsWithAccess(who,params["search"].orEmpty(),params["before"])
                    else store.registeredAccounts(who,params["search"].orEmpty(),params["before"])
                })
            }
            get("/registrations/sync") {
                val who=call.who()
                if(withContext(Dispatchers.IO) { store.actor(who).role } != "SUPERADMIN") throw MarketFailure(403,"SUPERADMIN_REQUIRED")
                call.respond(directory?.status() ?: DirectorySyncStatus(false))
            }
            post("/registrations/{subject}/assign") {
                val who=call.who(); val input=call.marketBody<AssignAccount>()
                call.respond(withContext(Dispatchers.IO) { store.assignAccount(who,call.parameters["subject"]!!,input.seller) })
            }
            get("/me") { val who = call.who(); call.respond(withContext(Dispatchers.IO) { store.actor(who) }) }
            get("/audit") { val who = call.who();val before=call.request.queryParameters["before"]?.toLong() ?: Long.MAX_VALUE;call.respond(withContext(Dispatchers.IO){store.auditPage(who,before)}) }
            get("/team") { val who = call.who(); call.respond(withContext(Dispatchers.IO) { store.team(who) }) }
            post("/team/existing") {
                val who=call.who(); val input=call.marketBody<ExistingStaffInput>()
                call.respond(withContext(Dispatchers.IO) { store.addExistingStaff(who,input) })
            }
            post("/sales/customer") {
                val who=call.who(); val input=call.marketBody<EmailLookup>()
                val customer=withContext(Dispatchers.IO) { store.salesCustomer(who,input.email) }
                if(customer == null) call.respond(HttpStatusCode.NotFound,ApiError("SALES_EMAIL_NOT_FOUND")) else call.respond(customer)
            }
            get("/sales/statistics") {
                val who=call.who(); val params=call.request.queryParameters
                val from=params["from"]?.toLong() ?: System.currentTimeMillis()-30L*86_400_000
                val until=params["until"]?.toLong() ?: System.currentTimeMillis()+1
                val ignoreMine=params["ignoreMine"]?.let { requireNotNull(it.toBooleanStrictOrNull()) } ?: false
                call.respond(withContext(Dispatchers.IO) { store.salesStatistics(who,from,until,params["country"]?.let(Country::valueOf),params["seller"],ignoreMine) })
            }
            put("/team") { val who = call.who(); val input = call.marketBody<StaffMember>(); call.respond(withContext(Dispatchers.IO) { store.saveStaff(who, input) }) }
            delete("/team/{subject}") {
                val who=call.who(); val subject=call.parameters["subject"]!!
                withContext(Dispatchers.IO) { store.removeStaff(who,subject) }
                call.respond(ApiError("MEMBER_REMOVED"))
            }
            get("/customers") {
                val who=call.who(); val search=call.request.queryParameters["search"].orEmpty()
                val includeAccess = call.request.queryParameters["includeAccess"] == "true"
                call.respond(withContext(Dispatchers.IO) { if (includeAccess) store.customersWithAccess(who,search) else store.customers(who,search) })
            }
            get("/customers/{id}/access") {val who=call.who();val id=call.parameters["id"]!!;call.respond(withContext(Dispatchers.IO){store.customerAccess(who,id)})}
            post("/customers") { val who = call.who(); val input = call.marketBody<CustomerInput>(); call.respond(withContext(Dispatchers.IO) { store.saveCustomer(who, input) }) }
            get("/sales") {
                val who = call.who(); val params = call.request.queryParameters
                val from = params["from"]?.toLong() ?: System.currentTimeMillis() - 30L * 86_400_000
                val until = params["until"]?.toLong() ?: System.currentTimeMillis() + 1
                val country = params["country"]?.let { Country.valueOf(it) }
                val method = params["method"]
                val before = params["before"]
                call.respond(withContext(Dispatchers.IO) { store.report(who, from, until, country, method, before) })
            }
            post("/sales") { val who = call.who(); val input = call.marketBody<SaleInput>(); call.respond(withContext(Dispatchers.IO) { store.recordSale(who, input) }) }
            post("/sales/{id}/void") {
                val who = call.who(); val id = call.parameters["id"]!!; val input = call.marketBody<VoidSale>()
                withContext(Dispatchers.IO) { store.void(who, id, input.reason) }
                call.respond(ApiError("SALE_VOIDED"))
            }
        }
    }
}
