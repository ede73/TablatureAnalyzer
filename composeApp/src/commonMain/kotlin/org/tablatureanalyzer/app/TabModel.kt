package org.tablatureanalyzer.app

/** One simultaneous position in the tab. Legacy length codes are 1..12; null means default/unspecified. */
data class TabEvent(
    val frets: List<Int?>,
    val actions: List<Char?> = List(frets.size) { null },
    val barAfter: Boolean = false,
    val lengthCodes: List<Int?> = List(frets.size) { null },
    /** MusicXML duration units, using the containing document's divisions per quarter. */
    val durationUnits: List<Int?> = List(frets.size) { null },
    /** When set, this position plays/renders as one rest; frets remain as the reversible source note. */
    val restDurationUnits: Int? = null,
    /** Repeat begins immediately before this event. */
    val repeatStartBefore: Boolean = false,
    /** Repeat ends at this event's following bar line. */
    val repeatEndAfter: Boolean = false,
    val repeatCount: Int = 2
)
data class TabTempoChange(val eventIndex: Int, val beatsPerMinute: Int)
data class TabTimeSignatureChange(val eventIndex: Int, val beats: Int, val beatType: Int)
/** One independently playable score part. Events on different parts share event-index timing. */
data class TabPart(
    val id: String,
    val name: String,
    val tuning: List<Int>,
    val events: List<TabEvent>,
    /** General MIDI program number, zero-based. */
    val midiProgram: Int = 24,
    val divisions: Int = 480,
    val tempoChanges: List<TabTempoChange> = listOf(TabTempoChange(0, 120)),
    val timeSignatures: List<TabTimeSignatureChange> = listOf(TabTimeSignatureChange(0, 4, 4)),
    val isPercussion: Boolean = false
)

enum class TabInstrumentPreset(
    val displayName: String,
    val tuning: List<Int>,
    val midiProgram: Int,
    val isPercussion: Boolean = false,
    val stringLabels: List<String>? = null
) {
    GUITAR("Guitar", listOf(64, 59, 55, 50, 45, 40), 24),
    BASS("Bass", listOf(43, 38, 33, 28), 33),
    DRUM_KIT("Drum kit", listOf(51, 49, 46, 42, 38, 36), 0, true, listOf("Ride", "Crash", "Open HH", "Hi-hat", "Snare", "Kick"))
}

/**
 * A score with a currently visible/editable part and any other synchronized parts.
 * The convenience properties preserve the original single-part editing API.
 */
data class TabDocument(
    val activePart: TabPart,
    val otherParts: List<TabPart>,
    private val partOrder: List<String> = listOf(activePart.id) + otherParts.map { it.id }
) {
    constructor(
        tuning: List<Int>,
        events: List<TabEvent>,
        divisions: Int = 480,
        tempoChanges: List<TabTempoChange> = listOf(TabTempoChange(0, 120)),
        timeSignatures: List<TabTimeSignatureChange> = listOf(TabTimeSignatureChange(0, 4, 4))
    ) : this(
        TabPart("part-1", "Guitar", tuning, events, 24, divisions, tempoChanges, timeSignatures),
        emptyList()
    )

    val parts: List<TabPart> get() {
        val byId = (listOf(activePart) + otherParts).associateBy { it.id }
        return partOrder.mapNotNull(byId::get) + (listOf(activePart) + otherParts).filter { it.id !in partOrder }
    }
    val tuning: List<Int> get() = activePart.tuning
    val events: List<TabEvent> get() = activePart.events
    val divisions: Int get() = activePart.divisions
    val tempoChanges: List<TabTempoChange> get() = activePart.tempoChanges
    val timeSignatures: List<TabTimeSignatureChange> get() = activePart.timeSignatures

    /** Keeps existing note-edit operations scoped to the visible part. */
    fun copy(
        tuning: List<Int> = this.tuning,
        events: List<TabEvent> = this.events,
        divisions: Int = this.divisions,
        tempoChanges: List<TabTempoChange> = this.tempoChanges,
        timeSignatures: List<TabTimeSignatureChange> = this.timeSignatures
    ): TabDocument = copy(activePart = activePart.copy(
        tuning = tuning,
        events = events,
        divisions = divisions,
        tempoChanges = tempoChanges,
        timeSignatures = timeSignatures
    ), otherParts = otherParts, partOrder = partOrder)

    fun selectPart(partId: String): TabDocument {
        val allParts = parts
        val selected = allParts.firstOrNull { it.id == partId } ?: return this
        return TabDocument(selected, allParts.filterNot { it.id == partId }, partOrder)
    }

    fun updatePart(partId: String, transform: (TabPart) -> TabPart): TabDocument {
        val changed = parts.map { part -> if (part.id == partId) transform(part) else part }
        val selected = changed.firstOrNull { it.id == activePart.id } ?: return this
        return TabDocument(selected, changed.filterNot { it.id == selected.id }, partOrder)
    }

    fun addInstrument(preset: TabInstrumentPreset): TabDocument {
        val existingNames = parts.map { it.name }.toSet()
        val baseName = preset.displayName
        val name = if (baseName !in existingNames) baseName else generateSequence(2) { it + 1 }
            .map { "$baseName $it" }.first { it !in existingNames }
        val id = generateSequence(parts.size + 1) { it + 1 }.map { "part-$it" }.first { candidate -> parts.none { it.id == candidate } }
        val alignedEvents = activePart.events.map { source ->
            val duration = if (source.restDurationUnits != null) source.restDurationUnits else source.frets.indices.mapNotNull { string ->
                if (source.frets[string] == null) null
                else source.durationUnits.getOrNull(string)
                    ?: source.lengthCodes.getOrNull(string)?.let { durationUnitsForLengthCode(it, activePart.divisions) }
                    ?: activePart.divisions
            }.maxOrNull() ?: activePart.divisions
            TabEvent(
                frets = List(preset.tuning.size) { null },
                barAfter = source.barAfter,
                durationUnits = List(preset.tuning.size) { duration },
                repeatStartBefore = source.repeatStartBefore,
                repeatEndAfter = source.repeatEndAfter,
                repeatCount = source.repeatCount
            )
        }
        val newPart = TabPart(
            id = id,
            name = name,
            tuning = preset.tuning,
            events = alignedEvents,
            midiProgram = preset.midiProgram,
            divisions = activePart.divisions,
            tempoChanges = activePart.tempoChanges,
            timeSignatures = activePart.timeSignatures,
            isPercussion = preset.isPercussion
        )
        return fromParts(parts + newPart, newPart.id)
    }

    fun withTempoChanges(changes: List<TabTempoChange>): TabDocument = fromParts(
        parts.map { it.copy(tempoChanges = changes) }, activePart.id
    )

    companion object {
        fun fromParts(parts: List<TabPart>, activePartId: String = parts.firstOrNull()?.id.orEmpty()): TabDocument {
            require(parts.isNotEmpty()) { "A score needs at least one part." }
            require(parts.map { it.id }.distinct().size == parts.size) { "Score part IDs must be unique." }
            val active = parts.firstOrNull { it.id == activePartId } ?: parts.first()
            return TabDocument(active, parts.filterNot { it.id == active.id }, parts.map { it.id })
        }
    }
}

object TabCodec {
    private val defaultTuning = listOf(64, 59, 55, 50, 45, 40)

    fun parse(source: ByteArray): TabDocument =
        if (source.size >= 4 && source[0] == 'p'.code.toByte() && source[1] == 't'.code.toByte() && source[2] == 'a'.code.toByte() && source[3] == 'b'.code.toByte()) {
            PowerTabV4Codec.parse(source)
        } else {
            parse(source.decodeToString())
        }

    fun parse(source: String): TabDocument =
        if (source.contains("<score-partwise") || source.contains(":score-partwise")) MusicXmlCodec.parse(source)
        else if (source.lineSequence().firstOrNull()?.trim()?.startsWith("#Internalstatesavefile ") == true) parseInternal(source)
        else parseAsciiTab(source)

