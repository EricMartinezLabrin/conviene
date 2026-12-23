package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.PushRegistration
import kotlinx.serialization.Serializable
import java.sql.Connection
import java.util.UUID

@Serializable data class NotificationAudience(val email: String? = null) {
    fun normalized(): NotificationAudience {
        val email=email?.trim()?.lowercase()
        require(email==null || email.length<=254 && email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))
        return copy(email=email)
    }
}
@Serializable data class NotificationDraft(val id: String, val title: String, val body: String, val email: String? = null) {
    fun normalized(): NotificationDraft {
        UUID.fromString(id)
        require(title.trim().length in 1..80 && body.trim().length in 1..500)
        require(title.none {it.isISOControl()} && body.none {it.isISOControl() && it!='\n'})
        return copy(title=title.trim(),body=body.trim(),email=NotificationAudience(email).normalized().email)
    }
}
@Serializable data class NotificationPreview(val accounts: Int, val devices: Int)
@Serializable data class NotificationJob(val id: String, val title: String, val body: String, val email: String?, val createdAt: Long,
    val total: Int, val queued: Int, val sending: Int, val sent: Int, val failed: Int, val unknown: Int, val skipped: Int)
internal data class PushDelivery(val campaign: String, val installation: String, val subject: String, val token: String,
    val title: String, val body: String, val attempts: Int)

