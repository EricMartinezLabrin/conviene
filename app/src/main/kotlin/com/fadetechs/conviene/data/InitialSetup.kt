package com.fadetechs.conviene.data

/** Stored by name so adding a future step does not reinterpret an existing checkpoint. */
enum class InitialSetupStage { WELCOME, VEHICLE, COSTS, GOAL, SIGNALS, PERMISSIONS, TOUR, COMPLETE }
data class InitialSetupProgress(val owner: String, val stage: InitialSetupStage)

/** Resume old checkpoints in the shorter flow without discarding their saved draft. */
internal fun initialSetupStage(stored: String?, configured: Boolean): InitialSetupStage =
    when (stored?.let { runCatching { InitialSetupStage.valueOf(it) }.getOrNull() }) {
        InitialSetupStage.PERMISSIONS -> if (configured) InitialSetupStage.PERMISSIONS else InitialSetupStage.SIGNALS
        InitialSetupStage.TOUR, InitialSetupStage.COMPLETE, null -> if (configured) InitialSetupStage.COMPLETE else InitialSetupStage.SIGNALS
        else -> InitialSetupStage.SIGNALS
    }