    /** Imports the original application's lossless, editable text format. */
    fun parseInternal(source: String): TabDocument {
        if (source.lineSequence().firstOrNull()?.trim() in setOf("#Internalstatesavefile 0.4", "#Internalstatesavefile 0.5")) {
            return parseMultiPartInternal(source)
        }
        return parseSinglePartInternal(source)
    }

    private fun parseMultiPartInternal(source: String): TabDocument {
        val parts = mutableListOf<TabPart>()
        var activePartId: String? = null
        var currentMetadata: List<String>? = null
        var currentContent = mutableListOf<String>()

        fun finishPart() {
            val metadata = currentMetadata ?: return
            val decoded = metadata.map(::decodeProjectField)
            require(decoded.size in 3..4) { "Invalid editable-project part header." }
            val id = decoded[0]
            val name = decoded[1]
            val midiProgram = decoded[2].toIntOrNull()?.coerceIn(0, 127) ?: 24
            val legacySource = buildString {
                appendLine("#Internalstatesavefile 0.3")
                currentContent.forEach(::appendLine)
            }
            val parsed = parseSinglePartInternal(legacySource).activePart
            parts += parsed.copy(id = id, name = name, midiProgram = midiProgram, isPercussion = decoded.getOrNull(3)?.toBooleanStrictOrNull() ?: false)
            currentMetadata = null
            currentContent = mutableListOf()
        }

        source.lineSequence().drop(1).forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("#active ") -> activePartId = decodeProjectField(line.substringAfter(' '))
                line.startsWith("#part ") -> {
                    finishPart()
                    currentMetadata = line.substringAfter(' ').split('\t')
                }
                line == "#endpart" -> finishPart()
                currentMetadata != null -> currentContent += line
            }
        }
        finishPart()
        require(parts.isNotEmpty()) { "The editable project contains no score parts." }
        return TabDocument.fromParts(parts, activePartId ?: parts.first().id)
    }

    private fun parseSinglePartInternal(source: String): TabDocument {
        var strings = 6
        var tuning = defaultTuning
        var divisions = 480
        val tempos = mutableListOf<TabTempoChange>()
        val signatures = mutableListOf<TabTimeSignatureChange>()
        val events = mutableListOf<TabEvent>()
        var barPending = false
        var headerComplete = false
        for (raw in source.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line == "#Internalstatesavefile 0.1" -> Unit
                line.startsWith("#strings") -> {
                    strings = line.substringAfter("#strings").trim().toIntOrNull()?.coerceIn(1, 12) ?: strings
                    if (tuning.size != strings) tuning = List(strings) { tuning.getOrElse(it) { 0 } }
                }
                line.startsWith("#tuning") -> {
                    val parsed = line.substringAfter("#tuning").trim().split(',').mapNotNull { it.trim().toIntOrNull() }
                    if (parsed.isNotEmpty()) {
                        tuning = parsed
                        strings = parsed.size
                    }
                    headerComplete = true
                }
                line.startsWith("#divisions ") -> divisions = line.substringAfter(' ').toIntOrNull()?.coerceAtLeast(1) ?: divisions
                line.startsWith("#tempo ") -> line.substringAfter(' ').split(',').mapNotNull(String::toIntOrNull).takeIf { it.size >= 2 }?.let {
                    tempos += TabTempoChange(it[0].coerceAtLeast(0), it[1].coerceIn(1, 1000))
                }
                line.startsWith("#time ") -> line.substringAfter(' ').split(',').mapNotNull(String::toIntOrNull).takeIf { it.size >= 3 }?.let {
                    signatures += TabTimeSignatureChange(it[0].coerceAtLeast(0), it[1].coerceAtLeast(1), it[2].coerceAtLeast(1))
                }
                line == "#bar" -> {
                    if (events.isNotEmpty()) events[events.lastIndex] = events.last().copy(barAfter = true)
                    else barPending = true
                }
                line == "#event" -> {
                    events += TabEvent(List(strings) { null }, barAfter = barPending)
                    barPending = false
                }
                line.startsWith("#rest ") -> {
                    val values = line.substringAfter(' ').split(',').mapNotNull(String::toIntOrNull)
                    if (values.size >= 2 && values[0] in events.indices) {
                        val index = values[0]
                        events[index] = events[index].copy(restDurationUnits = values[1].coerceAtLeast(1))
                    }
                }
                line.startsWith("#slot-duration ") -> {
                    val values = line.substringAfter(' ').split(',').mapNotNull(String::toIntOrNull)
                    if (values.size >= 2 && values[0] in events.indices) {
                        val index = values[0]
                        events[index] = events[index].copy(durationUnits = List(strings) { values[1].coerceAtLeast(1) })
                    }
                }
                line.startsWith("#repeat-start ") -> {
                    val index = line.substringAfter(' ').toIntOrNull()
                    if (index != null && index in events.indices) {
                        events[index] = events[index].copy(repeatStartBefore = true)
                    }
                }
                line.startsWith("#repeat-end ") -> {
                    val values = line.substringAfter(' ').split(',').mapNotNull(String::toIntOrNull)
                    if (values.size >= 2 && values[0] in events.indices) {
                        val index = values[0]
                        events[index] = events[index].copy(barAfter = true, repeatEndAfter = true, repeatCount = values[1].coerceIn(2, 16))
                    }
                }
                line.startsWith("#") -> Unit // Preserve compatibility with legacy remarks/directives.
                !headerComplete -> Unit
                else -> {
                    val frets = MutableList<Int?>(strings) { null }
                    val actions = MutableList<Char?>(strings) { null }
                    val lengths = MutableList<Int?>(strings) { null }
                    val durations = MutableList<Int?>(strings) { null }
                    line.split('+').filter(String::isNotBlank).forEach { token ->
                        val fields = token.split(',')
                        if (fields.size >= 4) {
                            val fret = fields[0].trim().toIntOrNull()
                            val string = fields[1].trim().toIntOrNull()
                            val length = fields[2].trim().toIntOrNull()
                            if (fret != null && string != null && string in 0 until strings) {
                                frets[string] = fret
                                lengths[string] = length?.takeIf { it in 1..12 }
                                actions[string] = fields[3].trim().firstOrNull()?.takeUnless { it == '-' }
                                durations[string] = fields.getOrNull(4)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
                            }
                        }
                    }
                    events += TabEvent(frets, actions, barPending, lengths, durations)
                    barPending = false
                }
            }
        }
        if (barPending && events.isNotEmpty()) events[events.lastIndex] = events.last().copy(barAfter = true)
        return TabDocument(tuning, events, divisions, tempos.ifEmpty { listOf(TabTempoChange(0, 120)) }, signatures.ifEmpty { listOf(TabTimeSignatureChange(0, 4, 4)) })
    }

    private fun parseAsciiTab(source: String): TabDocument {
        val lines = source.lines()
        var strings = 6
        var tuning = defaultTuning
        var transpose = 0
        val groups = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var pendingBar = false
        for (raw in lines) {
            val line = raw.trimEnd()
            if (line.startsWith("#strings ")) {
                strings = line.substringAfter(' ').toIntOrNull()?.coerceIn(1, 12) ?: strings
                continue
            }
            if (line.startsWith("#tuning")) {
                val values = line.substringAfter("#tuning").trim().split(',', ' ', '\t').filter(String::isNotBlank).mapNotNull(String::toIntOrNull)
                if (values.isNotEmpty()) { tuning = values; strings = values.size }
                continue
            }
            if (line.startsWith("#transpose ")) { transpose = line.substringAfter(' ').toIntOrNull() ?: 0; continue }
            if (line.startsWith("#bar")) { pendingBar = true; continue }
            if (line.startsWith('#') || line.isBlank()) continue
            if ('-' !in line && '|' !in line && line.none(Char::isDigit)) continue
            current += line
            if (current.size == strings) {
                groups += current.toList()
                current = mutableListOf()
            }
        }
        if (current.size == strings) groups += current.toList()
        val events = mutableListOf<TabEvent>()
        for (group in groups) {
            val width = group.maxOfOrNull(String::length) ?: 0
            var col = 0
            val pendingActions = MutableList<Char?>(strings) { null }
            while (col < width) {
                val frets = MutableList<Int?>(strings) { null }
                val actions = MutableList<Char?>(strings) { null }
                var bar = pendingBar
                pendingBar = false
                for (s in 0 until strings) {
                    val line = group.getOrElse(s) { "" }
                    if (col >= line.length) continue
                    if (line[col] == '|') bar = true
                    if (line[col].isAction() && (col == 0 || line[col - 1] == '-' || line[col - 1] == '.')) {
                        pendingActions[s] = line[col]
                    }
                    if (line[col].isDigit()) {
                        var end = col + 1
                        while (end < line.length && line[end].isDigit()) end++
                        frets[s] = line.substring(col, end).toIntOrNull()?.plus(transpose)
                        actions[s] = if (end < line.length && line[end].isAction()) line[end] else pendingActions[s]
                        pendingActions[s] = null
                        col = maxOf(col, end - 1)
                    }
                }
                if (frets.any { it != null } || bar) events += TabEvent(frets, actions, bar)
                col++
            }
        }
        return TabDocument(tuning, events)
    }

    /** Writes all parts so notes, instruments, timing and tuning survive an editable-project round trip. */
    fun encodeInternal(document: TabDocument): String = buildString {
        appendLine("#Internalstatesavefile 0.5")
        appendLine("#active ${encodeProjectField(document.activePart.id)}")
        document.parts.forEach { part ->
            appendLine("#part ${encodeProjectField(part.id)}\t${encodeProjectField(part.name)}\t${part.midiProgram.coerceIn(0, 127)}\t${part.isPercussion}")
            appendLine("#strings ${part.tuning.size}")
            appendLine("#tuning ${part.tuning.joinToString(",")}")
            appendLine("#divisions ${part.divisions.coerceAtLeast(1)}")
            part.tempoChanges.forEach { appendLine("#tempo ${it.eventIndex.coerceAtLeast(0)},${it.beatsPerMinute.coerceIn(1, 1000)}") }
            part.timeSignatures.forEach { appendLine("#time ${it.eventIndex.coerceAtLeast(0)},${it.beats.coerceAtLeast(1)},${it.beatType.coerceAtLeast(1)}") }
            part.events.forEachIndexed { eventIndex, event ->
                val notes = event.frets.mapIndexedNotNull { string, fret ->
                    fret?.let {
                        val action = event.actions.getOrNull(string)?.toString() ?: "-"
                        val duration = event.durationUnits.getOrNull(string) ?: -1234
                        "${it},${string},${event.lengthCodes.getOrNull(string) ?: -1234},$action,$duration"
                    }
                }
                if (notes.isEmpty()) appendLine("#event") else appendLine(notes.joinToString("+"))
                if (notes.isEmpty() && event.restDurationUnits == null) {
                    event.durationUnits.filterNotNull().maxOrNull()?.let { appendLine("#slot-duration $eventIndex,${it.coerceAtLeast(1)}") }
                }
                event.restDurationUnits?.let { appendLine("#rest $eventIndex,${it.coerceAtLeast(1)}") }
                if (event.repeatStartBefore) appendLine("#repeat-start $eventIndex")
                if (event.repeatEndAfter) appendLine("#repeat-end $eventIndex,${event.repeatCount.coerceIn(2, 16)}")
                if (event.barAfter) appendLine("#bar")
            }
            appendLine("#endpart")
        }
    }

    private fun encodeProjectField(value: String): String = value
        .replace("%", "%25")
        .replace("\t", "%09")
        .replace("\r", "%0D")
        .replace("\n", "%0A")

    private fun decodeProjectField(value: String): String = value
        .replace("%0A", "\n")
        .replace("%0D", "\r")
        .replace("%09", "\t")
        .replace("%25", "%")

    fun encode(document: TabDocument): String {
        val rows = MutableList(document.tuning.size) { StringBuilder() }
        document.events.forEach { event ->
            val tokens = event.frets.mapIndexed { string, fret ->
                if (event.restDurationUnits != null) "-" else fret?.toString()?.plus(event.actions.getOrNull(string) ?: "") ?: "-"
            }
            val tokenWidth = tokens.maxOfOrNull(String::length) ?: 1
            tokens.forEachIndexed { string, token -> rows[string].append(token.padEnd(tokenWidth, '-')) }
            if (event.barAfter) rows.forEach { it.append('|') }
        }
        return "#strings ${document.tuning.size}\n#tuning ${document.tuning.joinToString(",")}\n" + rows.mapIndexed { i, row ->
            val label = listOf("e", "B", "G", "D", "A", "E").getOrElse(i) { "S${i + 1}" }
            "$label|$row|"
        }.joinToString("\n")
    }
}

