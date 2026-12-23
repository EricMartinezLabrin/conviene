package com.fadetechs.conviene

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.fadetechs.conviene.service.CaptureService
import com.fadetechs.conviene.service.RadarStopNotifications
import com.fadetechs.conviene.ui.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat

@AndroidEntryPoint class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { com.fadetechs.conviene.service.schedulePushSync(this) }
    private val location = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null && model.radar.active.value)
            startForegroundService(Intent(this, CaptureService::class.java).putExtra("result", result.resultCode).putExtra("data", result.data))
        else model.error.value = "Captura no iniciada; el permiso debe concederse para cada sesión"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.editTripId.value = intent.getStringExtra("edit_trip")
        consumeRadarReview(intent)
        setContent {
            var disclosure by rememberSaveable { mutableStateOf<ScreenReadingPermission?>(null) }
            val consentScope = rememberCoroutineScope()
            val appearance by model.prefs.appearance.collectAsStateWithLifecycle(initialValue="SYSTEM")
            ConvieneTheme(appearance) {
                val update by model.availableUpdate.collectAsStateWithLifecycle()
                update?.let { release -> AppUpdateDialog(release, onDismiss = model::dismissUpdate, onDownload = {
                    model.dismissUpdate()
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.downloadUrl))) }
                        .onFailure { model.error.value = "No se pudo abrir la descarga. Intenta desde conviene.fadetechs.com." }
                }) }
                val lightSystemBars=MaterialTheme.colorScheme.background.luminance()>.5f
                SideEffect {
                    WindowCompat.getInsetsController(window,window.decorView).apply {
                        isAppearanceLightStatusBars=lightSystemBars
                        isAppearanceLightNavigationBars=lightSystemBars
                    }
                }
                AccountGate(model.accountSession) {
                ConvieneUI(model, this,
                    requestOverlay = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) },
                    requestAccessibility = { disclosure = ScreenReadingPermission.ACCESSIBILITY },
                    requestNotifications = { if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    requestLocation = { location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                    startCapture = {
                        if (model.radar.active.value) disclosure = ScreenReadingPermission.SCREEN_CAPTURE
                        else model.error.value = "Inicia el detector antes de autorizar OCR"
                    })
                disclosure?.let { permission ->
                    ScreenReadingDisclosure(permission,
                        onDecline = { disclosure = null },
                        onAccept = {
                            disclosure = null
                            when (permission) {
                                ScreenReadingPermission.ACCESSIBILITY -> consentScope.launch {
                                    try {
                                        model.prefs.setScreenReadingConsent(true)
                                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        model.error.value = "No se pudo guardar tu consentimiento; vuelve a intentar desde Accesibilidad"
                                    }
                                }
                                ScreenReadingPermission.SCREEN_CAPTURE -> {
                                    if (model.radar.active.value) {
                                        val manager = getSystemService(MediaProjectionManager::class.java)
                                        capture.launch(if(Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else manager.createScreenCaptureIntent())
                                    } else model.error.value = "Inicia el detector antes de autorizar OCR"
                                }
                            }
                        })
                }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); model.subscriptions.connect(); model.refreshAccountAccess(); model.checkAppUpdate(); model.checkInterruptedRadar(); com.fadetechs.conviene.service.schedulePushSync(this) }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); model.editTripId.value = intent.getStringExtra("edit_trip")
        consumeRadarReview(intent)
    }
    private fun consumeRadarReview(intent: Intent) {
        if(intent.action==com.fadetechs.conviene.service.OPEN_ACCOUNT_MESSAGES) {
            model.inboxRequested.value=true
            setIntent(Intent(intent).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        }
        if(intent.action==RadarStopNotifications.REVIEW_ACTION) {
            model.reviewRadarRequested.value=true
            // This is a one-time navigation request, not the destination after every configuration change.
            setIntent(Intent(intent).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        }
    }
}
