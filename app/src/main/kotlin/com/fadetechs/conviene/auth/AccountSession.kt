package com.fadetechs.conviene.auth

import android.content.Context
import com.clerk.api.Clerk
import com.clerk.api.network.serialization.ClerkResult
import com.clerk.api.session.fetchToken
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton class AccountSession @Inject constructor(@ApplicationContext private val context:Context,val prefs:Preferences,private val db:ConvieneDatabase,private val radar:Radar) {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    val pendingAccount=MutableStateFlow<String?>(null)
    val error=MutableStateFlow<String?>(null)
    val account=prefs.account.stateIn(scope,SharingStarted.Eagerly,null)
    init {
        if(BuildConfig.CLERK_PUBLISHABLE_KEY.isNotBlank()) scope.launch {
            Clerk.isInitialized.filter { it }.first()
            Clerk.userFlow.collect { user -> if(user!=null && user.id!=prefs.account.first()) pendingAccount.value=user.id }
        }
        if(BuildConfig.CLERK_PUBLISHABLE_KEY.isNotBlank())scope.launch {
            Clerk.isInitialized.filter {it}.first()
            Clerk.sessionFlow.collect {session->
                val subject=session?.user?.id ?: return@collect
                if(session.status in setOf(com.clerk.api.session.Session.SessionStatus.REVOKED,com.clerk.api.session.Session.SessionStatus.REMOVED,com.clerk.api.session.Session.SessionStatus.ENDED))invalidate(accountOwner(subject))
            }
        }
    }
    suspend fun finishBinding(importLegacy:Boolean) {
        val subject=pendingAccount.value ?: return
        require(Clerk.user?.id==subject) { "Vuelve a iniciar sesión" }
        stopReaders()
        if(importLegacy) db.withTransaction {
            val owner=accountOwner(subject);val previous=db.records().legacyOwner()
            require(previous==null || previous==owner) {"Los datos anteriores ya se vincularon a otra cuenta"}
            if(previous==null) {
                db.records().claimLegacy(owner)
                db.records().put(Record("__legacy_ownership","metadata",System.currentTimeMillis(),"{}",owner))
            }
        }
        prefs.bindAccount(subject,importLegacy)
        clearAccountNotifications(context)
        schedulePushSync(context)
        pendingAccount.value=null
    }
    suspend fun token():String {
        val subject=prefs.account.first() ?: error("Inicia sesión")
        require(BuildConfig.CLERK_PUBLISHABLE_KEY.isNotBlank() && Clerk.user?.id==subject) { "Conéctate para renovar tu sesión" }
        val session=Clerk.session ?: error("Conéctate para renovar tu sesión")
        return when(val result=session.fetchToken()) {
            is ClerkResult.Success -> result.value.jwt
            is ClerkResult.Failure -> {
                if(result.error?.errors?.any { it.code in setOf("session_revoked","session_not_found","session_ended") }==true) invalidate(accountOwner(subject))
                error("No se pudo renovar la sesión; tus funciones locales siguen disponibles si la cuenta no fue revocada")
            }
        }
    }
    fun stopReaders(unexpected: Boolean = false) {
        if(unexpected) radar.interrupt("Tu sesión dejó de ser válida; inicia sesión para reactivar el radar.")
        else {
            RadarStopNotifications(context).forget()
            radar.stop("Sesión cerrada o cambiada; inicia sesión para usar el radar")
        }
        context.stopService(android.content.Intent(context,RadarService::class.java))
        context.stopService(android.content.Intent(context,CaptureService::class.java))
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork("market-sync")
        androidx.work.WorkManager.getInstance(context).cancelUniqueWork("market-sync-periodic")
    }
    suspend fun invalidate(expectedOwner:String?=null) {
        val owner=expectedOwner ?: prefs.owner.first()
        if(prefs.owner.first()!=owner)return
        stopReaders(unexpected=true); db.marketQueue().clear(owner); prefs.clearIdentity(owner)
        clearAccountNotifications(context)
    }
    suspend fun signOut() {
        stopReaders(); val owner=prefs.owner.first()
        db.marketQueue().clear(owner); prefs.clearIdentity()
        clearAccountNotifications(context)
        if(BuildConfig.CLERK_PUBLISHABLE_KEY.isNotBlank()) Clerk.auth.signOut()
    }
}