private fun Char.isAction(): Boolean = this in "sS/\\hHpPtT^~bB)vVrR"

/** Add a note at an event position, extending the tab with empty positions when needed. */
fun addNoteAt(
    document: TabDocument,
    eventIndex: Int,
    stringIndex: Int,
    fret: Int,
    lengthCode: Int? = null,
    insertAtNewEvent: Boolean = false,
): TabDocument {
    if (stringIndex !in document.tuning.indices || fret !in 0..36) return document
    val events = document.events.toMutableList()
    val index = eventIndex.coerceAtLeast(0)
    while (events.size <= index) events += TabEvent(List(document.tuning.size) { null })
    if (insertAtNewEvent && index < document.events.size) {
        val frets = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = fret }
        val lengths = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = lengthCode }
        events.add(index, TabEvent(frets, lengthCodes = lengths))
        return document.copy(events = events)
    }
    val existing = events[index]
    if (existing.restDurationUnits != null) {
        val frets = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = fret }
        val lengths = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = lengthCode }
        events[index] = existing.copy(
            frets = frets,
            actions = MutableList(document.tuning.size) { null },
            lengthCodes = lengths,
            durationUnits = MutableList(document.tuning.size) { null },
            restDurationUnits = null
        )
    } else if (existing.frets.getOrNull(stringIndex) == null) {
        val frets = existing.frets.toMutableList()
        val actions = existing.actions.toMutableList()
        val lengths = existing.lengthCodes.toMutableList()
        val durations = existing.durationUnits.toMutableList()
        frets[stringIndex] = fret
        actions[stringIndex] = null
        lengths[stringIndex] = lengthCode
        durations[stringIndex] = existing.durationUnits.getOrNull(stringIndex)
            ?: existing.durationUnits.filterNotNull().maxOrNull()
        events[index] = existing.copy(frets = frets, actions = actions, lengthCodes = lengths, durationUnits = durations, restDurationUnits = null)
    } else {
        val frets = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = fret }
        val lengths = MutableList<Int?>(document.tuning.size) { null }.also { it[stringIndex] = lengthCode }
        events.add(index, TabEvent(frets, lengthCodes = lengths))
    }
    return document.copy(events = events)
}

/** Map a live set of MIDI pitches to one playable simultaneous tab position. */
fun tabEventForPitches(tuning: List<Int>, pitches: List<Int>): TabEvent? {
    if (tuning.isEmpty() || pitches.isEmpty()) return null
    val frets = MutableList<Int?>(tuning.size) { null }
    pitches.distinct().sortedDescending().forEach { pitch ->
        val target = tuning.indices.asSequence()
            .filter { frets[it] == null }
            .map { string -> string to (pitch - tuning[string]) }
            .filter { (_, fret) -> fret in 0..24 }
            .minWithOrNull(compareBy<Pair<Int, Int>> { it.second }.thenBy { it.first })
        if (target != null) frets[target.first] = target.second
    }
    return frets.takeIf { it.any { fret -> fret != null } }?.let { TabEvent(it) }
}

/** Set the legacy duration code for a selected note. */
fun setNoteLengthAt(document: TabDocument, eventIndex: Int, stringIndex: Int, lengthCode: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (stringIndex !in event.frets.indices || event.frets[stringIndex] == null || lengthCode !in 1..12) return document
    val lengths = event.lengthCodes.toMutableList()
    val durations = event.durationUnits.toMutableList()
    lengths[stringIndex] = lengthCode
    durations[stringIndex] = null // The original code is authoritative; MusicXML duration is derived on export.
    return document.copy(events = document.events.toMutableList().also {
        it[eventIndex] = event.copy(lengthCodes = lengths, durationUnits = durations)
    })
}

