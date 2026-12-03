package org.tablatureanalyzer.app

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PercussionSynthesisTest {
    @Test
    fun `common drum tab pitches produce distinct percussive sounds`() {
        val pitches = listOf(51, 49, 46, 42, 38, 36) // ride, crash, open hat, closed hat, snare, kick
        val samples = pitches.map { pitch ->
            (0 until 4_410 step 11).map { frame -> percussionSampleAt(pitch, 6, frame) }
        }

        samples.forEach { voice -> assertTrue(voice.maxOf(::abs) > 0.08) }
        pitches.indices.forEach { first ->
            ((first + 1) until pitches.size).forEach { second ->
                assertNotEquals(samples[first], samples[second])
            }
        }
    }

    @Test
    fun `kick decays instead of sustaining like a pitched note`() {
        fun energy(frames: IntRange) = frames.map { percussionSampleAt(36, 0, it).let { sample -> sample * sample } }.average()

        val attackEnergy = energy(0..2_204)
        val tailEnergy = energy(8_820..11_024)

        assertTrue(attackEnergy > 0.005)
        assertTrue(attackEnergy > tailEnergy * 8.0)
    }
}
