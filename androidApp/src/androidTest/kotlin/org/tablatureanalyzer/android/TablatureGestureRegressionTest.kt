package org.tablatureanalyzer.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.tablatureanalyzer.app.TabDocument
import org.tablatureanalyzer.app.TabEvent
import org.tablatureanalyzer.app.TablatureApp
import org.tablatureanalyzer.app.ChordNamingSystem
import org.tablatureanalyzer.app.GuitarInputMode
import org.tablatureanalyzer.app.GuitarInputPanel

class TablatureGestureRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun compactPortraitChordListeningStartsCollapsedAndCanBeExpanded() {
        compose.setContent {
            MaterialTheme {
                GuitarInputPanel(
                    mode = GuitarInputMode.CHORD_GUESS,
                    tuning = listOf(64, 59, 55, 50, 45, 40),
                    naming = ChordNamingSystem.US,
                    compactPortrait = true,
                    onDetectedPitches = { _, _ -> }
                )
            }
        }

        val expandControls = compose.onNodeWithContentDescription("Expand chord listening controls")
        expandControls.assertIsDisplayed().performClick()
        compose.onNodeWithText("Allow microphone").assertIsDisplayed()
        compose.onNodeWithContentDescription("Collapse guitar input").assertIsDisplayed()
    }

    @Test
    fun chordScreenOffersUsefulStarterShapesIncludingCMinor() {
        compose.setContent {
            MaterialTheme {
                TablatureApp(initialDocument = emptyScore(), persistLastTabDocument = false, initialPage = 2)
            }
        }

        compose.onNodeWithContentDescription("Expand chord listening controls").assertIsDisplayed()
        compose.onNodeWithText("Chord shapes").assertIsDisplayed()
        compose.onNodeWithText("Cm").performClick()
        compose.onNodeWithText("Cm · C · E♭ · G").assertIsDisplayed()
        compose.onNodeWithText("BARRE").assertIsDisplayed()
    }

    @Test
    fun playbackPeekStaysAboveTheSystemNavigationBar() {
        compose.setContent {
            MaterialTheme {
                TablatureApp(initialDocument = emptyScore(), persistLastTabDocument = false)
            }
        }

        val playNodes = compose.onAllNodesWithContentDescription("Play tab")
        assumeTrue("the persistent playback peek is a portrait/phone-landscape control", playNodes.fetchSemanticsNodes().isNotEmpty())
        val rootBounds = compose.onRoot().getUnclippedBoundsInRoot()
        val playBounds = playNodes[0].getUnclippedBoundsInRoot()
        assertTrue(
            "playback transport must stay above the bottom navigation area (root: $rootBounds, play: $playBounds)",
            playBounds.bottom < rootBounds.bottom - 16.dp
        )
    }

    @Test
    fun sparsePhoneLandscapeScoreFillsTheAvailableHeight() {
        compose.setContent {
            MaterialTheme {
                TablatureApp(initialDocument = emptyScore(), persistLastTabDocument = false)
            }
        }

        val viewportBounds = compose.onNodeWithTag("tablature-score-viewport").getUnclippedBoundsInRoot()
        val viewportHeight = viewportBounds.bottom - viewportBounds.top
        val scoreBounds = compose.onNodeWithTag("tablature-score").getUnclippedBoundsInRoot()
        val scoreHeight = scoreBounds.bottom - scoreBounds.top
        assertTrue(
            "landscape phone score viewport should have room for two systems (height: $viewportHeight)",
            viewportHeight >= 210.dp
        )
        assertTrue(
            "landscape phone score should show two staff systems (canvas height: $scoreHeight)",
            scoreHeight >= 210.dp
        )
    }

    @Test
    fun readonlyTapAndFingerDrawDoNotAddNotes() {
        compose.setContent {
            MaterialTheme {
                TablatureApp(initialDocument = emptyScore())
            }
        }

        val score = compose.onNodeWithTag("tablature-score")
        score.assertContentDescriptionEquals("Tablature score: 0 notes, 0 selected")
        score.performTouchInput { click(Offset(100.dp.toPx(), 114.dp.toPx())) }
        score.performTouchInput { drawEllipseAround(100.dp.toPx(), 114.dp.toPx()) }

        score.assertContentDescriptionEquals("Tablature score: 0 notes, 0 selected")
    }

    @Test
    fun editTapAddsOneNoteWhileDragsAndSelectModeOnlyChangeSelection() {
        compose.setContent {
            MaterialTheme {
                TablatureApp(initialDocument = emptyScore())
            }
        }

        val score = compose.onNodeWithTag("tablature-score")
        val controlsHandle = compose.onAllNodesWithContentDescription("Pull out Tab controls")
        if (controlsHandle.fetchSemanticsNodes().isNotEmpty()) controlsHandle[0].performClick()
        compose.onNodeWithContentDescription("Edit mode").performClick()

        val bottomStringY = firstStringCenterY() + 18.dp * 5
        score.performTouchInput { click(Offset(100.dp.toPx(), bottomStringY.toPx())) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        score.performTouchInput { drawEllipseAround(285.dp.toPx(), bottomStringY.toPx()) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        compose.onNodeWithText("Select notes").performClick()

        score.performTouchInput { drawEllipseAround(100.dp.toPx(), bottomStringY.toPx()) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 1 selected")

        score.performTouchInput { click(Offset(285.dp.toPx(), bottomStringY.toPx())) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        score.performTouchInput { click(Offset(100.dp.toPx(), bottomStringY.toPx())) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 1 selected")
    }

    @Test
    fun horizontalFretDragAuditionsThePreviewPitch() {
        val auditionedPitches = mutableListOf<Int>()
        compose.setContent {
            MaterialTheme {
                TablatureApp(
                    initialDocument = scoreWithNote(),
                    persistLastTabDocument = false,
                    initialEditMode = true,
                    onAuditionNote = { pitch, _, _ -> auditionedPitches += pitch }
                )
            }
        }

        val score = compose.onNodeWithTag("tablature-score")
        val firstStringY = firstStringCenterY()
        score.performTouchInput {
            down(Offset(100.dp.toPx(), firstStringY.toPx()))
            moveTo(Offset(140.dp.toPx(), firstStringY.toPx()))
            up()
        }

        assertTrue("fret drag should audition the new fret pitch", 69 in auditionedPitches)
        score.assertContentDescriptionEquals("Tablature score: 1 note, 1 selected")
    }

    @Test
    fun verticalStringDragAuditionsTheDestinationPitch() {
        val auditionedPitches = mutableListOf<Int>()
        compose.setContent {
            MaterialTheme {
                TablatureApp(
                    initialDocument = scoreWithNote(),
                    persistLastTabDocument = false,
                    initialEditMode = true,
                    onAuditionNote = { pitch, _, _ -> auditionedPitches += pitch }
                )
            }
        }

        val score = compose.onNodeWithTag("tablature-score")
        val firstStringY = firstStringCenterY()
        score.performTouchInput {
            down(Offset(100.dp.toPx(), firstStringY.toPx()))
            moveTo(Offset(100.dp.toPx(), (firstStringY + 36.dp).toPx()))
            up()
        }

        // Moving the E-string note to G preserves its sounding pitch at fret 12 (MIDI 67).
        assertEquals("pitch of the note on its destination string", listOf(67), auditionedPitches)
        score.assertContentDescriptionEquals("Tablature score: 1 note, 1 selected")
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.drawEllipseAround(centerX: Float, centerY: Float) {
        val points = (0..12).map { index ->
            val angle = index * (2f * Math.PI.toFloat() / 12f)
            Offset(
                centerX + 28.dp.toPx() * kotlin.math.cos(angle),
                centerY + 12.dp.toPx() * kotlin.math.sin(angle)
            )
        }
        down(points.first())
        points.drop(1).forEach(::moveTo)
        up()
    }

    private fun firstStringCenterY(): androidx.compose.ui.unit.Dp {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val width = root.right - root.left
        val height = root.bottom - root.top
        val landscapeTablet = width > height && minOf(width, height) >= 600.dp
        return if (landscapeTablet) 18.dp else 8.dp
    }

    private fun emptyScore() = TabDocument(
        tuning = listOf(64, 59, 55, 50, 45, 40),
        events = emptyList()
    )

    private fun scoreWithNote() = TabDocument(
        tuning = listOf(64, 59, 55, 50, 45, 40),
        events = listOf(TabEvent(listOf(3, null, null, null, null, null)))
    )
}