/** Set a legacy duration on every selected note, preserving imported exact durations elsewhere. */
fun setNoteLengthsAt(document: TabDocument, positions: Set<NotePosition>, lengthCode: Int): TabDocument {
    if (lengthCode !in 1..12 || positions.isEmpty()) return document
    val events = document.events.toMutableList()
    positions.groupBy { it.eventIndex }.forEach { (eventIndex, selected) ->
        val event = events.getOrNull(eventIndex) ?: return@forEach
        val lengths = event.lengthCodes.toMutableList()
        val durations = event.durationUnits.toMutableList()
        selected.forEach { position ->
            if (position.stringIndex in event.frets.indices && event.frets[position.stringIndex] != null) {
                lengths[position.stringIndex] = lengthCode
                durations[position.stringIndex] = null // Chosen legacy value takes precedence over imported exact units.
            }
        }
        events[eventIndex] = event.copy(lengthCodes = lengths, durationUnits = durations)
    }
    return document.copy(events = events)
}

/** Mark each selected event position as one musical rest, preserving notes so the toggle can restore them. */
fun convertEventsToRests(document: TabDocument, eventIndices: Set<Int>): TabDocument {
    if (eventIndices.isEmpty()) return document
    val events = document.events.toMutableList()
    eventIndices.forEach { eventIndex ->
        val event = events.getOrNull(eventIndex) ?: return@forEach
        if (event.restDurationUnits != null || event.frets.none { it != null }) return@forEach
        val duration = event.frets.indices.mapNotNull { string ->
            if (event.frets[string] == null) null
            else event.durationUnits.getOrNull(string)
                ?: event.lengthCodes.getOrNull(string)?.let { durationUnitsForLengthCode(it, document.divisions) }
                ?: document.divisions
        }.maxOrNull() ?: document.divisions
        events[eventIndex] = event.copy(restDurationUnits = duration.coerceAtLeast(1))
    }
    return document.copy(events = events)
}

fun removeRestAt(document: TabDocument, eventIndex: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (event.restDurationUnits == null) return document
    return document.copy(events = document.events.toMutableList().also {
        it[eventIndex] = event.copy(restDurationUnits = null)
    })
}

fun setRestLengthAt(document: TabDocument, eventIndex: Int, lengthCode: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (event.restDurationUnits == null || lengthCode !in 1..12) return document
    return document.copy(events = document.events.toMutableList().also {
        it[eventIndex] = event.copy(restDurationUnits = durationUnitsForLengthCode(lengthCode, document.divisions))
    })
}

fun durationUnitsForLengthCode(code: Int, divisions: Int): Int = when (code) {
    1 -> divisions * 4
    2 -> divisions * 6
    3 -> divisions * 2
    4 -> divisions * 3
    5 -> divisions
    6 -> divisions * 3 / 2
    7 -> divisions / 2
    8 -> divisions * 3 / 4
    9 -> divisions / 4
    10 -> divisions * 3 / 8
    11 -> divisions / 8
    12 -> divisions * 3 / 16
    else -> divisions
}.coerceAtLeast(1)

fun removeMeasureBar(document: TabDocument, eventIndex: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (!event.barAfter) return document
    return document.copy(events = document.events.toMutableList().also { it[eventIndex] = event.copy(barAfter = false, repeatEndAfter = false) })
}

fun addMeasureBar(document: TabDocument, eventIndex: Int): TabDocument {
    val index = eventIndex.coerceAtLeast(0)
    val events = document.events.toMutableList()
    while (events.size <= index) events += TabEvent(List(document.tuning.size) { null })
    val event = events[index]
    if (event.barAfter) return document
    events[index] = event.copy(barAfter = true)
    return document.copy(events = events)
}

fun addRepeatStart(document: TabDocument, eventIndex: Int): TabDocument {
    val index = eventIndex.coerceAtLeast(0)
    val events = document.events.toMutableList()
    while (events.size <= index) events += TabEvent(List(document.tuning.size) { null })
    if (events[index].repeatStartBefore) return document
    if (index > 0) events[index - 1] = events[index - 1].copy(barAfter = true)
    events[index] = events[index].copy(repeatStartBefore = true)
    return document.copy(events = events)
}

fun addRepeatEnd(document: TabDocument, eventIndex: Int): TabDocument {
    val index = eventIndex.coerceAtLeast(0)
    val events = document.events.toMutableList()
    while (events.size <= index) events += TabEvent(List(document.tuning.size) { null })
    events[index] = events[index].copy(barAfter = true, repeatEndAfter = true, repeatCount = events[index].repeatCount.coerceIn(2, 16))
    return document.copy(events = events)
}

fun adjustRepeatCount(document: TabDocument, eventIndex: Int, delta: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (!event.repeatEndAfter || delta == 0) return document
    val events = document.events.toMutableList()
    events[eventIndex] = event.copy(repeatCount = (event.repeatCount + delta).coerceIn(2, 16))
    return document.copy(events = events)
}

/** Expands measure repeats into event visits for playback; event indices remain tied to the source tab. */
fun playbackEventIndices(events: List<TabEvent>): List<Int> {
    val visits = mutableListOf<Int>()
    val repeatStarts = mutableListOf<Int>()
    val repeatPasses = mutableMapOf<Int, Int>()
    var currentStart = 0
    var index = 0
    while (index < events.size) {
        check(visits.size < 1_000_000) { "Repeat playback would exceed one million event visits." }
        val event = events[index]
        if (event.repeatStartBefore && repeatStarts.lastOrNull() != index) {
            repeatStarts += index
        }
        visits += index
        if (event.repeatEndAfter) {
            currentStart = repeatStarts.lastOrNull() ?: 0
            val count = event.repeatCount.coerceIn(2, 16)
            val completedPasses = repeatPasses[index] ?: 1
            if (completedPasses < count) {
                repeatPasses[index] = completedPasses + 1
                index = currentStart
                continue
            }
            repeatPasses.remove(index)
            if (repeatStarts.lastOrNull() == currentStart) repeatStarts.removeAt(repeatStarts.lastIndex)
        }
        index++
    }
    return visits
}

fun removeMeasureMarker(document: TabDocument, eventIndex: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (!event.barAfter && !event.repeatEndAfter && !event.repeatStartBefore) return document
    val events = document.events.toMutableList()
    events[eventIndex] = event.copy(barAfter = false, repeatStartBefore = false, repeatEndAfter = false)
    return document.copy(events = events)
}

fun moveMeasureBar(document: TabDocument, fromEvent: Int, toEvent: Int): TabDocument {
    val source = document.events.getOrNull(fromEvent) ?: return document
    val target = document.events.getOrNull(toEvent) ?: return document
    if ((!source.barAfter && !source.repeatStartBefore && !source.repeatEndAfter) || fromEvent == toEvent || target.barAfter || target.repeatStartBefore || target.repeatEndAfter) return document
    val events = document.events.toMutableList()
    events[fromEvent] = source.copy(barAfter = false, repeatStartBefore = false, repeatEndAfter = false)
    events[toEvent] = target.copy(
        barAfter = source.barAfter || source.repeatEndAfter,
        repeatStartBefore = source.repeatStartBefore,
        repeatEndAfter = source.repeatEndAfter,
        repeatCount = source.repeatCount
    )
    return document.copy(events = events)
}

