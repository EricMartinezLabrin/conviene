package com.fadetechs.conviene.data

/** Stored by name so adding a future step does not reinterpret an existing checkpoint. */
enum class InitialSetupStage { WELCOME, VEHICLE, COSTS, GOAL, SIGNALS, PERMISSIONS, TOUR, COMPLETE }
data class InitialSetupProgress(val owner: String, val stage: InitialSetupStage)
