package com.fadetechs.conviene.core

data class ScreenText(val text: String, val top: Int = 0, val left: Int = 0, val viewId: String? = null, val right: Int? = null, val bottom: Int? = null, val interactionBounds: ScreenBounds? = null) {
    val bounds: ScreenBounds? get() = if(right != null && bottom != null && right > left && bottom > top) ScreenBounds(left, top, right, bottom) else null
}

/** Conservative adapters: unknown layouts return no offer instead of a guessed price. */
class OfferParser {
    private val distance = Regex("(\\d+(?:[.,]\\d+)?)\\s*(km|metros|mts|m)\\b", RegexOption.IGNORE_CASE)
    private val duration = Regex("(?:(\\d+)\\s*h(?:oras?)?\\s*)?(\\d+)\\s*min(?:utos|s)?\\b", RegexOption.IGNORE_CASE)
    private val hours = Regex("(\\d+)\\s*h(?:oras?)?\\b", RegexOption.IGNORE_CASE)
    private val price = Regex("(?:MX\\$|CLP\\s*\\$?|MXN\\s*\\$?|\\$)\\s*([0-9][0-9.,]*)", RegexOption.IGNORE_CASE)
    private val didiSupplement = Regex("${price.pattern}\\s+de\\s+tarifa\\s+(?:base\\s+din[aá]mica|m[aá]s\\s+r[aá]pido)\\b", RegexOption.IGNORE_CASE)
    private val didiLeg = Regex("(?<time>(?:\\d+\\s*h(?:oras?)?\\s*)?\\d+\\s*min(?:utos|s)?)\\s*\\(?\\s*(?<km>\\d+(?:[.,]\\d+)?)\\s*(?<unit>km|metros|mts|m)\\b\\s*\\)?", RegexOption.IGNORE_CASE)
    private val negotiationHeader = Regex("\\bpon\\s+tu\\s+precio(?:\\s+nuevo)?\\b", RegexOption.IGNORE_CASE)
    private val expressHeader = Regex("^Express(?:\\s+.*)?$", RegexOption.IGNORE_CASE)
    private fun isHeader(text: String) = negotiationHeader.containsMatchIn(text) || expressHeader.matches(text.trim())
    private val unavailable = Regex("otro conductor acept[oó]|viaje (?:cancelado|no disponible)|solicitud (?:cancelada|expirada)", RegexOption.IGNORE_CASE)
    private val acceptFare = Regex("\\baceptar\\s*${price.pattern}", RegexOption.IGNORE_CASE)
    private val uberHeader = Regex("\\bUber\\s*X\\b", RegexOption.IGNORE_CASE)
    private val uberAction = Regex("\\b(?:me\\s+interesa|aceptar|accept)\\b", RegexOption.IGNORE_CASE)
    private val uberRateSuffix = Regex("^\\s*(?:/|por\\s+)\\s*(?:km|h|hora)\\b", RegexOption.IGNORE_CASE)
    private val uberLeg = Regex("(?:(?<hours>\\d+)\\s*h(?:oras?)?\\s*)?(?<minutes>\\d+)\\s*min(?:utos|s)?\\s*\\(?\\s*(?<distance>\\d+(?:[.,]\\d+)?)\\s*(?<unit>km|metros|mts|m)\\b\\s*\\)?", RegexOption.IGNORE_CASE)
    private val uberIdle = Regex("\\best[aá]s\\s+conectado\\b", RegexOption.IGNORE_CASE)
    fun hasUnavailableOffer(nodes: List<ScreenText>) = nodes.any { unavailable.containsMatchIn(it.text) }
    fun isUberIdleScreen(nodes: List<ScreenText>) = nodes.any { uberIdle.containsMatchIn(it.text) } &&
        nodes.none { uberHeader.containsMatchIn(it.text) || uberAction.containsMatchIn(it.text) }

    fun parse(platform: Platform, country: Country, nodes: List<ScreenText>): Offer? = parseOffers(platform, country, nodes).singleOrNull()?.offer

