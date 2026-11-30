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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import com.fadetechs.conviene.service.CaptureService
import com.fadetechs.conviene.ui.*
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val location = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null && model.radar.active.value)
            startForegroundService(Intent(this, CaptureService::class.java).putExtra("result", result.resultCode).putExtra("data", result.data))
        else model.error.value = "Captura no iniciada; el permiso debe concederse para cada sesión"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.editTripId.value = intent.getStringExtra("edit_trip")
        setContent {
            var disclosure by rememberSaveable { mutableStateOf<ScreenReadingPermission?>(null) }
            val consentScope = rememberCoroutineScope()
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xff38bdf8), onPrimary = Color(0xff0b0f14), primaryContainer = Color(0xff0c4a6e), onPrimaryContainer = Color(0xfff8fafc),
                background = Color(0xff0b0f14), surface = Color(0xff151c24), surfaceContainer = Color(0xff151c24), surfaceContainerHigh = Color(0xff1e2733),
                surfaceVariant = Color(0xff1e2733), onSurface = Color(0xfff8fafc), onSurfaceVariant = Color(0xff94a3b8),
                secondary = Color(0xff10b981), secondaryContainer = Color(0xff064e3b), onSecondaryContainer = Color(0xfff8fafc))) {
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
    override fun onResume() { super.onResume(); model.subscriptions.connect() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); model.editTripId.value = intent.getStringExtra("edit_trip") }
}
