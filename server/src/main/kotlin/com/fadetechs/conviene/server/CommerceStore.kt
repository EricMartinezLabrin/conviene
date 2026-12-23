package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.*
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID

@Serializable data class StaffMember(val subject: String, val name: String, val role: String, val country: Country, val parent: String, val active: Boolean = true, val usesApp: Boolean = false, val deletedAt: Long? = null)
@Serializable data class CommerceActor(val subject: String, val role: String, val country: Country? = null, val parent: String? = null, val parentRole: String? = null)
@Serializable data class CustomerInput(val id: String, val subject: String, val name: String, val country: Country, val email: String = "", val phone: String = "")
@Serializable data class Customer(val id: String, val subject: String, val name: String, val country: Country, val email: String, val phone: String, val seller: String,
    val access: CustomerAccess? = null, val displayEmail: String = email, val emailVerified: Boolean? = null)
@Serializable data class AccessSource(val source: String, val kind: String, val active: Boolean, val startsAt: Long, val expiresAt: Long,
    val verifiedAt: Long, val promotion: Boolean = false, val testPurchase: Boolean = false)
@Serializable data class CustomerAccess(val active: Boolean, val expiresAt: Long, val verifiedAt: Long,
    val sources: List<AccessSource>, val playStatus: String)
@Serializable data class RegisteredAccount(val subject: String, val name: String, val email: String, val country: Country?, val createdAt: Long,
    val displayEmail: String = email, val emailVerified: Boolean = email.isNotBlank() && email.equals(displayEmail,ignoreCase=true), val access: CustomerAccess? = null)
@Serializable data class RegisteredAccountsPage(val items: List<RegisteredAccount>, val nextBefore: String? = null)
@Serializable data class AssignAccount(val seller: String)
@Serializable data class EmailLookup(val email: String)
@Serializable data class ExistingStaffInput(val email: String, val role: String, val country: Country, val parent: String)
@Serializable data class SalesStatistics(val totals: List<CommerceTotals>, val daily: List<SalesDay>)
@Serializable data class SalesDay(val day: String, val currency: String, val received: String, val sales: Long, val gifts: Long, val days: Long)
@Serializable data class SaleInput(val id: String, val customer: String, val amount: String, val currency: String, val method: String, val days: Int, val note: String = "")
@Serializable data class Sale(val id: String, val customer: String, val customerName: String, val subject: String, val seller: String, val country: Country, val amount: String, val currency: String, val method: String, val days: Int, val note: String, val createdAt: Long, val startsAt: Long, val expiresAt: Long, val voidedAt: Long? = null, val voidReason: String? = null)
@Serializable data class CommerceTotals(val currency: String, val received: String, val sales: Long, val gifts: Long, val days: Long)
@Serializable data class CommerceReport(val totals: List<CommerceTotals>, val sales: List<Sale>, val nextBefore: String? = null)
@Serializable data class VoidSale(val reason: String)
@Serializable data class CommerceAudit(val id: Long, val actor: String, val action: String, val resource: String, val createdAt: Long)

