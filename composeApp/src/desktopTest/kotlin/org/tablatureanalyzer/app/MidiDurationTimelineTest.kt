package org.tablatureanalyzer.app

import kotlin.test.Test
import kotlin.test.assertEquals

class MidiDurationTimelineTest {
    @Test
    fun quarterAndHalfNoteMockKeepsExpectedOnsetsAndLengths() {
        val mock = checkNotNull(javaClass.getResource("/samples/midi-duration-check.ta"))
            .readText()
        val document = TabCodec.parseInternal(mock)
        val slots = scheduleMidiPart(document.activePart)

        assertEquals(listOf(0L, 480L, 960L, 1440L, 1920L, 2880L), slots.map { it.startTick })
        assertEquals(listOf(480L, 960L, 1440L, 1920L, 2880L, 3840L), slots.map { it.endTick })
    }

    @Test
    fun durationConversionUsesQuarterNoteDivisions() {
        assertEquals(480L, unitsToMidiTicks(480, 480))
        assertEquals(960L, unitsToMidiTicks(960, 480))
        assertEquals(240L, unitsToMidiTicks(240, 480))
    }
}
