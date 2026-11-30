package org.tablatureanalyzer.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScaleChordTest {
    @Test
    fun cNaturalMinorOffersSevenPlayableDiatonicTriads() {
        val naturalMinor = scales.single { it.name == "Natural minor" }
        val chords = chordsInScale(0, naturalMinor)

        assertEquals(listOf("Cm", "Ddim", "E♭", "Fm", "Gm", "A♭", "B♭"), chords.map { it.name })

        val standardTuning = listOf(64, 59, 55, 50, 45, 40)
        chords.forEach { chord ->
            assertTrue(
                ChordDatabase.BuiltIn.find(standardTuning, chord).isNotEmpty(),
                "${chord.name} should have a playable guitar fingering"
            )
        }
    }

    @Test
    fun minorPentatonicIsClearlySeparateAndHasItsOwnDiatonicTriads() {
        val minorPentatonic = scales.single { it.name == "Minor pentatonic" }

        assertEquals(listOf("Cm", "E♭"), chordsInScale(0, minorPentatonic).map { it.name })
    }
}