/** Delete the selected string's note; remove its event only when it becomes entirely empty. */
fun deleteNoteAt(document: TabDocument, eventIndex: Int, stringIndex: Int): TabDocument {
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (stringIndex !in event.frets.indices || event.frets[stringIndex] == null) return document
    val frets = event.frets.toMutableList()
    val actions = event.actions.toMutableList()
    val lengths = event.lengthCodes.toMutableList()
    val durations = event.durationUnits.toMutableList()
    frets[stringIndex] = null
    actions[stringIndex] = null
    lengths[stringIndex] = null
    durations[stringIndex] = null
    val events = document.events.toMutableList()
    if (frets.none { it != null } && !event.barAfter && !event.repeatStartBefore && !event.repeatEndAfter) events.removeAt(eventIndex)
    else events[eventIndex] = event.copy(frets = frets, actions = actions, lengthCodes = lengths, durationUnits = durations)
    return document.copy(events = events)
}

fun moveNote(document: TabDocument, eventIndex: Int, fromString: Int, toString: Int): TabDocument {
    if (fromString !in document.tuning.indices || toString !in document.tuning.indices || fromString == toString) return document
    val event = document.events.getOrNull(eventIndex) ?: return document
    val oldFret = event.frets.getOrNull(fromString) ?: return document
    val absolutePitch = document.tuning[fromString] + oldFret
    val newFret = absolutePitch - document.tuning[toString]
    if (newFret !in -36..36 || event.frets[toString] != null) return document
    val changed = event.frets.toMutableList()
    val actions = event.actions.toMutableList()
    val lengths = event.lengthCodes.toMutableList()
    val durations = event.durationUnits.toMutableList()
    changed[fromString] = null
    changed[toString] = newFret
    actions[toString] = actions.getOrNull(fromString)
    actions[fromString] = null
    lengths[toString] = lengths.getOrNull(fromString)
    lengths[fromString] = null
    durations[toString] = durations.getOrNull(fromString)
    durations[fromString] = null
    return document.copy(events = document.events.toMutableList().also { it[eventIndex] = event.copy(frets = changed, actions = actions, lengthCodes = lengths, durationUnits = durations) })
}

/** Change one note's fret without changing its rhythmic position or articulation. */
fun setNoteFret(document: TabDocument, eventIndex: Int, stringIndex: Int, fret: Int): TabDocument {
    if (fret !in 0..36 || stringIndex !in document.tuning.indices) return document
    val event = document.events.getOrNull(eventIndex) ?: return document
    if (event.frets.getOrNull(stringIndex) == null || event.frets[stringIndex] == fret) return document
    val frets = event.frets.toMutableList().also { it[stringIndex] = fret }
    return document.copy(events = document.events.toMutableList().also { it[eventIndex] = event.copy(frets = frets) })
}

/** Move to the nearest playable empty string in the requested direction, preserving pitch. */
fun moveNoteInDirection(document: TabDocument, eventIndex: Int, fromString: Int, direction: Int): TabDocument {
    if (direction == 0 || fromString !in document.tuning.indices) return document
    for (distance in 1 until document.tuning.size) {
        val target = (fromString + distance * direction).mod(document.tuning.size)
        val moved = moveNote(document, eventIndex, fromString, target)
        if (moved !== document) return moved
    }
    return document
}

data class BatchNoteMoveResult(
    val document: TabDocument,
    val movedSelection: Set<NotePosition>,
    val applied: Boolean
)

/** Shift a selection together across strings, preserving pitch even when a target fret needs repair. */
fun moveNotesInDirection(document: TabDocument, selection: Set<NotePosition>, direction: Int): BatchNoteMoveResult {
    if (selection.isEmpty() || direction == 0 || kotlin.math.abs(direction) >= document.tuning.size) return BatchNoteMoveResult(document, selection, false)
    val byEvent = selection.groupBy { it.eventIndex }
    data class Move(val from: Int, val to: Int, val fret: Int, val action: Char?, val length: Int?, val duration: Int?)
    val movesByEvent = mutableMapOf<Int, List<Move>>()

    for ((eventIndex, positions) in byEvent) {
        val event = document.events.getOrNull(eventIndex) ?: return BatchNoteMoveResult(document, selection, false)
        val sources = positions.map { it.stringIndex }.toSet()
        val moves = positions.map { position ->
            val from = position.stringIndex
            val to = from + direction
            if (from !in event.frets.indices || to !in document.tuning.indices) return BatchNoteMoveResult(document, selection, false)
            val oldFret = event.frets[from] ?: return BatchNoteMoveResult(document, selection, false)
            if (event.frets[to] != null && to !in sources) return BatchNoteMoveResult(document, selection, false)
            val newFret = document.tuning[from] + oldFret - document.tuning[to]
            if (newFret !in -36..36) return BatchNoteMoveResult(document, selection, false)
            Move(from, to, newFret, event.actions.getOrNull(from), event.lengthCodes.getOrNull(from), event.durationUnits.getOrNull(from))
        }
        movesByEvent[eventIndex] = moves
    }

    val events = document.events.toMutableList()
    for ((eventIndex, moves) in movesByEvent) {
        val event = events[eventIndex]
        val frets = event.frets.toMutableList()
        val actions = event.actions.toMutableList()
        val lengths = event.lengthCodes.toMutableList()
        val durations = event.durationUnits.toMutableList()
        moves.forEach { move ->
            frets[move.from] = null
            actions[move.from] = null
            lengths[move.from] = null
            durations[move.from] = null
        }
        moves.forEach { move ->
            frets[move.to] = move.fret
            actions[move.to] = move.action
            lengths[move.to] = move.length
            durations[move.to] = move.duration
        }
        events[eventIndex] = event.copy(frets = frets, actions = actions, lengthCodes = lengths, durationUnits = durations)
    }
    val movedSelection = selection.mapTo(mutableSetOf()) { it.copy(stringIndex = it.stringIndex + direction) }
    return BatchNoteMoveResult(document.copy(events = events), movedSelection, true)
}

enum class GroupFretOperation { RAISE_MINIMUM, LOWER_MAXIMUM, TRANSPOSE }

data class NotePosition(val eventIndex: Int, val stringIndex: Int)

fun TabDocument.unplayableNotePositions(): Set<NotePosition> = events.flatMapIndexed { eventIndex, event ->
    event.frets.mapIndexedNotNull { stringIndex, fret ->
        NotePosition(eventIndex, stringIndex).takeIf { fret != null && fret !in 0..36 }
    }
}.toSet()

fun TabDocument.hasUnplayableNotes(): Boolean = parts.any { part ->
    part.events.any { event -> event.frets.any { fret -> fret != null && fret !in 0..36 } }
}

data class TabNoteClipboard(
    val sourcePartId: String,
    val stringCount: Int,
    val events: List<TabEvent>,
)

fun copySelectedNotes(document: TabDocument, selection: Set<NotePosition>): TabNoteClipboard? {
    val valid = selection.filterTo(linkedSetOf()) { position ->
        document.events.getOrNull(position.eventIndex)?.frets?.getOrNull(position.stringIndex) != null
    }
    if (valid.isEmpty()) return null
    val firstEvent = valid.minOf { it.eventIndex }
    val lastEvent = valid.maxOf { it.eventIndex }
    val copiedEvents = (firstEvent..lastEvent).map { eventIndex ->
        val source = document.events[eventIndex]
        val selectedStrings = valid.asSequence().filter { it.eventIndex == eventIndex }.map { it.stringIndex }.toSet()
        TabEvent(
            frets = source.frets.mapIndexed { string, fret -> fret.takeIf { string in selectedStrings } },
            actions = source.actions.mapIndexed { string, action -> action.takeIf { string in selectedStrings } },
            lengthCodes = source.lengthCodes.mapIndexed { string, length -> length.takeIf { string in selectedStrings } },
            durationUnits = source.durationUnits.mapIndexed { string, duration -> duration.takeIf { string in selectedStrings } },
        )
    }
    return TabNoteClipboard(document.activePart.id, document.tuning.size, copiedEvents)
}

