package com.fadetechs.conviene.ui

import kotlinx.coroutines.*

internal const val WITHDRAWAL_STOPPED =
    "Consentimiento retirado: Conviene no lee la pantalla. También puedes desactivar la accesibilidad en Ajustes de Android."
internal const val WITHDRAWAL_NOT_SAVED =
    "La lectura de pantalla está detenida, pero no se pudo guardar la retirada del consentimiento. Vuelve a retirarlo antes de iniciar el radar."

/**
 * Stops every screen reader before any suspension point, so a failed or cancelled write can never skip it.
 * The withdrawal is persisted afterwards; a failure is reported and nothing is restarted.
 */
internal fun withdrawScreenReading(scope: CoroutineScope, stopReaders: () -> Unit, persist: suspend () -> Unit,
    report: (String) -> Unit): Job {
    stopReaders()
    return scope.launch {
        try {
            withContext(NonCancellable) { persist() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            report(WITHDRAWAL_NOT_SAVED)
        }
    }
}
