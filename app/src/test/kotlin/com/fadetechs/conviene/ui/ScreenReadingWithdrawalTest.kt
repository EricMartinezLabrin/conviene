package com.fadetechs.conviene.ui

import kotlinx.coroutines.*
import java.io.IOException
import kotlin.test.*

class ScreenReadingWithdrawalTest {
    @Test fun stopsReadersBeforePersistingAndReportsNothingOnSuccess() = runBlocking {
        val events = mutableListOf<String>()
        withdrawScreenReading(this, { events += "stop" }, { events += "persist" }, { events += "report:$it" }).join()
        assertEquals(listOf("stop", "persist"), events)
    }

    @Test fun failedPersistenceIsReportedAndReadersStayStopped() = runBlocking {
        val events = mutableListOf<String>()
        withdrawScreenReading(this, { events += "stop" }, { events += "persist"; throw IOException("disk full") },
            { events += "report:$it" }).join()
        assertEquals(listOf("stop", "persist", "report:$WITHDRAWAL_NOT_SAVED"), events)
        assertEquals(1, events.count { it == "stop" }, "stop must run exactly once and nothing restarts")
    }

    @Test fun cancelledOperationStillStopsReaders() = runBlocking {
        val events = mutableListOf<String>()
        val cancelled = CoroutineScope(Job().apply { cancel() })
        withdrawScreenReading(cancelled, { events += "stop" }, { events += "persist" }, { events += "report:$it" }).join()
        assertEquals("stop", events.first())
        assertFalse(events.any { it.startsWith("report:") }, "a cancelled request must not claim a failed save")
    }

    @Test fun persistenceIsNotCancelledOnceStarted() = runBlocking {
        val events = mutableListOf<String>()
        val scope = CoroutineScope(Job())
        val started = CompletableDeferred<Unit>()
        val job = withdrawScreenReading(scope, { events += "stop" }, {
            started.complete(Unit); delay(50); events += "persisted"
        }, { events += "report:$it" })
        started.await(); scope.cancel(); job.join()
        assertEquals(listOf("stop", "persisted"), events)
    }
}