/** Remove selected notes while retaining their timeline slots for a lossless cut/paste. */
fun cutSelectedNotes(document: TabDocument, selection: Set<NotePosition>): TabDocument {
    if (selection.isEmpty()) return document
    val grouped = selection.groupBy { it.eventIndex }
    val events = document.events.toMutableList()
    for ((eventIndex, positions) in grouped) {
        val source = events.getOrNull(eventIndex) ?: continue
        val frets = source.frets.toMutableList()
        val actions = source.actions.toMutableList()
        val lengths = source.lengthCodes.toMutableList()
        val durations = source.durationUnits.toMutableList()
        positions.forEach { position ->
            if (frets.getOrNull(position.stringIndex) == null) return@forEach
            frets[position.stringIndex] = null
            actions[position.stringIndex] = null
            lengths[position.stringIndex] = null
            durations[position.stringIndex] = null
        }
        events[eventIndex] = source.copy(frets = frets, actions = actions, lengthCodes = lengths, durationUnits = durations)
    }
    return document.copy(events = events)
}

/** Paste notes before an event and shift the synchronized score timeline without overwriting it. */
fun pasteSelectedNotes(document: TabDocument, clipboard: TabNoteClipboard, eventIndex: Int): TabDocument {
    if (clipboard.events.isEmpty() || clipboard.stringCount != document.tuning.size || clipboard.sourcePartId != document.activePart.id) return document
    val insertionIndex = eventIndex.coerceIn(0, document.events.size)
    val insertedParts = document.parts.map { part ->
        val insertedEvents = if (part.id == document.activePart.id) {
            clipboard.events.map { clipEvent ->
                val frets = List(part.tuning.size) { string -> clipEvent.frets.getOrNull(string) }
                val actions = List<Char?>(part.tuning.size) { string -> clipEvent.actions.getOrNull(string) }
                val lengths = List<Int?>(part.tuning.size) { string -> clipEvent.lengthCodes.getOrNull(string) }
                val durations = List<Int?>(part.tuning.size) { string -> clipEvent.durationUnits.getOrNull(string) }
                TabEvent(frets, actions, lengthCodes = lengths, durationUnits = durations)
            }
        } else {
            clipboard.events.map { clipEvent ->
                val duration = clipEvent.durationUnits.filterNotNull().maxOrNull() ?: part.divisions
                TabEvent(List(part.tuning.size) { null }, durationUnits = List(part.tuning.size) { duration })
            }
        }
        val events = part.events.toMutableList().also { it.addAll(insertionIndex, insertedEvents) }
        val shiftedTempos = part.tempoChanges.map { change ->
            if (change.eventIndex >= insertionIndex) change.copy(eventIndex = change.eventIndex + insertedEvents.size) else change
        }
        val shiftedSignatures = part.timeSignatures.map { change ->
            if (change.eventIndex >= insertionIndex) change.copy(eventIndex = change.eventIndex + insertedEvents.size) else change
        }
        part.copy(events = events, tempoChanges = shiftedTempos, timeSignatures = shiftedSignatures)
    }
    return TabDocument.fromParts(insertedParts, document.activePart.id)
}

fun transposeSelectedNotes(document: TabDocument, selection: Set<NotePosition>, semitones: Int): BatchNoteMoveResult {
    if (selection.isEmpty() || semitones == 0 || semitones !in -48..48) return BatchNoteMoveResult(document, selection, false)
    val events = document.events.toMutableList()
    for ((eventIndex, positions) in selection.groupBy { it.eventIndex }) {
        val source = events.getOrNull(eventIndex) ?: return BatchNoteMoveResult(document, selection, false)
        val frets = source.frets.toMutableList()
        for (position in positions) {
            val fret = frets.getOrNull(position.stringIndex) ?: return BatchNoteMoveResult(document, selection, false)
            val transposed = fret + semitones
            if (transposed !in -36..36) return BatchNoteMoveResult(document, selection, false)
            frets[position.stringIndex] = transposed
        }
        events[eventIndex] = source.copy(frets = frets)
    }
    return BatchNoteMoveResult(document.copy(events = events), selection, true)
}

data class GroupFretRequest(
    val operation: GroupFretOperation,
    val minimumFret: Int,
    val maximumFret: Int,
    val semitones: Int = 0,
    val selectedNotes: Set<NotePosition> = emptySet()
)

data class GroupFretResult(
    val document: TabDocument,
    val applied: Boolean,
    val message: String,
    val movedSelection: Set<NotePosition> = emptySet()
)

/** Experimental port of the legacy fret-bound and transpose controls. */
fun applyGroupFretOperation(document: TabDocument, request: GroupFretRequest): GroupFretResult {
    val minFret = request.minimumFret
    val maxFret = request.maximumFret
    val validRange = when (request.operation) {
        GroupFretOperation.RAISE_MINIMUM -> minFret in 0..36
        GroupFretOperation.LOWER_MAXIMUM -> maxFret in 0..36
        GroupFretOperation.TRANSPOSE -> minFret in 0..36 && maxFret in minFret..36
    }
    if (!validRange) {
        return GroupFretResult(document, false, "Fret range must be between 0 and 36, with minimum ≤ maximum.")
    }
    if (request.operation == GroupFretOperation.TRANSPOSE && request.semitones !in -48..48) {
        return GroupFretResult(document, false, "Transpose amount must be between −48 and 48 semitones.")
    }
    if (request.selectedNotes.isEmpty()) {
        return GroupFretResult(document, false, "Select notes first; each selection adds to the current selection.")
    }
    var movedNotes = 0
    val movedSelection = linkedSetOf<NotePosition>()
    val transformed = mutableListOf<TabEvent>()
    for ((eventIndex, event) in document.events.withIndex()) {
        val notes = event.frets.mapIndexedNotNull { string, fret ->
            fret?.let { NoteToPlace(string, document.tuning[string] + it + if (request.operation == GroupFretOperation.TRANSPOSE && NotePosition(eventIndex, string) in request.selectedNotes) request.semitones else 0, event.actions.getOrNull(string), event.lengthCodes.getOrNull(string), event.durationUnits.getOrNull(string), NotePosition(eventIndex, string) in request.selectedNotes) }
        }
        if (notes.isEmpty()) {
            transformed += event
            continue
        }

        val options = notes.map { note ->
            document.tuning.indices.mapNotNull { target ->
                val fret = note.pitch - document.tuning[target]
                if (!note.selected) {
                    return@mapNotNull if (target == note.sourceString && fret in 0..36) NotePlacement(target, fret, 0) else null
                }
                val directionAllowed = when (request.operation) {
                    GroupFretOperation.RAISE_MINIMUM -> target >= note.sourceString
                    GroupFretOperation.LOWER_MAXIMUM -> target <= note.sourceString
                    GroupFretOperation.TRANSPOSE -> true
                }
                val fretAllowed = when (request.operation) {
                    GroupFretOperation.RAISE_MINIMUM -> fret in minFret..36
                    GroupFretOperation.LOWER_MAXIMUM -> fret in 0..maxFret
                    GroupFretOperation.TRANSPOSE -> fret in minFret..maxFret
                }
                if (directionAllowed && fretAllowed) NotePlacement(target, fret, kotlin.math.abs(target - note.sourceString)) else null
            }.sortedWith(compareBy<NotePlacement> { it.stringDistance }.thenBy { it.fret })
        }
        val order = notes.indices.sortedBy { options[it].size }
        var bestCost = Int.MAX_VALUE
        var best: List<NotePlacement?>? = null
        val current = MutableList<NotePlacement?>(notes.size) { null }
        val occupied = mutableSetOf<Int>()
        fun search(depth: Int, cost: Int) {
            if (cost >= bestCost) return
            if (depth == order.size) {
                bestCost = cost
                best = current.toList()
                return
            }
            val noteIndex = order[depth]
            for (placement in options[noteIndex]) {
                if (!occupied.add(placement.string)) continue
                current[noteIndex] = placement
                search(depth + 1, cost + placement.stringDistance * 100)
                current[noteIndex] = null
                occupied.remove(placement.string)
            }
        }
        search(0, 0)
        val assignment = best ?: return GroupFretResult(document, false, "Could not fit all notes in event ${eventIndex + 1} without a string collision; no changes were applied.")
        val frets = MutableList<Int?>(document.tuning.size) { null }
        val actions = MutableList<Char?>(document.tuning.size) { null }
        val lengths = MutableList<Int?>(document.tuning.size) { null }
        val durations = MutableList<Int?>(document.tuning.size) { null }
        notes.forEachIndexed { index, note ->
            val placement = assignment[index]!!
            frets[placement.string] = placement.fret
            actions[placement.string] = note.action
            lengths[placement.string] = note.lengthCode
            durations[placement.string] = note.durationUnits
            if (placement.string != note.sourceString) movedNotes++
            if (note.selected) movedSelection += NotePosition(eventIndex, placement.string)
        }
        transformed += event.copy(frets = frets, actions = actions, lengthCodes = lengths, durationUnits = durations)
    }

    val operationName = when (request.operation) {
        GroupFretOperation.RAISE_MINIMUM -> "Minimum fret updated for selected notes"
        GroupFretOperation.LOWER_MAXIMUM -> "Maximum fret updated for selected notes"
        GroupFretOperation.TRANSPOSE -> "Transpose selected ${if (request.selectedNotes.size == 1) "note" else "notes"} by ${request.semitones} ${if (kotlin.math.abs(request.semitones) == 1) "semitone" else "semitones"}"
    }
    val message = if (movedNotes == 0) "$operationName: no notes needed to move." else "$operationName: repositioned $movedNotes note${if (movedNotes == 1) "" else "s"}."
    return GroupFretResult(document.copy(events = transformed), true, message, movedSelection)
}

