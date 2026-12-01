package com.fadetechs.conviene.core

import java.math.BigDecimal

/** Observed MX list: optional payment/type pills, MXN fare, pickup km, then destination km. */
internal object InDriveParser {
    private val fare = Regex("\\bMXN\\s*\\$?\\s*([0-9][0-9.,]*)", RegexOption.IGNORE_CASE)
    private val header = Regex("^(?:(?:SPEI|Efectivo|Tarjeta)\\s*)?(Viaje\\+?|Repartidor)$", RegexOption.IGNORE_CASE)
    private val distance = Regex("(\\d+(?:[.,]\\d+)?)\\s*(km|metros|mts|m)\\b", RegexOption.IGNORE_CASE)
    private val payment = Regex("\\b(SPEI|Efectivo|Tarjeta)\\b", RegexOption.IGNORE_CASE)
    private val paymentPrefix = Regex("^(SPEI|Efectivo|Tarjeta)", RegexOption.IGNORE_CASE)
    private fun footer(text: String) = text.contains("Solicitudes de viaje", true) || text.trim().equals("Desempeño", true) || text.trim().equals("Cartera", true)

    fun recognizes(nodes: List<ScreenText>) = nodes.any { fare.containsMatchIn(it.text) || it.text.trim().equals("MXN", true) } &&
        nodes.any { header.matches(it.text.trim()) }

    fun prepare(nodes: List<ScreenText>): List<ScreenText> {
        val leaves = nodes.filterNot { parent ->
            fare.containsMatchIn(parent.text) && parent.bounds?.let { outer -> nodes.any { child ->
                child !== parent && child.text.length < 50 && (fare.containsMatchIn(child.text) || child.text.trim().equals("MXN", true)) &&
                    child.bounds?.let { outer.contains(it.left, it.top) && outer.height > it.height * 2 } == true
            } } == true
        }.toMutableList()
        // Accessibility may split the small currency label from the much larger digits.
        for(currency in leaves.toList().filter { it.text.trim().equals("MXN", true) }) {
            val a = currency.bounds ?: continue
            val digits = leaves.filter { item -> item !== currency && Regex("^[0-9][0-9.,]*$").matches(item.text.trim()) && item.bounds?.let { b ->
                b.left >= a.right && b.left - a.right < maxOf(a.height, b.height) * 2 &&
                    kotlin.math.abs(a.bottom - b.bottom) < maxOf(a.height, b.height) / 2
            } == true }.singleOrNull() ?: continue
            val b = digits.bounds!!
            leaves.remove(currency); leaves.remove(digits)
            leaves += ScreenText("MXN ${digits.text.trim()}", minOf(a.top, b.top), a.left, right = b.right, bottom = maxOf(a.bottom, b.bottom))
        }
        return leaves
    }

    fun parse(rows: List<ScreenText>, amount: (String) -> BigDecimal?): List<ScreenOffer> {
        if(rows.any { fare.findAll(it.text).count() > 1 }) return emptyList()
        val prices = rows.indices.filter { fare.containsMatchIn(rows[it].text) }
        val headers = rows.indices.filter { header.matches(rows[it].text.trim()) }
        return prices.mapIndexedNotNull { index, priceIndex ->
            val previousPrice = prices.getOrNull(index - 1) ?: -1
            val start = headers.lastOrNull { it > previousPrice && it < priceIndex } ?: priceIndex
            val nextPrice = prices.getOrNull(index + 1) ?: rows.size
            val end = minOf(headers.firstOrNull { it > priceIndex } ?: rows.size, nextPrice,
                rows.indices.firstOrNull { it > priceIndex && footer(rows[it].text) } ?: rows.size)
            val card = rows.subList(start, end)
            val fareValue = fare.find(rows[priceIndex].text)?.groupValues?.get(1)?.let(amount) ?: return@mapIndexedNotNull null
            val legs = card.flatMap { distance.findAll(it.text).toList() }
            if(legs.isEmpty() || legs.size > 2) return@mapIndexedNotNull null
            val positioned = card.mapNotNull { it.bounds }
            if(prices.size > 1 && positioned.isEmpty()) return@mapIndexedNotNull null
            val bounds = positioned.takeIf { it.isNotEmpty() }?.let { ScreenBounds(it.minOf { b -> b.left }, it.minOf { b -> b.top }, it.maxOf { b -> b.right }, it.maxOf { b -> b.bottom }) }
            // Payment evidence belongs above the route, not in addresses or passenger comments.
            val firstLeg = card.indexOfFirst { distance.containsMatchIn(it.text) }
            val paymentNames = card.take(firstLeg).flatMap { row -> payment.findAll(row.text).map { it.value }.toList() +
                listOfNotNull(if(header.matches(row.text.trim())) paymentPrefix.find(row.text.trim())?.value else null) }
            val payments = paymentNames.map { name -> when(name.lowercase()) {
                "efectivo" -> PaymentMethod.CASH; "tarjeta" -> PaymentMethod.CARD; else -> PaymentMethod.SPEI
            } }.distinct()
            val kind = card.firstNotNullOfOrNull { row -> header.matchEntire(row.text.trim())?.groupValues?.get(1) }?.lowercase()
            val service = when(kind) { "viaje" -> ServiceType.RIDE; "viaje+" -> ServiceType.RIDE_PLUS; "repartidor" -> ServiceType.DELIVERY; else -> ServiceType.UNKNOWN }
            fun km(index: Int) = legs[index].let { leg ->
                val n = leg.groupValues[1].replace(',', '.').toDouble()
                if(leg.groupValues[2].equals("km", true)) n else n / 1000
            }
            ScreenOffer(Offer(platform = Platform.INDRIVE, country = Country.MX, fare = fareValue,
                pickupKm = if(legs.size == 2) km(0) else null, tripKm = if(legs.size == 2) km(1) else null,
                pickupMinutes = null, tripMinutes = null, paymentMethod = payments.singleOrNull() ?: PaymentMethod.UNKNOWN, serviceType = service), bounds)
        }
    }
}
