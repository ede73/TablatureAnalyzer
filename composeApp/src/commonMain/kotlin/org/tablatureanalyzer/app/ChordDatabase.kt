package org.tablatureanalyzer.app

enum class VoicingKind { OPEN, BARRE, OTHER }

data class ChordVoicing(
    /** Absolute fret numbers, in the app's high-e to low-E string order. */
    val frets: List<Int?>,
    val fingers: List<Int>,
    val baseFret: Int,
    val barreFret: Int?,
    val kind: VoicingKind,
    val label: String
) {
    val fingerCount: Int get() = fingers.filter { it > 0 }.distinct().size
}

/** Generates playable fret patterns from the current tuning; it stores no external chord dataset. */
class ChordDatabase private constructor() {
    fun find(tuning: List<Int>, chord: ChordSymbol): List<ChordVoicing> =
        findPlayableFretPatterns(tuning, chord)

    companion object {
        val BuiltIn = ChordDatabase()
    }
}

/** Finds varied three-to-six string shapes with open strings, muted strings, and barres. */
private fun findPlayableFretPatterns(tuning: List<Int>, chord: ChordSymbol): List<ChordVoicing> {
    if (tuning.size !in 3..6) return emptyList()
    val chordTones = chord.pitchClasses.map { ((it % 12) + 12) % 12 }.toSet()
    if (chordTones.isEmpty()) return emptyList()

    val maxFret = 17
    val maxHandSpan = 4
    val perStringCount = 24
    val seen = mutableSetOf<List<Int?>>()
    val buckets = mutableMapOf<Pair<Int, VoicingKind>, MutableList<ChordVoicing>>()

    fun addCandidate(frets: List<Int?>) {
        if (!seen.add(frets)) return
        val sounding = frets.mapIndexedNotNull { string, fret -> fret?.let { string to it } }
        val notes = sounding.map { (string, fret) -> ((tuning[string] + fret) % 12 + 12) % 12 }.toSet()
        if (!notes.containsAll(chordTones) || notes.any { it !in chordTones } || chord.root !in notes) return

        val fretted = sounding.map { it.second }.filter { it > 0 }
        if (fretted.isNotEmpty() && fretted.max() - fretted.min() > maxHandSpan) return
        val barreFret = findBarreFret(frets)
        val fingers = assignFingers(frets, barreFret)
        if (fingers.filter { it > 0 }.distinct().size > 4) return

        val kind = when {
            barreFret != null -> VoicingKind.BARRE
            frets.any { it == 0 } -> VoicingKind.OPEN
            else -> VoicingKind.OTHER
        }
        val baseFret = fretted.minOrNull()?.coerceAtLeast(1) ?: 1
        val soundingCount = sounding.size
        val label = when (kind) {
            VoicingKind.OPEN -> "Open · $soundingCount strings"
            VoicingKind.BARRE -> "Barre · fret $barreFret · $soundingCount strings"
            VoicingKind.OTHER -> "Fretted · fret $baseFret · $soundingCount strings"
        }
        val voicing = ChordVoicing(frets, fingers, baseFret, barreFret, kind, label)
        val bucket = buckets.getOrPut(soundingCount to kind) { mutableListOf() }
        bucket += voicing
        bucket.sortBy(::voicingScore)
        if (bucket.size > perStringCount) bucket.removeAt(bucket.lastIndex)
    }

    val stringMasks = 1 shl tuning.size
    for (windowStart in 0..maxFret) {
        val windowEnd = (windowStart + maxHandSpan).coerceAtMost(maxFret)
        for (mask in 0 until stringMasks) {
            val activeCount = mask.countOneBits()
            if (activeCount < chordTones.size.coerceAtLeast(3)) continue

            val choices: List<List<Int?>> = tuning.indices.map { string ->
                if (mask and (1 shl string) == 0) listOf(null)
                else buildList {
                    if (((tuning[string] % 12) + 12) % 12 in chordTones) add(0)
                    for (fret in windowStart.coerceAtLeast(1)..windowEnd) {
                        val pitch = ((tuning[string] + fret) % 12 + 12) % 12
                        if (pitch in chordTones) add(fret)
                    }
                }
            }
            if (choices.any { it.isEmpty() }) continue

            val pattern = MutableList<Int?>(tuning.size) { null }
            fun visit(string: Int) {
                if (string == tuning.size) {
                    addCandidate(pattern.toList())
                    return
                }
                for (fret in choices[string]) {
                    pattern[string] = fret
                    visit(string + 1)
                }
                pattern[string] = null
            }
            visit(0)
        }
    }

    return buckets.values.flatten().sortedWith(
        compareBy<ChordVoicing>(::voicingScore)
            .thenByDescending { voicing -> voicing.frets.count { it != null } }
    )
}

private fun voicingScore(voicing: ChordVoicing): Int {
    val fretted = voicing.frets.filterNotNull().filter { it > 0 }
    return voicing.baseFret * 100 + voicing.fingerCount * 10 + (fretted.maxOrNull() ?: 0)
}

private fun findBarreFret(frets: List<Int?>): Int? =
    (1..17).mapNotNull { fret ->
        val strings = frets.indices.filter { frets[it] == fret }
        if (strings.size < 2) return@mapNotNull null
        val first = strings.first()
        val last = strings.last()
        val canBarreAcross = (first..last).all { string ->
            frets[string]?.let { it >= fret } == true
        }
        if (canBarreAcross) fret else null
    }.minOrNull()

private fun assignFingers(frets: List<Int?>, barreFret: Int?): List<Int> {
    val fingers = MutableList(frets.size) { 0 }
    var nextFinger = 1
    if (barreFret != null) {
        frets.forEachIndexed { string, fret -> if (fret == barreFret) fingers[string] = nextFinger }
        nextFinger++
    }
    frets.forEachIndexed { string, fret ->
        if (fret != null && fret > 0 && fret != barreFret) fingers[string] = nextFinger++
    }
    return fingers
}