private data class NoteToPlace(val sourceString: Int, val pitch: Int, val action: Char?, val lengthCode: Int?, val durationUnits: Int?, val selected: Boolean)
private data class NotePlacement(val string: Int, val fret: Int, val stringDistance: Int)

data class ScaleDefinition(val name: String, val steps: List<Int>)
val scales = listOf(
    ScaleDefinition("Major", listOf(0, 2, 4, 5, 7, 9, 11)),
    ScaleDefinition("Natural minor", listOf(0, 2, 3, 5, 7, 8, 10)),
    ScaleDefinition("Major pentatonic", listOf(0, 2, 4, 7, 9)),
    ScaleDefinition("Minor pentatonic", listOf(0, 3, 5, 7, 10)),
    ScaleDefinition("Blues", listOf(0, 3, 5, 6, 7, 10)),
    ScaleDefinition("Dorian", listOf(0, 2, 3, 5, 7, 9, 10)),
    ScaleDefinition("Phrygian", listOf(0, 1, 3, 5, 7, 8, 10)),
    ScaleDefinition("Whole tone", listOf(0, 2, 4, 6, 8, 10))
)
val noteNames = listOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

enum class ChordNamingSystem(val label: String, val shortLabel: String) {
    US("US (B)", "US · B"), GERMAN("German / Finnish (H)", "H · German")
}

fun noteName(pitchClass: Int, system: ChordNamingSystem = ChordNamingSystem.US): String {
    val pitch = ((pitchClass % 12) + 12) % 12
    return when {
        system == ChordNamingSystem.GERMAN && pitch == 10 -> "B"
        system == ChordNamingSystem.GERMAN && pitch == 11 -> "H"
        else -> noteNames[pitch]
    }
}

data class ChordQuality(val suffix: String, val intervals: List<Int>, val aliases: List<String> = emptyList())
data class ChordSymbol(val root: Int, val quality: ChordQuality) {
    val name: String get() = noteNames[root] + quality.suffix
    fun name(system: ChordNamingSystem): String = noteName(root, system) + quality.suffix
    val pitchClasses: Set<Int> get() = quality.intervals.map { (root + it) % 12 }.toSet()
}

val chordQualities = listOf(
    ChordQuality("", listOf(0, 4, 7), listOf("M", "maj", "major")),
    ChordQuality("m", listOf(0, 3, 7), listOf("min", "minor")),
    ChordQuality("dim", listOf(0, 3, 6), listOf("o", "°", "diminished")),
    ChordQuality("aug", listOf(0, 4, 8), listOf("+", "augmented")),
    ChordQuality("7", listOf(0, 4, 7, 10), listOf("dom7", "7th", "seventh", "dominant7", "dominant 7", "dominant 7th", "dominant seventh")),
    ChordQuality("maj7", listOf(0, 4, 7, 11), listOf("major7", "major 7", "major 7th", "major seventh")),
    ChordQuality("m7", listOf(0, 3, 7, 10), listOf("min7", "minor7", "minor 7", "minor 7th", "minor seventh")),
    ChordQuality("m7♭5", listOf(0, 3, 6, 10), listOf("m7b5", "ø", "halfdiminished")),
    ChordQuality("m(maj7)", listOf(0, 3, 7, 11), listOf("mmaj7", "minor(maj7)")),
    ChordQuality("6", listOf(0, 4, 7, 9), listOf("sixth", "6th")),
    ChordQuality("m6", listOf(0, 3, 7, 9), listOf("min6", "minor6", "minor 6", "minor 6th", "minor sixth")),
    ChordQuality("sus2", listOf(0, 2, 7), listOf("suspended2", "suspended 2")),
    ChordQuality("sus4", listOf(0, 5, 7), listOf("sus", "suspended4", "suspended 4")),
    ChordQuality("msus4", listOf(0, 5, 7), listOf("m(sus4)", "min(sus4)", "minor sus4", "minor suspended 4")),
    ChordQuality("add9", listOf(0, 2, 4, 7)),
    ChordQuality("9", listOf(0, 2, 4, 7, 10), listOf("9th", "ninth")),
    ChordQuality("m9", listOf(0, 2, 3, 7, 10), listOf("min9", "minor9", "minor 9", "minor 9th", "minor ninth")),
    ChordQuality("maj9", listOf(0, 2, 4, 7, 11), listOf("M9", "major9", "major 9", "major 9th", "major ninth")),
    // Wider chord vocabulary ported from the original analyzer's interval masks.
    // Existing qualities stay first so the current analyzer keeps its established preference.
    ChordQuality("5", listOf(0, 7), listOf("fifth", "5th", "(no3rd)", "no3rd", "(no 3rd)")),
    ChordQuality("7sus2", listOf(0, 2, 7, 10), listOf("7suspended2")),
    ChordQuality("7sus4", listOf(0, 5, 7, 10), listOf("7suspended4")),
    ChordQuality("11", listOf(0, 2, 5, 7, 10), listOf("11th", "eleventh")),
    ChordQuality("m11", listOf(0, 3, 5, 10), listOf("min11", "minor11", "minor 11", "minor 11th", "minor eleventh")),
    ChordQuality("13", listOf(0, 4, 7, 9, 10), listOf("13th", "thirteenth")),
    ChordQuality("6+9", listOf(0, 2, 4, 7, 9), listOf("6add9", "6thadd9", "sixthadd9", "sixth add ninth")),
    ChordQuality("7+9", listOf(0, 3, 4, 7, 10), listOf("7aug9", "7thaugmented9th", "seventhaugmentedninth")),
    ChordQuality("m7+5", listOf(0, 3, 8, 10), listOf("min7+5", "m7aug5", "minor7augmented5th")),
    ChordQuality("11+", listOf(0, 2, 6, 10), listOf("aug11", "augmented11", "augmentedeleventh")),
    ChordQuality("dim7", listOf(0, 3, 6, 9), listOf("o7", "°7", "ø7", "diminished7", "diminished7th", "diminishedseventh")),
    ChordQuality("7-9", listOf(0, 3, 6), listOf("7dim9", "7thdiminished9th")),
    ChordQuality("m7-5", listOf(0, 3, 6, 9), listOf("min7-5", "m7dim5", "minor7-5")),
    ChordQuality("m7(add3)", listOf(0, 3, 4, 7, 10), listOf("min7(add3)", "m7add3", "min7(add 3)")),
    ChordQuality("maj9(drop3)", listOf(0, 2, 7, 11), listOf("major9(drop3)", "M9(drop3)")),
    ChordQuality("7(drop5)", listOf(0, 4, 10)),
    ChordQuality("m7(drop5)", listOf(0, 3, 10), listOf("min7(drop5)")),
    ChordQuality("6(drop5)", listOf(0, 4, 9)),
    ChordQuality("6+9(drop5)", listOf(0, 2, 4, 9)),
    ChordQuality("7-9(drop5)", listOf(0, 1, 4, 10)),
    ChordQuality("7+9(drop5)", listOf(0, 3, 4, 10)),
    ChordQuality("9(drop5)", listOf(0, 2, 4, 10)),
    ChordQuality("maj9(drop5)", listOf(0, 2, 4, 11), listOf("major9(drop5)", "M9(drop5)")),
    ChordQuality("m9(drop5)", listOf(0, 2, 3, 10), listOf("min9(drop5)")),
    ChordQuality("13(drop5)", listOf(0, 4, 9, 10)),
    ChordQuality("m11(drop9)", listOf(0, 2, 3, 5, 10), listOf("min11(drop9)"))
)