/** Historical ownership is recorded on each row. Moving a person never transfers past clients or money. */
class CommerceStore(private val store: MarketStore, private val adminSubjects: Set<String> = emptySet(), private val purchases: PurchaseStore? = null) {
    internal fun syncAccount(value: ClerkAccount) = store.transaction { c ->
        lockCustomer(c,value.subject)
        c.prepareStatement("INSERT INTO market.registered_accounts(subject,name,email,created_at,synced_at,display_email) VALUES (?,?,?,?,?,?) ON CONFLICT(subject) DO UPDATE SET name=EXCLUDED.name,email=EXCLUDED.email,synced_at=EXCLUDED.synced_at,display_email=EXCLUDED.display_email").use { s ->
            s.setString(1,value.subject); s.setString(2,value.name); s.setString(3,value.email); s.setLong(4,value.createdAt); s.setLong(5,System.currentTimeMillis()); s.setString(6,value.displayEmail); s.executeUpdate()
        }
        // Refresh contact details without changing historical ownership, country or sales.
        c.prepareStatement("UPDATE market.customers SET name=?,email=? WHERE subject=?").use { s ->
            s.setString(1,value.name); s.setString(2,value.email); s.setString(3,value.subject); s.executeUpdate()
        }
        completeInvitation(c, value)
    }
    fun confirmCountry(principal: MarketPrincipal, country: Country) = store.transaction { c ->
        c.prepareStatement("INSERT INTO market.registered_accounts(subject,country,created_at,app_registered_at) VALUES (?,?,?,?) ON CONFLICT(subject) DO UPDATE SET country=EXCLUDED.country,app_registered_at=COALESCE(market.registered_accounts.app_registered_at,EXCLUDED.app_registered_at)").use { s ->
            val now = System.currentTimeMillis()
            s.setString(1,principal.subject); s.setString(2,country.name); s.setLong(3,now); s.setLong(4,now); s.executeUpdate()
        }
    }
    fun registeredAccounts(principal: MarketPrincipal, search: String = "", before: String? = null): RegisteredAccountsPage = store.transaction(true) { c ->
        require(search.length <= 120)
        val who = actor(c,principal)
        // Unassigned accounts form a country pool. Assigned accounts remain in their existing portfolio.
        val scope = if(who.role == "SUPERADMIN") "TRUE" else "a.country=?"
        val cursor = before?.split(':',limit=2)
        require(cursor == null || cursor.size == 2 && cursor[0].toLongOrNull() != null && cursor[1].matches(Regex("user_[A-Za-z0-9]{1,190}")))
        c.prepareStatement("SELECT a.* FROM market.registered_accounts a WHERE $scope AND (a.app_registered_at IS NOT NULL OR NOT EXISTS (SELECT 1 FROM market.staff t WHERE t.subject=a.subject)) AND NOT EXISTS (SELECT 1 FROM market.customers c WHERE c.subject=a.subject) AND (position(lower(?) in lower(a.name))>0 OR position(lower(?) in lower(a.email))>0 OR position(lower(?) in lower(a.display_email))>0 OR a.subject=?) ${if(cursor!=null) "AND (a.created_at,a.subject)<(?,?)" else ""} ORDER BY a.created_at DESC,a.subject DESC LIMIT 101").use { s ->
            var i=1
            if(who.role != "SUPERADMIN") s.setString(i++,who.country!!.name)
            repeat(3) { s.setString(i++,search.trim()) }; s.setString(i++,search.trim())
            if(cursor!=null) { s.setLong(i++,cursor[0].toLong()); s.setString(i,cursor[1]) }
            val rows=s.executeQuery().use { r -> buildList { while(r.next()) add(registeredAccount(r)) } }
            val items=rows.take(100)
            RegisteredAccountsPage(items,if(rows.size>100) items.last().let { "${it.createdAt}:${it.subject}" } else null)
        }
    }
    fun registeredAccountsWithAccess(principal: MarketPrincipal, search: String = "", before: String? = null): RegisteredAccountsPage {
        val page = registeredAccounts(principal,search,before)
        val access = accessForSubjects(page.items.map { it.subject })
        return page.copy(items=page.items.map { it.copy(access=access.getValue(it.subject)) })
    }
    fun assignAccount(principal: MarketPrincipal, account: String, seller: String): Customer = store.transaction { c ->
        subject(account); subject(seller)
        val who=actor(c,principal)
        val target=if(seller==who.subject) who else {
            if(who.role=="SELLER") throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
            val member=staff(c,seller) ?: throw MarketFailure(404,"SELLER_NOT_FOUND")
            if(who.role=="LEADER" && (member.parent!=who.subject || member.role!="SELLER")) throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
            actor(c,MarketPrincipal(seller,"driver"))
        }
        // The same per-account lock also protects manual creation and competing country-pool claims.
        lockCustomer(c,account)
        val profile=c.prepareStatement("SELECT * FROM market.registered_accounts WHERE subject=? FOR UPDATE").use { s ->
            s.setString(1,account); s.executeQuery().use { r ->
                if(!r.next()) throw MarketFailure(404,"ACCOUNT_NOT_FOUND")
                registeredAccount(r)
            }
        }
        val country=profile.country ?: throw MarketFailure(409,"COUNTRY_CONFIRMATION_REQUIRED")
        if(who.role!="SUPERADMIN" && who.country!=country || target.role!="SUPERADMIN" && target.country!=country) throw MarketFailure(403,"COUNTRY_SCOPE_REQUIRED")
        c.prepareStatement("SELECT * FROM market.customers WHERE subject=?").use { s ->
            s.setString(1,account); s.executeQuery().use { r ->
                if(r.next()) {
                    val existing=customer(r)
                    if(existing.seller!=seller || r.next()) throw MarketFailure(409,"ACCOUNT_ALREADY_ASSIGNED")
                    return@transaction existing.copy(displayEmail=profile.displayEmail,emailVerified=profile.emailVerified)
                }
            }
        }
        val owner=root(c,target); val id=UUID.randomUUID()
        c.prepareStatement("INSERT INTO market.customers(id,subject,name,email,country,seller,leader,root,created_at) VALUES (?,?,?,?,?,?,?,?,?)").use { s ->
            s.setObject(1,id); s.setString(2,account); s.setString(3,profile.name.ifBlank { "Cuenta de Conviene" }); s.setString(4,profile.email); s.setString(5,country.name); s.setString(6,seller); s.setString(7,owner.first); s.setString(8,owner.second); s.setLong(9,System.currentTimeMillis()); s.executeUpdate()
        }
        audit(c,who,"ACCOUNT_ASSIGNED",account)
        Customer(id.toString(),account,profile.name.ifBlank { "Cuenta de Conviene" },country,profile.email,"",seller,
            displayEmail=profile.displayEmail,emailVerified=profile.emailVerified)
    }
    private fun registeredAccount(r: ResultSet) = RegisteredAccount(r.getString("subject"),r.getString("name"),r.getString("email"),
        r.getString("country")?.let(Country::valueOf),r.getLong("created_at"),r.getString("display_email").ifBlank { r.getString("email") })
    private fun invitation(r: ResultSet): RegistrationInvitation = RegistrationInvitation(
        r.getObject("id").toString(), r.getString("email"), r.getString("name"), Country.valueOf(r.getString("country")),
        r.getString("kind"), r.getString("status"), r.getLong("created_at"), (r.getObject("expires_at") as? Number)?.toLong()
    )
    fun invitations(principal: MarketPrincipal): List<RegistrationInvitation> = store.transaction(true) { c ->
        val who = actor(c, principal)
        // Invitations are visible to their sender; superadmin can also supervise all senders.
        c.prepareStatement("SELECT * FROM market.registration_invitations ${if(who.role == "SUPERADMIN") "" else "WHERE actor=?"} ORDER BY created_at DESC LIMIT 100").use { s ->
            if(who.role != "SUPERADMIN") s.setString(1, who.subject)
            s.executeQuery().use { r -> buildList { while(r.next()) {
                val row = invitation(r).copy(canRetry = r.getString("actor") == who.subject)
                add(if(row.status == "PENDING" && row.expiresAt != null && row.expiresAt <= System.currentTimeMillis()) row.copy(status="EXPIRED") else row)
            } } }
        }
    }
    internal fun invitationInput(principal: MarketPrincipal, id: String): RegistrationInvitationInput = store.transaction(true) { c ->
        val who = actor(c,principal)
        c.prepareStatement("SELECT * FROM market.registration_invitations WHERE id=? AND actor=?").use { s ->
            s.setObject(1,UUID.fromString(id)); s.setString(2,who.subject); s.executeQuery().use { r ->
                if(!r.next()) throw MarketFailure(404,"INVITATION_NOT_FOUND")
                RegistrationInvitationInput(id,r.getString("email"),r.getString("name"),Country.valueOf(r.getString("country")),r.getString("kind"),r.getString("phone"),r.getString("parent"))
            }
        }
    }
    fun prepareInvitation(principal: MarketPrincipal, raw: RegistrationInvitationInput): RegistrationInvitation = store.transaction { c ->
        val input = raw.normalized(); val who = actor(c, principal)
        val parent = input.parent.ifBlank { who.subject }
        if(who.role != "SUPERADMIN" && input.country != who.country) throw MarketFailure(403, "COUNTRY_SCOPE_REQUIRED")
        when(input.kind) {
            "LEADER" -> if(who.role != "SUPERADMIN" || parent != who.subject) throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
            "SELLER" -> {
                if(who.role == "SELLER" || who.role == "LEADER" && parent != who.subject) throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
                if(parent != who.subject) {
                    val leader = staff(c, parent) ?: throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
                    if(leader.role != "LEADER" || !leader.active || leader.country != input.country) throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
                }
            }
            "CUSTOMER" -> require(parent == who.subject)
        }
        lockCustomer(c, "invitation:${input.email}")
        c.prepareStatement("SELECT * FROM market.registration_invitations WHERE id=?").use { s ->
            s.setObject(1, UUID.fromString(input.id)); s.executeQuery().use { r -> if(r.next()) {
                val old = invitation(r)
                if(r.getString("actor") != who.subject || old.email != input.email || old.name != input.name || old.country != input.country || old.kind != input.kind || r.getString("parent") != parent || r.getString("phone") != input.phone)
                    throw MarketFailure(409, "INVITATION_REQUEST_CONFLICT")
                return@transaction old
            } }
        }
        c.prepareStatement("UPDATE market.registration_invitations SET status='EXPIRED' WHERE email=? AND status='PENDING' AND expires_at<=?").use { s ->
            s.setString(1,input.email); s.setLong(2,System.currentTimeMillis()); s.executeUpdate()
        }
        c.prepareStatement("SELECT 1 FROM market.registration_invitations WHERE email=? AND status IN ('DRAFT','PENDING')").use { s ->
            s.setString(1,input.email); s.executeQuery().use { if(it.next()) throw MarketFailure(409,"INVITATION_ALREADY_PENDING") }
        }
        c.prepareStatement("SELECT 1 FROM market.registered_accounts WHERE lower(email)=? UNION ALL SELECT 1 FROM market.customers WHERE lower(email)=? LIMIT 1").use { s ->
            s.setString(1,input.email); s.setString(2,input.email); s.executeQuery().use { if(it.next()) throw MarketFailure(409,"INVITATION_ACCOUNT_EXISTS") }
        }
        val now = System.currentTimeMillis()
        c.prepareStatement("INSERT INTO market.registration_invitations(id,email,name,phone,country,kind,actor,parent,created_at) VALUES (?,?,?,?,?,?,?,?,?)").use { s ->
            s.setObject(1,UUID.fromString(input.id)); s.setString(2,input.email); s.setString(3,input.name); s.setString(4,input.phone); s.setString(5,input.country.name)
            s.setString(6,input.kind); s.setString(7,who.subject); s.setString(8,parent); s.setLong(9,now); s.executeUpdate()
        }
        audit(c,who,"INVITATION_PREPARED",input.id)
        RegistrationInvitation(input.id,input.email,input.name,input.country,input.kind,"DRAFT",now)
    }
    internal fun invitationSent(id: String, providerId: String, expiresAt: Long) = store.transaction { c ->
        c.prepareStatement("UPDATE market.registration_invitations SET provider_id=?,expires_at=?,status='PENDING' WHERE id=? AND status='DRAFT'").use { s ->
            s.setString(1,providerId); s.setLong(2,expiresAt); s.setObject(3,UUID.fromString(id)); s.executeUpdate()
        }
    }
    /** Only Clerk's server-controlled metadata and a verified invited address can bind a registration. */
    private fun completeInvitation(c: Connection, account: ClerkAccount) {
        val id = account.invitationId?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        c.prepareStatement("SELECT * FROM market.registration_invitations WHERE id=? FOR UPDATE").use { s ->
            s.setObject(1,id); s.executeQuery().use { r ->
                if(!r.next() || r.getString("status") !in setOf("DRAFT","PENDING","EXPIRED")) return
                if(account.verifiedEmails.none { it.equals(r.getString("email"),ignoreCase=true) }) return
                val sender = r.getString("actor")
                val principal = MarketPrincipal(sender,if(sender in adminSubjects) "admin" else "driver")
                val country = Country.valueOf(r.getString("country")); val kind = r.getString("kind")
                // Revalidate current permissions. Disabling a sender/team must also stop pending grants.
                val who = try { actor(c,principal) } catch(_: MarketFailure) { null }
                val parent = r.getString("parent")
                val allowed = who != null && (who.role == "SUPERADMIN" || who.country == country) && when(kind) {
                    "CUSTOMER" -> true
                    "LEADER" -> who.role == "SUPERADMIN" && parent == sender
                    else -> who.role in setOf("SUPERADMIN","LEADER") && (who.role == "SUPERADMIN" || parent == sender) &&
                        (parent == sender || staff(c,parent)?.let { it.active && it.role == "LEADER" && it.country == country } == true)
                }
                lockCustomer(c,account.subject)
                val alreadyAssigned = c.prepareStatement("SELECT 1 FROM market.customers WHERE subject=? UNION ALL SELECT 1 FROM market.staff WHERE subject=? LIMIT 1").use { q ->
                    q.setString(1,account.subject); q.setString(2,account.subject); q.executeQuery().use { it.next() }
                }
                val status = if(!allowed || alreadyAssigned || account.subject == sender) "BLOCKED" else {
                    if(kind == "CUSTOMER") saveCustomer(c,principal,CustomerInput(UUID.randomUUID().toString(),account.subject,r.getString("name"),country,r.getString("email"),r.getString("phone")))
                    else saveStaff(c,principal,StaffMember(account.subject,r.getString("name"),kind,country,parent))
                    c.prepareStatement("UPDATE market.registered_accounts SET country=COALESCE(country,?) WHERE subject=?").use { q -> q.setString(1,country.name); q.setString(2,account.subject); q.executeUpdate() }
                    "ACCEPTED"
                }
                c.prepareStatement("UPDATE market.registration_invitations SET status=?,subject=? WHERE id=?").use { q ->
                    q.setString(1,status); q.setString(2,account.subject); q.setObject(3,id); q.executeUpdate()
                }
                if(who != null) audit(c,who,"INVITATION_$status",id.toString())
            }
        }
    }
    private fun lockCustomer(c: Connection, account: String) {
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 17))").use { s -> s.setString(1,account); s.execute() }
    }
    fun auditPage(principal: MarketPrincipal, before: Long): List<CommerceAudit> = store.transaction(true) { c ->
        if(actor(c,principal).role!="SUPERADMIN")throw MarketFailure(403,"SUPERADMIN_REQUIRED")
        c.prepareStatement("SELECT * FROM market.commerce_audit WHERE id<? ORDER BY id DESC LIMIT 50").use { s ->
            s.setLong(1,before);s.executeQuery().use { r -> buildList {while(r.next())add(CommerceAudit(r.getLong("id"),r.getString("actor"),r.getString("action"),r.getString("resource"),r.getLong("created_at"))) } }
        }
    }
    private fun staff(c: Connection, subject: String, includeDeleted: Boolean = false): StaffMember? = c.prepareStatement("SELECT * FROM market.staff WHERE subject=?${if (includeDeleted) "" else " AND deleted_at IS NULL"}").use { s ->
        s.setString(1, subject); s.executeQuery().use { r -> if (r.next()) StaffMember(r.getString("subject"), r.getString("name"), r.getString("role"), Country.valueOf(r.getString("country")), r.getString("parent"), r.getBoolean("active"), deletedAt=(r.getObject("deleted_at") as? Number)?.toLong()) else null }
    }
    internal fun actor(c: Connection, principal: MarketPrincipal): CommerceActor {
        if (principal.role == "admin") return CommerceActor(principal.subject, "SUPERADMIN")
        val member = staff(c, principal.subject) ?: throw MarketFailure(403, "COMMERCIAL_ACCESS_REQUIRED")
        if (!member.active) throw MarketFailure(403, "STAFF_DISABLED")
        val parent = staff(c, member.parent)
        if (parent != null && !parent.active) throw MarketFailure(403, "TEAM_DISABLED")
        return CommerceActor(member.subject, member.role, member.country, member.parent, parent?.role ?: "SUPERADMIN")
    }
    fun actor(principal: MarketPrincipal): CommerceActor = store.transaction(true) { actor(it, principal) }
    internal fun notificationActor(c: Connection, subject: String): CommerceActor =
        actor(c,MarketPrincipal(subject,if(subject in adminSubjects) "admin" else "driver"))
    fun hasStaff(subject: String): Boolean = store.transaction(true) { staff(it,subject)!=null }
    /** Returns null only for ordinary drivers; disabled staff fail closed, even through public analytics routes. */
    fun limitAnalytics(principal: MarketPrincipal, filter: AnalyticsFilter) {
        val member = store.transaction(true) { staff(it, principal.subject) }
        if (principal.role == "admin" || member == null) return
        val who = actor(principal)
        if (who.role != "LEADER" || who.country != filter.country) throw MarketFailure(403, "COUNTRY_SCOPE_REQUIRED")
    }
    private fun scope(who: CommerceActor, alias: String): Pair<String, List<String>> = when (who.role) {
        "SUPERADMIN" -> "TRUE" to emptyList()
        "LEADER" -> "($alias.seller=? OR $alias.leader=?)" to listOf(who.subject, who.subject)
        else -> if (who.parentRole == "SUPERADMIN") "($alias.seller=? OR $alias.seller=?)" to listOf(who.subject, who.parent!!)
            else "$alias.seller=?" to listOf(who.subject)
    }
    private fun ownership(who: CommerceActor): Pair<String?, String> = when (who.role) {
        "SUPERADMIN" -> null to who.subject
        "LEADER" -> who.subject to who.parent!!
        else -> if (who.parentRole == "LEADER") who.parent to "" else null to who.parent!!
    }
    private fun root(c: Connection, who: CommerceActor): Pair<String?, String> {
        val result = ownership(who)
        return if (result.second.isEmpty()) result.first to (staff(c, who.parent!!) ?: throw MarketFailure(403, "TEAM_REQUIRED")).parent else result
    }
    private fun subject(value: String) { require(value.matches(Regex("user_[A-Za-z0-9]{1,190}"))) { "Copia el User ID de Clerk (user_...)" } }
    private fun audit(c: Connection, who: CommerceActor, action: String, id: String) {
        c.prepareStatement("INSERT INTO market.commerce_audit(actor,action,resource,created_at) VALUES (?,?,?,?)").use { s ->
            s.setString(1, who.subject); s.setString(2, action); s.setString(3, id); s.setLong(4, System.currentTimeMillis()); s.executeUpdate()
        }
    }
    fun team(principal: MarketPrincipal): List<StaffMember> = store.transaction(true) { c ->
        val who = actor(c, principal)
        if (who.role == "SELLER") return@transaction emptyList()
        c.prepareStatement("SELECT t.*,EXISTS (SELECT 1 FROM market.registered_accounts a WHERE a.subject=t.subject AND a.app_registered_at IS NOT NULL) AS uses_app FROM market.staff t WHERE t.deleted_at IS NULL" + if (who.role == "SUPERADMIN") " ORDER BY name" else " AND parent=? ORDER BY name").use { s ->
            if (who.role != "SUPERADMIN") s.setString(1, who.subject)
            s.executeQuery().use { r -> buildList { while (r.next()) add(StaffMember(r.getString("subject"), r.getString("name"), r.getString("role"), Country.valueOf(r.getString("country")), r.getString("parent"), r.getBoolean("active"), r.getBoolean("uses_app"))) } }
        }
    }
    fun saveStaff(principal: MarketPrincipal, value: StaffMember): StaffMember = store.transaction { c -> saveStaff(c, principal, value) }
    // Team mutations are rare. One transaction lock keeps parent removal and child creation consistent.
    private fun lockTeam(c: Connection) { c.createStatement().use { it.execute("SELECT pg_advisory_xact_lock(54,0)") } }
    fun removeStaff(principal: MarketPrincipal, target: String): Unit = store.transaction { c ->
        subject(target); lockTeam(c)
        val who = actor(c,principal)
        if (who.role == "SELLER") throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
        if (target == who.subject || target in adminSubjects) throw MarketFailure(403,"MEMBER_REMOVAL_FORBIDDEN")
        val member = staff(c,target,includeDeleted=true) ?: throw MarketFailure(404,"MEMBER_NOT_FOUND")
        if (who.role != "SUPERADMIN" && (member.parent != who.subject || member.role != "SELLER" || member.country != who.country)) throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
        if (member.deletedAt != null) return@transaction
        c.prepareStatement("SELECT 1 FROM market.staff WHERE parent=? AND deleted_at IS NULL LIMIT 1").use { s ->
            s.setString(1,target); s.executeQuery().use { if (it.next()) throw MarketFailure(409,"TEAM_HAS_MEMBERS") }
        }
        c.prepareStatement("UPDATE market.staff SET active=false,deleted_at=? WHERE subject=?").use { s ->
            s.setLong(1,System.currentTimeMillis()); s.setString(2,target); s.executeUpdate()
        }
        audit(c,who,"MEMBER_REMOVED",target)
    }
    fun addExistingStaff(principal: MarketPrincipal, input: ExistingStaffInput): StaffMember = store.transaction { c ->
        val who = actor(c, principal)
        if (who.role == "SELLER") throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
        val email = normalizedEmail(input.email)
        val account = c.prepareStatement("SELECT subject,name FROM market.registered_accounts WHERE lower(email)=? LIMIT 2").use { s ->
            s.setString(1,email); s.executeQuery().use { r ->
                if (!r.next()) throw MarketFailure(404,"ACCOUNT_NOT_FOUND")
                val result = r.getString("subject") to r.getString("name")
                if (r.next()) throw MarketFailure(409,"ACCOUNT_EMAIL_AMBIGUOUS")
                result
            }
        }
        lockCustomer(c,account.first)
        // Membership does not create, move or remove the person's customer portfolio.
        val old = staff(c,account.first)
        if (old != null && !old.active) throw MarketFailure(409,"STAFF_DISABLED")
        if (old != null && (old.role != input.role || old.country != input.country || old.parent != input.parent))
            throw MarketFailure(409,"ASSIGNMENT_IMMUTABLE")
        saveStaff(c,principal,StaffMember(account.first,account.second,input.role,input.country,input.parent,old?.active ?: true),restoreRemoved=true)
    }
    private fun normalizedEmail(value: String): String {
        val email = value.trim().lowercase(java.util.Locale.ROOT)
        require(email.length <= 254 && email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))
        return email
    }
    /** Exact email lookup permits a new sale, not access to another seller's history or ownership. */
    fun salesCustomer(principal: MarketPrincipal, rawEmail: String): Customer? = store.transaction { c ->
        actor(c,principal)
        val email = normalizedEmail(rawEmail)
        c.prepareStatement("SELECT * FROM market.customers WHERE lower(email)=? ORDER BY created_at,id LIMIT 2").use { s ->
            s.setString(1,email); s.executeQuery().use { r ->
                if (r.next()) {
                    val result = customer(r)
                    if (r.next()) throw MarketFailure(409,"ACCOUNT_EMAIL_AMBIGUOUS")
                    return@transaction result.copy(phone="")
                }
            }
        }
        val account = c.prepareStatement("SELECT * FROM market.registered_accounts WHERE lower(email)=? LIMIT 2").use { s ->
            s.setString(1,email); s.executeQuery().use { r ->
                if (!r.next()) return@transaction null
                val result = registeredAccount(r)
                if (r.next()) throw MarketFailure(409,"ACCOUNT_EMAIL_AMBIGUOUS")
                result
            }
        }
        lockCustomer(c,account.subject)
        // A directory sync can update email while an existing customer retains its original address.
        c.prepareStatement("SELECT * FROM market.customers WHERE subject=? ORDER BY created_at,id LIMIT 1").use { s ->
            s.setString(1,account.subject); s.executeQuery().use { r -> if(r.next()) return@transaction customer(r).copy(phone="") }
        }
        val country = account.country ?: throw MarketFailure(409,"COUNTRY_CONFIRMATION_REQUIRED")
        if (staff(c,account.subject) != null) {
            val usesApp = c.prepareStatement("SELECT app_registered_at IS NOT NULL FROM market.registered_accounts WHERE subject=?").use { s ->
                s.setString(1,account.subject); s.executeQuery().use { r -> r.next(); r.getBoolean(1) }
            }
            if (!usesApp) throw MarketFailure(409,"TEAM_ACCOUNT_NOT_CUSTOMER")
        }
        saveCustomer(c,principal,CustomerInput(UUID.randomUUID().toString(),account.subject,account.name,country,email))
    }
    private fun saveStaff(c: Connection, principal: MarketPrincipal, value: StaffMember, restoreRemoved: Boolean = false): StaffMember = run {
        lockTeam(c)
        val who = actor(c, principal); subject(value.subject); subject(value.parent)
        require(value.deletedAt == null)
        require(value.name.isNotBlank() && value.name.length <= 120 && value.subject != value.parent)
        require(value.role in setOf("LEADER", "SELLER"))
        if (who.role == "SELLER" || who.role == "LEADER" && (value.role != "SELLER" || value.parent != who.subject || value.country != who.country)) throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
        val old = staff(c, value.subject, includeDeleted=true)
        if (old?.deletedAt != null && !restoreRemoved) throw MarketFailure(409,"STAFF_REMOVED")
        if (old != null && who.role != "SUPERADMIN" && old.parent != who.subject) throw MarketFailure(403, "TEAM_SCOPE_REQUIRED")
        // Assignments are immutable; changing them requires a deliberate migration of ownership.
        if (old != null && (old.role != value.role || old.country != value.country || old.parent != value.parent)) throw MarketFailure(409, "ASSIGNMENT_IMMUTABLE")
        if (value.role == "LEADER") require(who.role == "SUPERADMIN" && ((old != null && old.deletedAt == null) || value.parent == who.subject))
        else if ((old == null || old.deletedAt != null) && (value.parent != who.subject || who.role != "SUPERADMIN")) {
            val parent = staff(c, value.parent) ?: throw MarketFailure(400, "LEADER_REQUIRED")
            require(parent.role == "LEADER" && parent.active && parent.country == value.country)
        }
        if (value.subject == principal.subject) throw MarketFailure(400, "SELF_ASSIGNMENT_FORBIDDEN")
        c.prepareStatement("INSERT INTO market.staff(subject,name,role,country,parent,active) VALUES (?,?,?,?,?,?) ON CONFLICT(subject) DO UPDATE SET name=EXCLUDED.name,active=EXCLUDED.active,deleted_at=NULL").use { s ->
            s.setString(1, value.subject); s.setString(2, value.name); s.setString(3, value.role); s.setString(4, value.country.name); s.setString(5, value.parent); s.setBoolean(6, value.active); s.executeUpdate()
        }
        audit(c, who, if (old?.deletedAt != null) "MEMBER_RESTORED" else "STAFF", value.subject); value
    }
    private fun customer(r: ResultSet) = Customer(r.getString("id"), r.getString("subject"), r.getString("name"), Country.valueOf(r.getString("country")), r.getString("email"), r.getString("phone"), r.getString("seller"))
    internal fun customerScope(who: CommerceActor, countryVisibility: Boolean = false): Pair<String, List<String>> {
        val own = scope(who, "c"); val sales = scope(who, "s")
        if(countryVisibility && who.role == "LEADER") return "(c.country=? OR ${own.first} OR EXISTS (SELECT 1 FROM market.sales s WHERE s.customer=c.id AND ${sales.first}))" to listOf(who.country!!.name) + own.second + sales.second
        return "(${own.first} OR EXISTS (SELECT 1 FROM market.sales s WHERE s.customer=c.id AND ${sales.first}))" to own.second + sales.second
    }
    fun customerAccess(principal: MarketPrincipal, id: String): CustomerAccess {
        val subject = store.transaction(true) { c ->
            val scope=customerScope(actor(c,principal),true)
            c.prepareStatement("SELECT c.subject FROM market.customers c WHERE c.id=? AND ${scope.first}").use { s ->
                s.setObject(1,UUID.fromString(id));scope.second.forEachIndexed { i,v -> s.setString(i+2,v) }
                s.executeQuery().use { r -> if(!r.next())throw MarketFailure(404,"CUSTOMER_NOT_FOUND");r.getString(1) }
            }
        }
        return accessForSubjects(listOf(subject)).getValue(subject)
    }
    fun customersWithAccess(principal: MarketPrincipal, search: String = ""): List<Customer> {
        val customers = customers(principal, search)
        val access = accessForSubjects(customers.map { it.subject }.distinct())
        return customers.map { it.copy(access = access.getValue(it.subject)) }
    }
    private fun accessForSubjects(subjects: List<String>): Map<String, CustomerAccess> {
        if (subjects.isEmpty()) return emptyMap()
        val now = System.currentTimeMillis()
        val manual = store.transaction(true) { c ->
            c.prepareStatement("SELECT c.subject,s.method,s.starts_at,s.expires_at FROM market.sales s JOIN market.customers c ON c.id=s.customer WHERE c.subject=ANY(?) AND s.voided_at IS NULL AND s.expires_at>? ORDER BY s.starts_at,s.expires_at").use { s ->
                s.setArray(1, c.createArrayOf("text", subjects.toTypedArray())); s.setLong(2, now)
                s.executeQuery().use { r ->
                    val result = mutableMapOf<String, MutableList<AccessSource>>()
                    while (r.next()) result.getOrPut(r.getString(1)) { mutableListOf() }.add(AccessSource("ADMIN", if (r.getString(2) == "GIFT") "GIFT" else "SALE",
                        r.getLong(3) <= now, r.getLong(3), r.getLong(4), now))
                    result
                }
            }
        }
        val play = purchases?.accountSources(subjects).orEmpty()
        return subjects.associateWith { subject ->
            val grants = manual[subject].orEmpty()
            var manualExpiry = now
            for (grant in grants) {
                if (grant.startsAt > manualExpiry) break
                manualExpiry = maxOf(manualExpiry, grant.expiresAt)
            }
            val sources = grants + play[subject].orEmpty()
            val expiry = maxOf(manualExpiry, play[subject].orEmpty().filter { it.active }.maxOfOrNull { it.expiresAt } ?: 0)
            CustomerAccess(expiry > now, if (expiry > now) expiry else 0, now, sources,
                if (purchases == null) "UNAVAILABLE" else if (play[subject].isNullOrEmpty()) "NO_LINKED_PURCHASE" else "RECORDED")
        }
    }
    fun customers(principal: MarketPrincipal, search: String = ""): List<Customer> = store.transaction(true) { c ->
        require(search.length <= 120)
        val who = actor(c, principal); val scope = customerScope(who,true)
        val query = search.trim()
        c.prepareStatement("SELECT c.*,a.display_email AS directory_email,a.email AS verified_email,a.synced_at AS directory_synced_at FROM market.customers c LEFT JOIN market.registered_accounts a ON a.subject=c.subject WHERE ${scope.first} AND (position(lower(?) in lower(c.name))>0 OR position(lower(?) in lower(c.email))>0 OR position(lower(?) in lower(a.display_email))>0 OR c.subject=?) ORDER BY c.created_at DESC LIMIT 100").use { s ->
            var index = 1; scope.second.forEach { s.setString(index++, it) }; repeat(3) { s.setString(index++,query) }; s.setString(index, query)
            s.executeQuery().use { r -> buildList { while (r.next()) {
                val display = r.getString("directory_email").orEmpty().ifBlank { r.getString("email") }
                val verified = if (r.getLong("directory_synced_at") > 0 && display.isNotBlank()) display.equals(r.getString("verified_email"),ignoreCase=true) else null
                add(customer(r).copy(displayEmail=display,emailVerified=verified))
            } } }
        }
    }
    fun saveCustomer(principal: MarketPrincipal, input: CustomerInput): Customer = store.transaction { c -> saveCustomer(c, principal, input) }
    private fun saveCustomer(c: Connection, principal: MarketPrincipal, input: CustomerInput): Customer = run {
        val who = actor(c, principal); val id = UUID.fromString(input.id); subject(input.subject)
        require(input.name.isNotBlank() && input.name.length <= 120 && input.email.length <= 254 && input.phone.length <= 40)
        lockCustomer(c,input.subject)
        c.prepareStatement("SELECT 1 FROM market.customers WHERE subject=? AND id<>?").use { s ->
            s.setString(1,input.subject); s.setObject(2,id); s.executeQuery().use { if(it.next()) throw MarketFailure(409,"ACCOUNT_ALREADY_ASSIGNED") }
        }
        val owner = root(c, who)
        c.prepareStatement("INSERT INTO market.customers(id,subject,name,email,phone,country,seller,leader,root,created_at) VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO NOTHING").use { s ->
            s.setObject(1, id); s.setString(2, input.subject); s.setString(3, input.name); s.setString(4, input.email); s.setString(5, input.phone); s.setString(6, input.country.name); s.setString(7, who.subject); s.setString(8, owner.first); s.setString(9, owner.second); s.setLong(10, System.currentTimeMillis()); s.executeUpdate()
        }
        c.prepareStatement("SELECT * FROM market.customers WHERE id=?").use { s ->
            s.setObject(1, id); s.executeQuery().use { r -> check(r.next()); val result = customer(r)
                if (result.seller != who.subject || result.subject != input.subject || result.name != input.name || result.email != input.email || result.phone != input.phone || result.country != input.country) throw MarketFailure(409, "CUSTOMER_REQUEST_CONFLICT")
                audit(c, who, "CUSTOMER", input.id); result
            }
        }
    }
    private fun sale(r: ResultSet) = Sale(r.getString("id"), r.getString("customer"), r.getString("name"), r.getString("subject"), r.getString("seller"), Country.valueOf(r.getString("country")), r.getBigDecimal("amount").toPlainString(), r.getString("currency"), r.getString("method"), r.getInt("days"), r.getString("note"), r.getLong("created_at"), r.getLong("starts_at"), r.getLong("expires_at"), r.getObject("voided_at")?.let { (it as Number).toLong() }, r.getString("void_reason"))
    private val selectSale = "SELECT s.*,c.name,c.subject FROM market.sales s JOIN market.customers c ON c.id=s.customer"
    fun recordSale(principal: MarketPrincipal, input: SaleInput): Sale = store.transaction { c ->
        val who = actor(c, principal); val id = UUID.fromString(input.id); val customerId = UUID.fromString(input.customer)
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,52))").use { s -> s.setString(1,input.id);s.execute() }
        val amount = input.amount.toBigDecimalOrNull() ?: throw IllegalArgumentException("Importe inválido")
        require(amount.scale() in 0..2 && amount >= BigDecimal.ZERO && amount < BigDecimal("1000000000"))
        require(input.currency in setOf("MXN", "CLP") && input.method in setOf("CASH", "CARD", "TRANSFER", "PLATFORM", "GIFT") && input.days in 1..3660 && input.note.length <= 500)
        require(if (input.method == "GIFT") amount.signum() == 0 else amount.signum() > 0)
        if (input.method == "GIFT" && input.days > 30) throw MarketFailure(400,"GIFT_DAYS_LIMIT")
        val client = c.prepareStatement("SELECT c.* FROM market.customers c WHERE c.id=?").use { s ->
            s.setObject(1, customerId)
            s.executeQuery().use { r -> if (!r.next()) throw MarketFailure(404, "CUSTOMER_NOT_FOUND"); customer(r) }
        }
        // Serializes extensions for the same Clerk account, even when two teams have separate CRM entries.
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,51))").use { s -> s.setString(1, client.subject); s.execute() }
        c.prepareStatement("$selectSale WHERE s.id=?").use { s ->
            s.setObject(1, id); s.executeQuery().use { r -> if (r.next()) {
                val old = sale(r)
                if (old.seller != who.subject || old.customer != input.customer || old.amount.toBigDecimal().compareTo(amount) != 0 || old.currency != input.currency || old.method != input.method || old.days != input.days || old.note != input.note) throw MarketFailure(409, "SALE_REQUEST_CONFLICT")
                return@transaction old
            } }
        }
        val now = System.currentTimeMillis()
        val current = c.prepareStatement("SELECT max(s.expires_at) FROM market.sales s JOIN market.customers c ON c.id=s.customer WHERE c.subject=? AND s.voided_at IS NULL").use { s -> s.setString(1, client.subject); s.executeQuery().use { r -> r.next(); r.getLong(1) } }
        val starts = maxOf(now, current); val expires = Math.addExact(starts, input.days * 86_400_000L)
        val owner = root(c, who)
        c.prepareStatement("INSERT INTO market.sales(id,customer,seller,leader,root,country,amount,currency,method,days,note,created_at,starts_at,expires_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { s ->
            s.setObject(1, id); s.setObject(2, customerId); s.setString(3, who.subject); s.setString(4, owner.first); s.setString(5, owner.second); s.setString(6, client.country.name); s.setBigDecimal(7, amount); s.setString(8, input.currency); s.setString(9, input.method); s.setInt(10, input.days); s.setString(11, input.note); s.setLong(12, now); s.setLong(13, starts); s.setLong(14, expires); s.executeUpdate()
        }
        audit(c, who, if (input.method == "GIFT") "GIFT" else "SALE", input.id)
        Sale(input.id, client.id, client.name, client.subject, who.subject, client.country, amount.setScale(2).toPlainString(), input.currency, input.method, input.days, input.note, now, starts, expires)
    }
    fun report(principal: MarketPrincipal, from: Long, until: Long, country: Country?, method: String?, before: String? = null): CommerceReport = store.transaction(true) { c ->
        require(from >= 0 && until > from && until - from <= 366L * 5 * 86_400_000L)
        require(method == null || method in setOf("CASH", "CARD", "TRANSFER", "PLATFORM", "GIFT"))
        val who = actor(c, principal); val scope = scope(who, "s")
        val where = "${scope.first} AND s.created_at>=? AND s.created_at<?" + (if (country != null) " AND s.country=?" else "") + (if (method != null) " AND s.method=?" else "")
        fun bind(s: java.sql.PreparedStatement): Int {
            var i = 1; scope.second.forEach { s.setString(i++, it) }; s.setLong(i++, from); s.setLong(i++, until)
            if (country != null) s.setString(i++, country.name); if (method != null) s.setString(i++, method); return i
        }
        val totals = c.prepareStatement("SELECT currency,coalesce(sum(amount),0),count(*) FILTER(WHERE method<>'GIFT'),count(*) FILTER(WHERE method='GIFT'),coalesce(sum(days),0) FROM market.sales s WHERE $where AND s.voided_at IS NULL GROUP BY currency").use { s ->
            bind(s); s.executeQuery().use { r -> buildList { while (r.next()) add(CommerceTotals(r.getString(1), r.getBigDecimal(2).toPlainString(), r.getLong(3), r.getLong(4), r.getLong(5))) } }
        }
        val cursor = before?.split(':')
        require(cursor == null || cursor.size == 2)
        val cursorTime = cursor?.get(0)?.toLong() ?: Long.MAX_VALUE
        val cursorId = cursor?.get(1)?.let(UUID::fromString) ?: UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff")
        val rows = c.prepareStatement("$selectSale WHERE $where AND (s.created_at,s.id)<(?,?) ORDER BY s.created_at DESC,s.id DESC LIMIT 101").use { s ->
            val i = bind(s); s.setLong(i, cursorTime); s.setObject(i+1,cursorId); s.executeQuery().use { r -> buildList { while (r.next()) add(sale(r)) } }
        }
        CommerceReport(totals, rows.take(100), if (rows.size > 100) "${rows[99].createdAt}:${rows[99].id}" else null)
    }
    fun salesStatistics(principal: MarketPrincipal, from: Long, until: Long, country: Country? = null,
        seller: String? = null, ignoreMine: Boolean = false): SalesStatistics = store.transaction(true) { c ->
        require(from >= 0 && until > from && until - from <= 366L * 5 * 86_400_000L)
        val who = actor(c,principal)
        if (who.role !in setOf("SUPERADMIN","LEADER")) throw MarketFailure(403,"TEAM_SCOPE_REQUIRED")
        if (who.role == "LEADER" && (country != null && country != who.country || seller != null || ignoreMine))
            throw MarketFailure(403,"COUNTRY_SCOPE_REQUIRED")
        if (seller != null) subject(seller)
        val clauses = mutableListOf("s.created_at>=?", "s.created_at<?", "s.voided_at IS NULL")
        val actualCountry = if(who.role == "LEADER") who.country else country
        if (actualCountry != null) clauses += "s.country=?"
        if (seller != null) clauses += "s.seller=?"
        if (ignoreMine) clauses += "s.seller<>?"
        // Snapshot ownership identifies superadmin sales, even if configuration changes later.
        if (who.role == "LEADER") clauses += "s.seller<>s.root"
        val daily = c.prepareStatement("SELECT to_char(to_timestamp(s.created_at/1000.0) AT TIME ZONE 'UTC','YYYY-MM-DD'),currency,sum(amount),count(*) FILTER(WHERE method<>'GIFT'),count(*) FILTER(WHERE method='GIFT'),sum(days) FROM market.sales s WHERE ${clauses.joinToString(" AND ")} GROUP BY 1,2 ORDER BY 1,2").use { s ->
            var i = 1; s.setLong(i++,from); s.setLong(i++,until)
            if (actualCountry != null) s.setString(i++,actualCountry.name)
            if (seller != null) s.setString(i++,seller)
            if (ignoreMine) s.setString(i,who.subject)
            s.executeQuery().use { r -> buildList { while(r.next()) add(SalesDay(r.getString(1),r.getString(2),r.getBigDecimal(3).toPlainString(),r.getLong(4),r.getLong(5),r.getLong(6))) } }
        }
        val totals = daily.groupBy { it.currency }.map { (currency, rows) ->
            CommerceTotals(currency,rows.fold(BigDecimal.ZERO) { sum,row -> sum + row.received.toBigDecimal() }.toPlainString(),rows.sumOf { it.sales },rows.sumOf { it.gifts },rows.sumOf { it.days })
        }
        SalesStatistics(totals,daily)
    }
    fun void(principal: MarketPrincipal, id: String, reason: String): Unit = store.transaction { c ->
        require(reason.isNotBlank() && reason.length <= 500)
        val who = actor(c, principal)
        val scope = if(who.role=="SELLER") "s.seller=?" to listOf(who.subject) else scope(who, "s")
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,52))").use { s -> s.setString(1,id);s.execute() }
        val subject = c.prepareStatement("$selectSale WHERE s.id=? AND ${scope.first}").use { s ->
            s.setObject(1,UUID.fromString(id));scope.second.forEachIndexed { i,v -> s.setString(i+2,v) }
            s.executeQuery().use { r -> if(!r.next())throw MarketFailure(404,"SALE_NOT_FOUND");r.getString("subject") }
        }
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,51))").use { s -> s.setString(1,subject);s.execute() }
        c.prepareStatement("UPDATE market.sales s SET voided_at=?,void_reason=? WHERE id=? AND ${scope.first} AND voided_at IS NULL").use { s ->
            s.setLong(1, System.currentTimeMillis()); s.setString(2, reason); s.setObject(3, UUID.fromString(id)); scope.second.forEachIndexed { i, v -> s.setString(i + 4, v) }
            if (s.executeUpdate() != 1) throw MarketFailure(404, "SALE_NOT_FOUND")
        }
        audit(c, who, "VOID", id)
    }
    fun premiumHistory(subject: String): PremiumHistory {
        val manual=store.transaction(true) { c ->
            c.prepareStatement("SELECT EXISTS(SELECT 1 FROM market.sales s JOIN market.customers c ON c.id=s.customer WHERE c.subject=? AND s.starts_at<=? AND s.expires_at>s.starts_at AND (s.voided_at IS NULL OR s.voided_at>s.starts_at))").use { s ->
                s.setString(1,subject); s.setLong(2,System.currentTimeMillis())
                s.executeQuery().use { r -> r.next(); r.getBoolean(1) }
            }
        }
        return PremiumHistory(manual || purchases?.hasEverPremium(subject)==true,purchases!=null)
    }
    fun entitlement(subject: String): Entitlement = store.transaction(true) { c ->
        val now = System.currentTimeMillis()
        c.prepareStatement("SELECT s.starts_at,s.expires_at FROM market.sales s JOIN market.customers c ON c.id=s.customer WHERE c.subject=? AND s.voided_at IS NULL AND s.expires_at>? ORDER BY s.starts_at,s.expires_at LIMIT 10000").use { s ->
            s.setString(1, subject); s.setLong(2, now)
            s.executeQuery().use { r ->
                var expires = now
                while(r.next()) { if(r.getLong(1)>expires)break; expires=maxOf(expires,r.getLong(2)) }
                Entitlement(expires > now, if(expires>now)expires else 0, now, if (expires > now) "MANUAL_ACTIVE" else "MANUAL_INACTIVE")
            }
        }
    }
}