    fun parseOffers(platform: Platform, country: Country, nodes: List<ScreenText>): List<ScreenOffer> {
        if(platform == Platform.INDRIVE && country == Country.MX && InDriveParser.recognizes(nodes)) {
            return InDriveParser.parse(screenRows(InDriveParser.prepare(nodes))) { parseAmount(it, Country.MX) }
        }
        if(platform == Platform.UBER && country == Country.MX && nodes.any { uberHeader.containsMatchIn(it.text) }) {
            return parseUberMexico(nodes)
        }
        if(platform != Platform.DIDI || country != Country.MX || nodes.none { isHeader(it.text) }) {
            return listOfNotNull(parseSingle(platform, country, nodes)?.let { ScreenOffer(it) })
        }
        val leaves = nodes.filterNot { parent ->
            parent.text.length > 100 && isHeader(parent.text) && parent.bounds?.let { outer ->
                nodes.any { child -> child !== parent && child.text.length < 60 && isHeader(child.text) && child.bounds?.let { outer.contains(it.left, it.top) } == true }
            } == true
        }
        val rows = screenRows(leaves)
        val headers = rows.indices.filter { isHeader(rows[it].text) }
        val list = rows.any { it.text.contains("Centro de viajes", true) || it.text.contains("Elige un viaje", true) } || headers.size > 1
        // A parent containing several cards supplies no per-card coordinates. Require leaf rows/OCR.
        if(rows.any { negotiationHeader.findAll(it.text).count() > 1 }) return emptyList()
        return headers.mapIndexedNotNull { index, start ->
            val cardRows = rows.subList(start, headers.getOrNull(index + 1) ?: rows.size)
            if(cardRows.any { unavailable.containsMatchIn(it.text) }) return@mapIndexedNotNull null
            val express = expressHeader.matches(rows[start].text.trim())
            val positioned = cardRows.mapNotNull { it.bounds }
            val bounds = if(positioned.isNotEmpty()) ScreenBounds(positioned.minOf { it.left }, positioned.minOf { it.top }, positioned.maxOf { it.right }, positioned.maxOf { it.bottom }) else null
            if(list && bounds == null) return@mapIndexedNotNull null
            val accepted = cardRows.flatMap { row -> acceptFare.findAll(row.text).mapNotNull { price.find(it.value)?.groupValues?.get(1)?.let { raw -> parseAmount(raw, country) } }.toList() }.distinct()
            if(accepted.size > 1) return@mapIndexedNotNull null
            val firstLeg = cardRows.indexOfFirst { didiLeg.containsMatchIn(it.text) }
            val fallback = if((list || express) && accepted.isEmpty() && cardRows.none { Regex("\\baceptar\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.text) } && firstLeg > 0) {
                if(express) {
                    // Total precedes included components in the observed Express layout.
                    cardRows.take(firstLeg).firstNotNullOfOrNull { row -> price.find(row.text)?.groupValues?.get(1)?.let { parseAmount(it, country) } }
                } else cardRows.take(firstLeg).flatMap { price.findAll(it.text).mapNotNull { amount -> parseAmount(amount.groupValues[1], country) }.toList() }.distinct().singleOrNull()
            } else null
            val fare = accepted.singleOrNull() ?: fallback ?: return@mapIndexedNotNull null
            val offer = didiOffer(cardRows.joinToString(" ") { it.text }, fare) ?: return@mapIndexedNotNull null
            ScreenOffer(offer, bounds)
        }
    }

    /** Observed UberX MX radar/normal request: fare, informational rate, pickup, then trip. */
    private fun parseUberMexico(nodes: List<ScreenText>): List<ScreenOffer> {
        val leaves = nodes.filterNot { parent ->
            parent.text.length > 100 && uberHeader.containsMatchIn(parent.text) && parent.bounds?.let { outer ->
                nodes.any { child -> child !== parent && child.text.length < 60 && uberHeader.containsMatchIn(child.text) &&
                    child.bounds?.let { outer.contains(it.left, it.top) } == true }
            } == true
        }
        val rows = screenRows(leaves)
        if(rows.any { uberHeader.findAll(it.text).count() > 1 }) return emptyList()
        val headers = rows.indices.filter { uberHeader.containsMatchIn(rows[it].text) }
        return headers.mapIndexedNotNull { index, start ->
            val cardRows = rows.subList(start, headers.getOrNull(index + 1) ?: rows.size)
            val text = cardRows.joinToString(" ") { it.text }
            if(!uberAction.containsMatchIn(text) || unavailable.containsMatchIn(text)) return@mapIndexedNotNull null
            val fares = cardRows.flatMap { row ->
                price.findAll(row.text).filterNot { match ->
                    uberRateSuffix.containsMatchIn(row.text.substring(match.range.last + 1))
                }.mapNotNull { parseAmount(it.groupValues[1], Country.MX) }.toList()
            }.distinct()
            // An estimated $/km is never a second fare, added income or a substitute for a missing leg.
            val fare = fares.singleOrNull() ?: return@mapIndexedNotNull null
            val legs = uberLeg.findAll(text).toList()
            if(legs.isEmpty() || legs.size > 2) return@mapIndexedNotNull null
            val bounds = cardRows.mapNotNull { it.bounds }.takeIf { it.isNotEmpty() }?.let { positioned ->
                ScreenBounds(positioned.minOf { it.left }, positioned.minOf { it.top }, positioned.maxOf { it.right }, positioned.maxOf { it.bottom })
            }
            if(headers.size > 1 && bounds == null) return@mapIndexedNotNull null
            fun km(index: Int) = legs[index].let { leg ->
                val number = leg.groups["distance"]!!.value.replace(',', '.').toDouble()
                if(leg.groups["unit"]!!.value.equals("km", true)) number else number / 1000
            }
            fun minutes(index: Int) = legs[index].let { leg ->
                (leg.groups["hours"]?.value?.toDouble() ?: 0.0) * 60 + leg.groups["minutes"]!!.value.toDouble()
            }
            // One visible row could describe either leg. Keep the evaluation unknown in that case.
            ScreenOffer(Offer(platform = Platform.UBER, country = Country.MX, fare = fare,
                pickupKm = if(legs.size == 2) km(0) else null, tripKm = if(legs.size == 2) km(1) else null,
                pickupMinutes = if(legs.size == 2) minutes(0) else null, tripMinutes = if(legs.size == 2) minutes(1) else null), bounds)
        }
    }

    /** Join only same-height fragments, so an amount below Aceptar cannot become its price. */
    private fun screenRows(nodes: List<ScreenText>): List<ScreenText> {
        val rows = mutableListOf<ScreenText>()
        val ordered = nodes.distinctBy { listOf(it.text.trim(), it.top, it.left) }.sortedWith(compareBy<ScreenText> { it.top }.thenBy { it.left })
        for(node in ordered) {
            val lines = node.text.lineSequence().map { it.trim().replace('\u00a0', ' ') }.filter { it.isNotBlank() }.toList()
            for(line in lines) {
                val item = if(lines.size == 1) node.copy(text = line) else ScreenText(line)
                val rect = item.bounds
                val rowIndex = if(rect == null) -1 else rows.indexOfLast { existing -> existing.bounds?.let { old ->
                    minOf(old.bottom, rect.bottom) - maxOf(old.top, rect.top) >= minOf(old.height, rect.height) / 2 &&
                        maxOf(old.height, rect.height) <= minOf(old.height, rect.height) * 2 && rect.left >= old.left
                } == true }
                if(rowIndex < 0) rows += item else {
                    val previous = rows[rowIndex]; val old = previous.bounds!!
                    if(previous.text != item.text) rows[rowIndex] = previous.copy(text = previous.text + " " + item.text,
                        left = minOf(old.left, rect!!.left), top = minOf(old.top, rect.top), right = maxOf(old.right, rect.right), bottom = maxOf(old.bottom, rect.bottom))
                }
            }
        }
        return rows
    }

    private fun parseSingle(platform: Platform, country: Country, nodes: List<ScreenText>): Offer? {
        if (country == Country.CL && platform == Platform.DIDI) return null
        val lines = nodes.sortedWith(compareBy<ScreenText> { it.top }.thenBy { it.left })
            .distinctBy { Triple(it.text.trim(), it.top, it.left) }.map { it.text.trim() }.filter { it.isNotBlank() }
        val triggers = when (platform) {
            Platform.UBER -> listOf("aceptar", "accept", "exclusivo", "solicitud")
            Platform.DIDI -> listOf("aceptar", "confirmar", "solicitud")
            Platform.INDRIVE -> listOf("aceptar", "ofertar", "contraoferta")
        }
        val actionable = if(platform == Platform.UBER) lines.any { uberAction.containsMatchIn(it) }
            else lines.any { text -> triggers.any { text.contains(it, true) } }
        if (!actionable) return null
        if (lines.any { unavailable.containsMatchIn(it) }) return null
        val card = lines.joinToString(" ").replace(Regex("\\s+"), " ")
        if(platform == Platform.DIDI && country == Country.MX &&
            (didiSupplement.containsMatchIn(card) || card.contains("Tarjeta bancaria verificada", true))) {
            return parseDidiMexico(card)
        }
        val fareLines = lines.filterNot { it.contains("saldo", true) || it.contains("bono", true) || it.contains("propina", true) || it.contains("peaje", true) }
        val candidates = fareLines.flatMap { line -> price.findAll(line).mapNotNull { parseAmount(it.groupValues[1], country) }.toList() }.distinct()
        if (candidates.size != 1) return null
        data class Segment(val km: Double?, val minutes: Double?, val pickup: Boolean)
        val segments = lines.mapNotNull { line ->
            val distances = distance.findAll(line).toList()
            val times = duration.findAll(line).toList()
            // Multiple segments on one unlabelled line cannot safely be associated.
            if (distances.size > 1 || times.size > 1) return@mapNotNull null
            val km = distances.firstOrNull()?.let { it.groupValues[1].replace(',', '.').toDoubleOrNull()?.let { n -> if (it.groupValues[2].lowercase() == "km") n else n / 1000 } }
            val minutes = times.firstOrNull()?.let { (it.groupValues[1].toDoubleOrNull() ?: 0.0) * 60 + it.groupValues[2].toDouble() }
                ?: hours.find(line)?.groupValues?.get(1)?.toDouble()?.times(60)
            if (km == null && minutes == null) null else Segment(km, minutes,
                listOf("recog", "pasajero", "buscar", "pickup", "llegada").any { line.contains(it, true) })
        }
        val pickup = segments.singleOrNull { it.pickup }
        val trip = segments.filterNot { it.pickup }.singleOrNull()
        // Outside the explicit UberX card layout, map incentives and ETA bubbles are not offers.
        if(platform == Platform.UBER && (pickup?.km == null || pickup.minutes == null || trip?.km == null || trip.minutes == null)) return null
        if (segments.isEmpty()) return null
        return Offer(platform = platform, country = country, fare = candidates.single(),
            pickupKm = pickup?.km, pickupMinutes = pickup?.minutes, tripKm = trip?.km, tripMinutes = trip?.minutes)
    }
    /** Observed MX DiDi card: main fare, included surcharge, then pickup and destination rows. */
    private fun parseDidiMexico(card: String): Offer? {
        if(!Regex("\\b(?:aceptar|confirmar)\\b", RegexOption.IGNORE_CASE).containsMatchIn(card)) return null
        // The surcharge is a breakdown of the displayed fare, never a second income or added bonus.
        val fareText = didiSupplement.replace(card, " ")
        val fares = price.findAll(fareText).mapNotNull { parseAmount(it.groupValues[1], Country.MX) }.distinct().toList()
        if(fares.size != 1) return null
        return didiOffer(card, fares.single())
    }
    private fun didiOffer(card: String, fare: java.math.BigDecimal): Offer? {
        val legs = didiLeg.findAll(card).toList()
        if(legs.size > 2) return null
        fun km(index: Int): Double? = legs.getOrNull(index)?.let { leg ->
            val value = leg.groups["km"]!!.value.replace(',', '.').toDoubleOrNull() ?: return@let null
            if(leg.groups["unit"]!!.value.equals("km", true)) value else value / 1000
        }
        fun minutes(index: Int): Double? = legs.getOrNull(index)?.let { leg ->
            duration.find(leg.groups["time"]!!.value)?.let { (it.groupValues[1].toDoubleOrNull() ?: 0.0) * 60 + it.groupValues[2].toDouble() }
        }
        // A single surviving row could be either leg. Do not manufacture the missing one.
        return Offer(platform = Platform.DIDI, country = Country.MX, fare = fare,
            pickupKm = if(legs.size == 2) km(0) else null, pickupMinutes = if(legs.size == 2) minutes(0) else null,
            tripKm = if(legs.size == 2) km(1) else null, tripMinutes = if(legs.size == 2) minutes(1) else null)
    }
    fun parseAmount(raw: String, country: Country): java.math.BigDecimal? {
        val text = raw.trim().trimEnd('.', ',')
        val pattern = if (country == Country.MX) Regex("(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?")
            else Regex("(?:\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,\\d{1,2})?")
        if (!pattern.matches(text)) return null
        return (if (country == Country.MX) text.replace(",", "") else text.replace(".", "").replace(',', '.')).toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    }
}
