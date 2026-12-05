package com.fadetechs.conviene.core

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.Serializable

/** One bucket per contributor. Occupied buckets are a rigorous LOWER bound, never a claimed person count. */
@Serializable data class ContributorSketch(val encoded: String = Base64.getEncoder().encodeToString(ByteArray(512))) {
    private fun bytes() = Base64.getDecoder().decode(encoded).also { require(it.size == 512) }
    fun add(pseudonym: String): ContributorSketch {
        val value = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(pseudonym.toByteArray())).int and 4095
        val data = bytes(); data[value / 8] = (data[value / 8].toInt() or (1 shl (value % 8))).toByte()
        return ContributorSketch(Base64.getEncoder().encodeToString(data))
    }
    fun merge(other: ContributorSketch): ContributorSketch {
        val a=bytes(); val b=other.bytes()
        return ContributorSketch(Base64.getEncoder().encodeToString(ByteArray(512) { (a[it].toInt() or b[it].toInt()).toByte() }))
    }
    val lowerBound get() = bytes().sumOf { Integer.bitCount(it.toInt() and 255) }
}
