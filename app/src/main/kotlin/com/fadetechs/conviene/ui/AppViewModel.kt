package com.fadetechs.conviene.ui

import android.app.Application
import android.content.*
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fadetechs.conviene.billing.Subscriptions
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import com.fadetechs.conviene.service.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel class AppViewModel @Inject constructor(application: Application, val prefs: Preferences, val repository: LedgerRepository,
    val radar: Radar, val subscriptions: Subscriptions) : AndroidViewModel(application) {
    val config = prefs.config.stateIn(viewModelScope, SharingStarted.Eagerly, DriverConfig())
    val entitlement = prefs.entitlement.stateIn(viewModelScope, SharingStarted.Eagerly, Entitlement())
    val ledger = repository.ledger.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Ledger())
    val parking = prefs.parking.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val screenReadingConsent = prefs.screenReadingConsent.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val error = MutableStateFlow<String?>(null)
    val editTripId = MutableStateFlow<String?>(null)
    init { subscriptions.connect() }
    fun action(paid: Boolean = true, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            if (paid) require(prefs.entitlement.first().permitsAnalysis(System.currentTimeMillis())) { "Activa una prueba o suscripción y verifica tu acceso" }
            block()
        } catch (e: Exception) { error.value = e.message ?: "No se pudo completar la operación" }
    }
    fun saveConfig(value: DriverConfig, done: () -> Unit) = action(false) {
        radar.stop("Configuración actualizada; inicia nuevamente el detector")
        getApplication<Application>().stopService(Intent(getApplication(), RadarService::class.java))
        prefs.saveConfig(value); done()
    }
    fun startRadar(simulation: Boolean = false) = action(!simulation) {
        val context = getApplication<Application>()
        config.value.validate()
        require(Settings.canDrawOverlays(context)) { "Concede el permiso de mostrar sobre otras aplicaciones" }
        if (!simulation) {
            require(prefs.screenReadingConsent.first()) { "Antes de iniciar el radar, abre Accesibilidad en Inicio y acepta el aviso de lectura de pantalla" }
            require(accessibilityEnabled(context)) { "Activa el servicio de accesibilidad de Conviene" }
        }
        context.startForegroundService(Intent(context, RadarService::class.java)
            .setAction(if (simulation) RadarService.ACTION_SIMULATE else RadarService.ACTION_START))
    }
    fun stopRadar() { radar.stop(); getApplication<Application>().stopService(Intent(getApplication(), RadarService::class.java)) }
    /** Stop radar and capture immediately, then persist the withdrawal; a failed write is reported, services stay stopped. */
    fun revokeScreenReadingConsent() = withdrawScreenReading(viewModelScope,
        stopReaders = {
            val context = getApplication<Application>()
            radar.stop(WITHDRAWAL_STOPPED)
            context.stopService(Intent(context, CaptureService::class.java))
            context.stopService(Intent(context, RadarService::class.java))
        },
        persist = { prefs.setScreenReadingConsent(false) },
        report = { message -> radar.message.value = message; error.value = message })
}
