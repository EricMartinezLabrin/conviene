package com.fadetechs.conviene.service

import com.fadetechs.conviene.core.*
import kotlin.test.*

class OfferSoundGateTest {
    private fun value(id: String, level: Level, platform: Platform = Platform.DIDI) =
        Evaluation(offer = Offer(id = id, platform = platform, country = Country.MX, fare = decimal("100"),
            pickupKm = 1.0, tripKm = 9.0, pickupMinutes = 2.0, tripMinutes = 18.0),
            config = DriverConfig(), level = level)

    @Test fun newOffersAndChangedVerdictsAlertForEveryPlatform() {
        Platform.entries.forEach { platform ->
            val gate = OfferSoundGate()
            val initial = value("offer", Level.HIGH, platform)
            assertEquals(listOf(Level.HIGH), gate.fresh(listOf(initial)))
            assertEquals(emptyList(), gate.fresh(listOf(initial)))
            assertEquals(listOf(Level.MEDIUM), gate.fresh(listOf(initial.copy(level = Level.MEDIUM))))
            assertEquals(listOf(Level.LOW), gate.fresh(listOf(initial.copy(level = Level.LOW))))
            assertEquals(listOf(Level.LOW), gate.fresh(listOf(value("another", Level.LOW, platform))))
        }
    }

    @Test fun incompleteReadingsAreSilentAndDoNotResetTheLastKnownVerdict() {
        val gate = OfferSoundGate()
        assertEquals(emptyList(), gate.fresh(listOf(value("offer", Level.UNKNOWN))))
        assertEquals(listOf(Level.HIGH), gate.fresh(listOf(value("offer", Level.HIGH))))
        assertEquals(emptyList(), gate.fresh(listOf(value("offer", Level.UNKNOWN))))
        assertEquals(emptyList(), gate.fresh(emptyList()))
        assertEquals(emptyList(), gate.fresh(listOf(value("offer", Level.HIGH))))
    }

    @Test fun simultaneousOffersRemainSeparateButRepeatedReaderUpdatesAreSilent() {
        val gate = OfferSoundGate()
        val values = listOf(value("one", Level.HIGH), value("two", Level.LOW), value("three", Level.MEDIUM))
        assertEquals(listOf(Level.HIGH, Level.LOW, Level.MEDIUM), gate.fresh(values))
        assertEquals(emptyList(), gate.fresh(values.reversed()))
        assertEquals(emptyList(), gate.fresh(values.map { it.copy(offer = it.offer.copy(fare = decimal("120"))) }))
    }
}
