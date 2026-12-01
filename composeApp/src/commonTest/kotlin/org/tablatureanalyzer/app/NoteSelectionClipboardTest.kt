package org.tablatureanalyzer.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteSelectionClipboardTest {
    private val tuning = listOf(64, 59, 55, 50, 45, 40)

    @Test
    fun cutAndPasteRetainSelectedRhythmAndInsertWithoutOverwriting() {
        val document = TabDocument(
            tuning,
            listOf(
                TabEvent(listOf(3, null, null, null, null, null), durationUnits = listOf(120, null, null, null, null, null)),
                TabEvent(listOf(null, 5, null, null, null, null), durationUnits = listOf(null, 240, null, null, null, null)),
                TabEvent(listOf(null, null, 7, null, null, null), durationUnits = listOf(null, null, 480, null, null, null)),
            )
        )
        val selected = setOf(NotePosition(0, 0), NotePosition(2, 2))

        val clipboard = copySelectedNotes(document, selected)!!
        val cut = cutSelectedNotes(document, selected)
        val pasted = pasteSelectedNotes(cut, clipboard, eventIndex = 1)

        assertNull(cut.events[0].frets[0])
        assertNull(cut.events[2].frets[2])
        assertEquals(3, pasted.events[1].frets[0])
        assertEquals(7, pasted.events[3].frets[2])
        assertEquals(5, pasted.events[4].frets[1])
        assertEquals(120, pasted.events[1].durationUnits[0])
        assertEquals(480, pasted.events[3].durationUnits[2])
        assertEquals(6, pasted.events.size)
    }

    @Test
    fun stringMoveRetainsPitchAndMarksNegativeFretUntilCorrected() {
        val document = TabDocument(tuning, listOf(TabEvent(listOf(null, null, null, null, null, 0))))

        val moved = moveNote(document, eventIndex = 0, fromString = 5, toString = 0)

        assertEquals(-24, moved.events.single().frets[0])
        assertEquals(40, tuning[0] + moved.events.single().frets[0]!!)
        assertTrue(moved.hasUnplayableNotes())
        assertEquals(setOf(NotePosition(0, 0)), moved.unplayableNotePositions())
        assertFalse(runCatching { MusicXmlCodec.encode(moved) }.isSuccess)

        val corrected = setNoteFret(moved, eventIndex = 0, stringIndex = 0, fret = 0)

        assertFalse(corrected.hasUnplayableNotes())
        assertEquals(0, corrected.events.single().frets[0])
    }

    @Test
    fun selectedTransposeMovesEverySelectedNoteAndLeavesOthersAlone() {
        val document = TabDocument(
            tuning,
            listOf(TabEvent(listOf(2, 4, null, null, null, null)))
        )

        val result = transposeSelectedNotes(document, setOf(NotePosition(0, 0), NotePosition(0, 1)), 3)

        assertTrue(result.applied)
        assertEquals(listOf(5, 7, null, null, null, null), result.document.events.single().frets)
    }
}
