package com.fadetechs.conviene.data

import kotlin.test.*

class InitialSetupTest {
    @Test fun freshAccountOnlyNeedsSignalsThenPermissions() {
        assertEquals(InitialSetupStage.SIGNALS,initialSetupStage(null,false))
        assertEquals(InitialSetupStage.PERMISSIONS,initialSetupStage("PERMISSIONS",true))
        assertEquals(InitialSetupStage.COMPLETE,initialSetupStage("COMPLETE",true))
    }

    @Test fun oldIncompleteStepsResumeAtSignalsAndOldTourIsFinished() {
        for(stage in listOf("WELCOME","VEHICLE","COSTS","GOAL","SIGNALS")) {
            assertEquals(InitialSetupStage.SIGNALS,initialSetupStage(stage,false))
        }
        assertEquals(InitialSetupStage.COMPLETE,initialSetupStage("TOUR",true))
        assertEquals(InitialSetupStage.COMPLETE,initialSetupStage(null,true))
        assertEquals(InitialSetupStage.SIGNALS,initialSetupStage("COMPLETE",false))
    }
}
