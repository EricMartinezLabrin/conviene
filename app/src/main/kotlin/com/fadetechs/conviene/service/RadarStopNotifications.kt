package com.fadetechs.conviene.service

import android.annotation.SuppressLint
import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.R

/** One device session, owned by the signed-in account. Commits survive an abrupt process exit. */
@SuppressLint("ApplySharedPref", "UseKtx") // Explicit commit: checkpoints must reach disk before exit; started() checks its result.
internal class RadarStopNotifications(context: Context) {
    private val context=context.applicationContext
    private val state=this.context.getSharedPreferences("radar_running_session",Context.MODE_PRIVATE)
    private val manager=this.context.getSystemService(NotificationManager::class.java)

    fun started(owner: String) = synchronized(lock) {
        require(owner!="legacy")
        check(state.edit().putString("owner",owner).putLong("started",System.currentTimeMillis())
            .putInt("pid",Process.myPid()).putBoolean("running",true).commit()) {"No se pudo guardar el estado de la sesión del radar"}
        manager.cancel(ID)
    }

    fun stopped(reason: String, unexpected: Boolean) = synchronized(lock) {
        state.edit().putBoolean("running",false).commit()
        if(unexpected) post(reason)
    }

    fun forget() = synchronized(lock) {
        state.edit().clear().commit()
        manager.cancel(ID)
    }

    fun recover(owner: String, serviceRestart: Boolean = false): String? = synchronized(lock) {
        if(!state.getBoolean("running",false)) return@synchronized null
        if(owner=="legacy" || state.getString("owner",null)!=owner) {
            forget()
            return@synchronized null
        }
        if(!serviceRestart && state.getInt("pid",-1)==Process.myPid()) return@synchronized null
        val reason=previousExitReason(state.getLong("started",0))
        state.edit().putBoolean("running",false).commit()
        post(reason)
        reason
    }

    private fun previousExitReason(startedAt: Long): String {
        if(Build.VERSION.SDK_INT>=30) {
            val exit=runCatching {context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName,state.getInt("pid",0),1)
                .firstOrNull {it.timestamp>=startedAt}}.getOrNull()
            when(exit?.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> return "Android cerró la app por falta de memoria."
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> return "La app se cerró por un error."
                ApplicationExitInfo.REASON_ANR -> return "La app dejó de responder."
                ApplicationExitInfo.REASON_USER_REQUESTED -> return "Android cerró la app o se solicitó su cierre."
                ApplicationExitInfo.REASON_PERMISSION_CHANGE -> return "Android cerró la app tras un cambio de permisos."
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> return "Android cerró la app por uso excesivo de recursos."
                else -> if(exit!=null) return "El proceso de la app se cerró; no se pudo determinar la causa exacta."
            }
        }
        return "La sesión anterior terminó sin una parada normal; Android no informó la causa."
    }

    private fun post(reason: String) {
        if(!manager.areNotificationsEnabled() || (Build.VERSION.SDK_INT>=33 &&
            ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Interrupciones del radar",NotificationManager.IMPORTANCE_DEFAULT).apply {
            description="Avisa cuando un radar que estaba activo se detiene inesperadamente."
        })
        val open=PendingIntent.getActivity(context,ID,Intent(context,MainActivity::class.java).setAction(REVIEW_ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val brief=reason.replace(Regex("\\s+")," ").trim().take(180)
        val body="$brief Toca para revisar y volver a activar el radar."
        try {
            manager.notify(ID,NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_conviene)
                .setContentTitle("El radar de Conviene se apagó").setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setCategory(NotificationCompat.CATEGORY_ERROR)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(open).addAction(0,"Revisar y activar",open).build())
        } catch (_: SecurityException) { /* The driver can revoke notifications while the alert is being built. */ }
    }

    companion object {
        const val REVIEW_ACTION="com.fadetechs.conviene.REVIEW_STOPPED_RADAR"
        const val ID=102
        private const val CHANNEL="radar_interruptions_v1"
        private val lock=Any()
    }
}
