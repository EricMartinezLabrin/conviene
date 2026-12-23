package com.fadetechs.conviene.service

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.R
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val channel="account_messages"
const val OPEN_ACCOUNT_MESSAGES="com.fadetechs.conviene.OPEN_ACCOUNT_MESSAGES"
internal fun clearAccountNotifications(context: Context) {
    val manager=context.getSystemService(NotificationManager::class.java)
    manager.activeNotifications.filter {it.notification.channelId==channel}.forEach {manager.cancel(it.tag,it.id)}
}

fun schedulePushSync(context: Context) {
    if(!BuildConfig.PUSH_CONFIGURED)return
    val request=OneTimeWorkRequestBuilder<PushSyncWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
    WorkManager.getInstance(context).enqueueUniqueWork("account-push-sync",ExistingWorkPolicy.REPLACE,request)
}

@Singleton class PushMessaging @Inject constructor(@ApplicationContext private val context: Context,
    private val prefs: Preferences, private val client: MarketClient) {
    private val local=context.getSharedPreferences("account_push",Context.MODE_PRIVATE)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private fun allowed()=NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT<33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    private fun installation(): String = synchronized(local) {
        local.getString("installation",null) ?: UUID.randomUUID().toString().also {check(local.edit().putString("installation",it).commit())}
    }
    suspend fun sync(): Unit = withContext(Dispatchers.IO) {
        if(!BuildConfig.PUSH_CONFIGURED || prefs.account.first()==null)return@withContext
        val owner=prefs.owner.first()
        withContext(OwnerScope(owner)) {
            val path="/v1/account/push-installations/${installation()}"
            if(!allowed()) client.send<Unit,PushRegistered>("DELETE",path,Unit)
            else {
                val token=Tasks.await(FirebaseMessaging.getInstance().token,20,TimeUnit.SECONDS)
                client.send<PushRegistration,PushRegistered>("PUT",path,PushRegistration(token))
            }
        }
    }
    internal fun receive(data: Map<String,String>) {
        if(!BuildConfig.PUSH_CONFIGURED)return
        scope.launch {
            val owner=prefs.owner.first()
            val message=accountNotification(data,owner) ?: return@launch
            val added=try {
                prefs.receiveMessage(owner,InboxMessage(message.id,message.title,message.body,System.currentTimeMillis()))
            } catch(e:CancellationException) {throw e}
            catch(_:Exception) {
                android.util.Log.w("ConvieneMessages","No se pudo guardar el mensaje recibido")
                return@launch
            }
            if(!added)return@launch
            if(!allowed())return@launch
            val manager=context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel,"Mensajes de Conviene",NotificationManager.IMPORTANCE_DEFAULT))
            val intent=Intent(context,MainActivity::class.java).setAction(OPEN_ACCOUNT_MESSAGES).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending=PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification=NotificationCompat.Builder(context,channel).setSmallIcon(R.drawable.ic_conviene)
                .setContentTitle(message.title).setContentText(message.body).setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
            if(prefs.owner.first()!=owner)return@launch
            try {
                manager.notify("message_${message.id}",0,notification)
            } catch(_:SecurityException) { /* Permission may have been revoked in Android settings. */ }
        }
    }
}

@AndroidEntryPoint class AccountMessagingService: FirebaseMessagingService() {
    @Inject lateinit var messaging: PushMessaging
    override fun onNewToken(token: String) {schedulePushSync(this)}
    override fun onMessageReceived(message: RemoteMessage) {messaging.receive(message.data)}
}

@EntryPoint @InstallIn(SingletonComponent::class) interface PushDependencies { fun pushMessaging(): PushMessaging }
class PushSyncWorker(context: Context,parameters: WorkerParameters): CoroutineWorker(context,parameters) {
    override suspend fun doWork(): Result = try {
        EntryPointAccessors.fromApplication(applicationContext,PushDependencies::class.java).pushMessaging().sync()
        Result.success()
    } catch(e:CancellationException) {throw e}
    catch(_:Exception) {Result.retry()}
}
