package com.fadetechs.conviene.service

import com.fadetechs.conviene.core.Evaluation
import com.fadetechs.conviene.core.Level

/** Readers can emit the same card repeatedly. Only new offers or changed verdicts alert. */
internal class OfferSoundGate {
    private val announced = object : LinkedHashMap<String, Level>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Level>) = size > 128
    }

    fun fresh(values: List<Evaluation>): List<Level> = buildList {
        values.forEach { value ->
            if (value.level != Level.UNKNOWN) {
                val previous = announced.put(value.offer.id, value.level)
                if (previous != value.level) add(value.level)
            }
        }
    }
}