fun parseChordSymbol(input: String, system: ChordNamingSystem = ChordNamingSystem.US): ChordSymbol? {
    val match = Regex("^\\s*([A-Ga-h])([#b♯♭]?)(.*)\\s*$", RegexOption.IGNORE_CASE).matchEntire(input) ?: return null
    val natural = when (match.groupValues[1].uppercase()) {
        "C" -> 0; "D" -> 2; "E" -> 4; "F" -> 5; "G" -> 7; "A" -> 9
        "B" -> if (system == ChordNamingSystem.GERMAN) 10 else 11
        "H" -> 11
        else -> return null
    }
    val accidental = when (match.groupValues[2]) { "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
    val root = (natural + accidental + 12) % 12
    val suffix = match.groupValues[3].trim()
    val normalizedSuffix = normalizeChordSuffix(suffix)
    val quality = when (suffix) {
        "M" -> chordQualities.first()
        "m" -> chordQualities.first { it.suffix == "m" }
        "M7" -> chordQualities.first { it.suffix == "maj7" }
        "M9" -> chordQualities.first { it.suffix == "maj9" }
        else -> chordQualities.firstOrNull { candidate ->
            (listOf(candidate.suffix) + candidate.aliases).any { normalizeChordSuffix(it) == normalizedSuffix }
        }
    } ?: return null
    return ChordSymbol(root, quality)
}

private fun normalizeChordSuffix(value: String): String = value.lowercase()
    .replace(" ", "")
    .replace("♭", "b")
    .replace("♯", "#")

fun identifyChord(notes: Set<Int>): ChordSymbol? {
    val normalized = notes.map { ((it % 12) + 12) % 12 }.toSet()
    return (0..11).asSequence().flatMap { root -> chordQualities.asSequence().map { ChordSymbol(root, it) } }
        .firstOrNull { it.pitchClasses == normalized }
}

data class AudioChordGuess(val chord: ChordSymbol, val score: Double, val support: Int)

/** Ranks possible names for one FFT frame; scores express relative evidence, not probabilities. */
fun rankAudioChords(midiNotes: List<Int>, preferredRoot: Int? = null): List<AudioChordGuess> {
    if (midiNotes.isEmpty()) return emptyList()
    val pitchClasses = midiNotes.map { ((it % 12) + 12) % 12 }.toSet()
    val candidates = (0..11).asSequence()
        .flatMap { root -> chordQualities.asSequence().map { ChordSymbol(root, it) } }
        .filter { chord ->
            chord.pitchClasses.all { it in pitchClasses } && (pitchClasses - chord.pitchClasses).size <= 1
        }
        .toList()
    if (candidates.isEmpty()) return emptyList()

    fun lowestOccurrence(root: Int) = midiNotes.filter { ((it % 12) + 12) % 12 == root }.minOrNull() ?: Int.MAX_VALUE
    fun occurrenceCount(root: Int) = midiNotes.count { ((it % 12) + 12) % 12 == root }
    val lowestMidi = midiNotes.minOrNull() ?: return emptyList()
    val bassPitchClass = ((lowestMidi % 12) + 12) % 12

    return candidates.map { chord ->
        val extras = (pitchClasses - chord.pitchClasses).size
        val rootCount = occurrenceCount(chord.root)
        val rootMidi = lowestOccurrence(chord.root)
        val rootRegisterEvidence = if (rootMidi == Int.MAX_VALUE) 0.0 else {
            2.0 / (1.0 + (rootMidi - lowestMidi).coerceAtLeast(0) / 5.0)
        }
        // Prefer a chord whose root is repeated and heard in a lower register. This resolves
        // common relative-minor/major ties such as A-C-E (Am vs C) while retaining alternatives.
        // An omitted fifth must not make an extended chord look as simple as a
        // complete triad (for example C6(drop5) and Am contain the same notes).
        val complexityPenalty = (chord.pitchClasses.size - 3).coerceAtLeast(0) * 8.0 +
            if ("drop" in chord.quality.suffix) 8.0 else 0.0
        val bassRootEvidence = if (chord.root == bassPitchClass) 5.0 else 0.0
        val continuityBonus = if (chord.root == preferredRoot) 10.0 else 0.0
        val score = 30.0 - complexityPenalty - extras * 6.0 + rootCount * 1.2 + rootRegisterEvidence + bassRootEvidence + continuityBonus
        AudioChordGuess(chord, score, support = 1)
    }.sortedWith(
        compareByDescending<AudioChordGuess> { it.score }
            .thenBy { it.chord.name }
    )
}

/** Aggregates frame rankings over a short rolling window to suppress transient FFT guesses. */
class AudioChordRanker(private val windowFrames: Int = 16) {
    private val history = mutableListOf<List<AudioChordGuess>>()

    fun update(midiNotes: List<Int>, preferredRoot: Int? = null): List<AudioChordGuess> {
        history += rankAudioChords(midiNotes, preferredRoot).take(5)
        while (history.size > windowFrames.coerceAtLeast(1)) history.removeAt(0)
        val totals = linkedMapOf<String, Pair<ChordSymbol, Double>>()
        val supports = mutableMapOf<String, Int>()
        history.forEachIndexed { index, frame ->
            val recencyWeight = (index + 1.0) / history.size
            val topScore = frame.firstOrNull()?.score ?: return@forEachIndexed
            frame.forEach { guess ->
                val key = guess.chord.name
                val contribution = recencyWeight * (1.0 + (guess.score - topScore) / 10.0).coerceAtLeast(0.1)
                val previous = totals[key]
                totals[key] = guess.chord to ((previous?.second ?: 0.0) + contribution)
                supports[key] = (supports[key] ?: 0) + 1
            }
        }
        return totals.values.map { (chord, score) ->
            AudioChordGuess(chord, score, supports[chord.name] ?: 0)
        }.sortedWith(compareByDescending<AudioChordGuess> { it.score }.thenBy { it.chord.name })
    }

    fun clear() = history.clear()
}

/** Returns the top-ranked audio interpretation for callers that only need one label. */
fun identifyAudioChord(midiNotes: List<Int>, preferredRoot: Int? = null): ChordSymbol? = rankAudioChords(midiNotes, preferredRoot).firstOrNull()?.chord

/** Returns all exact chord-name interpretations; identifyChord remains the preferred single result. */
fun identifyChordPossibilities(notes: Set<Int>): List<ChordSymbol> {
    val normalized = notes.map { ((it % 12) + 12) % 12 }.toSet()
    if (normalized.isEmpty()) return emptyList()
    return (0..11).asSequence().flatMap { root -> chordQualities.asSequence().map { ChordSymbol(root, it) } }
        .filter { it.pitchClasses == normalized }
        .distinctBy { it.name }
        .toList()
}

fun chordsInScale(key: Int, scale: ScaleDefinition): List<ChordSymbol> {
    val scaleNotes = scale.steps.map { (key + it) % 12 }.toSet()
    val triads = chordQualities.filter { it.intervals.size == 3 && it.suffix in listOf("", "m", "dim", "aug") }
    return scale.steps.map { (key + it) % 12 }.distinct().flatMap { root ->
        triads.map { ChordSymbol(root, it) }.filter { chord -> chord.pitchClasses.all { it in scaleNotes } }
    }
}