class PushStore(private val db: MarketStore, private val commerce: CommerceStore) {
    fun register(subject: String, installation: String, registration: PushRegistration) = db.transaction { c ->
        val id=UUID.fromString(installation)
        require(registration.token.length in 20..4096 && registration.token.none {it.isWhitespace() || it.isISOControl()})
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,55))").use { s ->s.setString(1,registration.token);s.execute()}
        // A token is a device address. Rebinding this installation replaces its previous account.
        c.prepareStatement("DELETE FROM market.push_installations WHERE token=? AND id<>?").use { s ->
            s.setString(1,registration.token);s.setObject(2,id);s.executeUpdate()
        }
        c.prepareStatement("INSERT INTO market.push_installations(id,subject,token,updated_at) VALUES (?,?,?,?) ON CONFLICT(id) DO UPDATE SET subject=EXCLUDED.subject,token=EXCLUDED.token,updated_at=EXCLUDED.updated_at").use { s ->
            s.setObject(1,id);s.setString(2,subject);s.setString(3,registration.token);s.setLong(4,System.currentTimeMillis());s.executeUpdate()
        }
        c.prepareStatement("DELETE FROM market.push_installations WHERE id IN (SELECT id FROM market.push_installations WHERE subject=? ORDER BY updated_at DESC,id OFFSET 20)").use { s ->s.setString(1,subject);s.executeUpdate()}
        Unit
    }
    fun unregister(subject: String, installation: String) = db.transaction { c ->
        c.prepareStatement("DELETE FROM market.push_installations WHERE id=? AND subject=?").use { s ->s.setObject(1,UUID.fromString(installation));s.setString(2,subject);s.executeUpdate()}; Unit
    }
    private fun visibility(who: CommerceActor): Pair<String,List<String>> {
        if(who.role=="SUPERADMIN") return "TRUE" to emptyList()
        val scope=commerce.customerScope(who,true)
        return "EXISTS(SELECT 1 FROM market.customers c WHERE c.subject=p.subject AND ${scope.first})" to scope.second
    }
    private fun targets(c: Connection, who: CommerceActor, audience: NotificationAudience): List<Triple<String,String,String>> {
        val scope=visibility(who)
        val emailFilter=if(audience.email==null) "" else "AND p.subject IN (SELECT subject FROM market.registered_accounts WHERE lower(email)=? UNION SELECT subject FROM market.customers WHERE lower(email)=?)"
        c.prepareStatement("SELECT p.id,p.subject,p.token FROM market.push_installations p WHERE p.updated_at>? AND ${scope.first} $emailFilter ORDER BY p.id LIMIT 100001").use { s ->
            var i=1;s.setLong(i++,System.currentTimeMillis()-60L*86_400_000)
            scope.second.forEach {s.setString(i++,it)}
            audience.email?.let {s.setString(i++,it);s.setString(i,it)}
            val rows=s.executeQuery().use { r ->buildList {while(r.next())add(Triple(r.getString(1),r.getString(2),r.getString(3)))}}
            if(rows.size>100000) throw MarketFailure(409,"PUSH_AUDIENCE_TOO_LARGE")
            if(audience.email!=null && rows.map {it.second}.distinct().size>1) throw MarketFailure(409,"ACCOUNT_EMAIL_AMBIGUOUS")
            return rows
        }
    }
    fun preview(principal: MarketPrincipal, audience: NotificationAudience): NotificationPreview = db.transaction(true) { c ->
        val rows=targets(c,commerce.actor(c,principal),audience.normalized())
        NotificationPreview(rows.map {it.second}.distinct().size,rows.size)
    }
    fun enqueue(principal: MarketPrincipal, raw: NotificationDraft): NotificationJob = db.transaction { c ->
        val who=commerce.actor(c,principal);val input=raw.normalized();val id=UUID.fromString(input.id)
        c.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,56))").use {s->s.setString(1,input.id);s.execute()}
        c.prepareStatement("SELECT actor,title,body,email FROM market.push_campaigns WHERE id=?").use { s ->
            s.setObject(1,id);s.executeQuery().use { r ->if(r.next()) {
                if(r.getString(1)!=who.subject || r.getString(2)!=input.title || r.getString(3)!=input.body || r.getString(4)!=input.email) throw MarketFailure(409,"PUSH_REQUEST_CONFLICT")
                return@transaction jobs(c,who.subject,input.id).single()
            }}
        }
        val rows=targets(c,who,NotificationAudience(input.email))
        if(rows.isEmpty()) throw MarketFailure(409,"PUSH_NO_RECIPIENTS")
        val now=System.currentTimeMillis()
        c.prepareStatement("INSERT INTO market.push_campaigns(id,actor,email,title,body,created_at) VALUES (?,?,?,?,?,?)").use { s ->
            s.setObject(1,id);s.setString(2,who.subject);s.setString(3,input.email);s.setString(4,input.title);s.setString(5,input.body);s.setLong(6,now);s.executeUpdate()
        }
        c.prepareStatement("INSERT INTO market.push_deliveries(campaign,installation,subject,token,updated_at,next_attempt) VALUES (?,?,?,?,?,?)").use { s ->
            for(row in rows) {s.setObject(1,id);s.setObject(2,UUID.fromString(row.first));s.setString(3,row.second);s.setString(4,row.third);s.setLong(5,now);s.setLong(6,now);s.addBatch()}
            s.executeBatch()
        }
        c.prepareStatement("INSERT INTO market.commerce_audit(actor,action,resource,created_at) VALUES (?,'NOTIFICATION_QUEUED',?,?)").use {s->s.setString(1,who.subject);s.setString(2,input.id);s.setLong(3,now);s.executeUpdate()}
        jobs(c,who.subject,input.id).single()
    }
    fun jobs(principal: MarketPrincipal): List<NotificationJob> = db.transaction(true) { c ->
        jobs(c,commerce.actor(c,principal).subject)
    }
    private fun jobs(c: Connection, actor: String, id: String? = null): List<NotificationJob> {
        c.prepareStatement("SELECT n.*,count(*) total,count(*) FILTER(WHERE d.state='QUEUED') queued,count(*) FILTER(WHERE d.state='SENDING') sending,count(*) FILTER(WHERE d.state='SENT') sent,count(*) FILTER(WHERE d.state='FAILED') failed,count(*) FILTER(WHERE d.state='UNKNOWN') unknown,count(*) FILTER(WHERE d.state='SKIPPED') skipped FROM market.push_campaigns n JOIN market.push_deliveries d ON d.campaign=n.id WHERE n.actor=? ${if(id==null) "" else "AND n.id=?"} GROUP BY n.id ORDER BY n.created_at DESC,n.id DESC LIMIT 20").use { s ->
            s.setString(1,actor);if(id!=null)s.setObject(2,UUID.fromString(id))
            return s.executeQuery().use { r ->buildList {while(r.next())add(NotificationJob(r.getString("id"),r.getString("title"),r.getString("body"),r.getString("email"),r.getLong("created_at"),r.getInt("total"),r.getInt("queued"),r.getInt("sending"),r.getInt("sent"),r.getInt("failed"),r.getInt("unknown"),r.getInt("skipped")))}}
        }
    }
    internal fun claim(): PushDelivery? = db.transaction { c ->
        val now=System.currentTimeMillis()
        // A crash after provider acceptance is ambiguous. Do not automatically duplicate that send.
        c.prepareStatement("UPDATE market.push_deliveries SET state='UNKNOWN',token='',updated_at=? WHERE state='SENDING' AND updated_at<?").use {s->s.setLong(1,now);s.setLong(2,now-120_000);s.executeUpdate()}
        c.prepareStatement("SELECT d.*,n.actor,n.title,n.body,n.created_at FROM market.push_deliveries d JOIN market.push_campaigns n ON n.id=d.campaign WHERE d.state='QUEUED' AND d.next_attempt<=? ORDER BY d.next_attempt,d.campaign,d.installation LIMIT 1 FOR UPDATE OF d SKIP LOCKED").use { s ->
            s.setLong(1,now);s.executeQuery().use { r ->
                if(!r.next()) return@transaction null
                val delivery=PushDelivery(r.getString("campaign"),r.getString("installation"),r.getString("subject"),r.getString("token"),r.getString("title"),r.getString("body"),r.getInt("attempts")+1)
                val who=try {commerce.notificationActor(c,r.getString("actor"))} catch(_:MarketFailure){null}
                val scope=who?.let(::visibility)
                val valid=scope!=null && now-r.getLong("created_at")<86_400_000L && c.prepareStatement("SELECT EXISTS(SELECT 1 FROM market.push_installations p WHERE p.id=? AND p.subject=? AND p.token=? AND ${scope.first})").use { check ->
                    check.setObject(1,UUID.fromString(delivery.installation));check.setString(2,delivery.subject);check.setString(3,delivery.token);scope.second.forEachIndexed {i,v->check.setString(i+4,v)}
                    check.executeQuery().use {result->result.next();result.getBoolean(1)}
                }
                c.prepareStatement("UPDATE market.push_deliveries SET state=?,attempts=attempts+1,updated_at=?,token=CASE WHEN ? THEN token ELSE '' END WHERE campaign=? AND installation=?").use { update ->
                    update.setString(1,if(valid) "SENDING" else "SKIPPED");update.setLong(2,now);update.setBoolean(3,valid);update.setObject(4,UUID.fromString(delivery.campaign));update.setObject(5,UUID.fromString(delivery.installation));update.executeUpdate()
                }
                if(valid)delivery else null
            }
        }
    }
    internal fun finish(delivery: PushDelivery, result: PushResult) = db.transaction { c ->
        val retry=result==PushResult.RETRY && delivery.attempts<3
        val state=when {retry->"QUEUED";result==PushResult.ACCEPTED->"SENT";result==PushResult.UNKNOWN->"UNKNOWN";else->"FAILED"}
        c.prepareStatement("UPDATE market.push_deliveries SET state=?,updated_at=?,next_attempt=?,token=CASE WHEN ? THEN token ELSE '' END WHERE campaign=? AND installation=? AND state='SENDING'").use {s->
            val now=System.currentTimeMillis();s.setString(1,state);s.setLong(2,now);s.setLong(3,now+60_000L*delivery.attempts);s.setBoolean(4,retry);s.setObject(5,UUID.fromString(delivery.campaign));s.setObject(6,UUID.fromString(delivery.installation));s.executeUpdate()
        }
        if(result==PushResult.INVALID_TOKEN)c.prepareStatement("DELETE FROM market.push_installations WHERE id=? AND token=?").use {s->s.setObject(1,UUID.fromString(delivery.installation));s.setString(2,delivery.token);s.executeUpdate()}
        Unit
    }
}
