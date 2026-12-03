package org.tablatureanalyzer.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class TabSelectionControlsTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun desktopScoreUsesAvailableHeightForAdditionalStaffSystems() = runDesktopComposeUiTest {
        val document = TabDocument(
            tuning = listOf(64, 59, 55, 50, 45, 40),
            events = listOf(TabEvent(listOf(null, null, 5, null, null, null)))
        )
        setContent { MaterialTheme { TablatureApp(initialDocument = document, persistLastTabDocument = false) } }

        val scoreBounds = onNodeWithTag("tablature-score").getUnclippedBoundsInRoot()
        val scoreHeight = scoreBounds.bottom - scoreBounds.top
        assertTrue(scoreHeight >= 300.dp, "sparse desktop score should fill the viewport with multiple systems")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun desktopRectangleSelectsNotesInsideTheDrawnArea() = runDesktopComposeUiTest {
        val document = TabDocument(
            tuning = listOf(64, 59, 55, 50, 45, 40),
            events = listOf(
                TabEvent(listOf(null, null, 5, null, null, null)),
                TabEvent(listOf(null, null, null, 7, null, null))
            )
        )
        setContent { MaterialTheme { TablatureApp(initialDocument = document, persistLastTabDocument = false) } }

        onNodeWithContentDescription("Edit mode").performClick()
        onNodeWithTag("tablature-score").performTouchInput {
            down(Offset(80.dp.toPx(), 35.dp.toPx()))
            moveTo(Offset(190.dp.toPx(), 100.dp.toPx()))
            up()
        }

        onNodeWithTag("tablature-score")
            .assertContentDescriptionEquals("Tablature score: 2 notes, 2 selected")
        onNodeWithText("2 notes · frets 5–7").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun desktopEditModeExposesSelectionAndShowsSelectedFretSpan() = runDesktopComposeUiTest {
        val document = TabDocument(
            tuning = listOf(64, 59, 55, 50, 45, 40),
            events = listOf(
                TabEvent(listOf(null, null, 5, null, null, null)),
                TabEvent(listOf(null, null, null, 7, null, null))
            )
        )
        setContent { MaterialTheme { TablatureApp(initialDocument = document, persistLastTabDocument = false) } }

        onAllNodesWithText("Record from guitar").assertCountEquals(0)
        if (onAllNodesWithText("Selection").fetchSemanticsNodes().isNotEmpty()) {
            onNodeWithContentDescription("Edit mode").performClick()
        }
        onAllNodesWithText("Selection").assertCountEquals(0)
        onAllNodesWithText("Transpose").assertCountEquals(0)
        onNodeWithContentDescription("Edit mode").performClick()
        onNodeWithText("Record from guitar").assertIsDisplayed()
        onNodeWithText("Select notes").assertIsDisplayed()
        onNodeWithText("Selection").assertIsDisplayed()
        onNodeWithText("Transpose").assertIsDisplayed()
        onAllNodesWithText("Fret range & transpose ▾").assertCountEquals(0)
        onAllNodesWithText("Min").assertCountEquals(0)
        onAllNodesWithText("Max").assertCountEquals(0)

        onNodeWithText("Select notes").performClick()
        onNodeWithText("Select mode on").assertIsDisplayed()
        onNodeWithTag("tablature-score").performTouchInput {
            click(Offset(100.dp.toPx(), 50.dp.toPx()))
        }
        onNodeWithTag("tablature-score")
            .assertContentDescriptionEquals("Tablature score: 2 notes, 1 selected")

        onNodeWithText("Select all").performClick()
        onNodeWithTag("tablature-score")
            .assertContentDescriptionEquals("Tablature score: 2 notes, 2 selected")
        onNodeWithText("2 notes · frets 5–7").assertIsDisplayed()
        val firstControl = onNodeWithText("Copy").getUnclippedBoundsInRoot()
        val deleteControl = onNodeWithText("Delete 2").getUnclippedBoundsInRoot()
        val moveControl = onNodeWithText("Move ↓").getUnclippedBoundsInRoot()
        val firstMarker = onNodeWithContentDescription("Place bar line").getUnclippedBoundsInRoot()
        val lastMarker = onNodeWithContentDescription("Repeat end").getUnclippedBoundsInRoot()
        assertEquals(
            ((firstControl.top + firstControl.bottom) / 2).value.toDouble(),
            ((deleteControl.top + deleteControl.bottom) / 2).value.toDouble(),
            absoluteTolerance = 1.0
        )
        assertEquals(
            ((firstMarker.top + firstMarker.bottom) / 2).value.toDouble(),
            ((lastMarker.top + lastMarker.bottom) / 2).value.toDouble(),
            absoluteTolerance = 1.0
        )
        assertEquals(
            ((deleteControl.top + deleteControl.bottom) / 2).value.toDouble(),
            ((moveControl.top + moveControl.bottom) / 2).value.toDouble(),
            absoluteTolerance = 1.0
        )
        assertTrue(((moveControl.left + moveControl.right) / 2 - (firstControl.left + firstControl.right) / 2).value > 300f)

        onNodeWithContentDescription("Edit mode").performClick()
        onAllNodesWithText("Selection").assertCountEquals(0)
        onAllNodesWithText("Transpose").assertCountEquals(0)
        onAllNodesWithText("Select notes").assertCountEquals(0)
        onAllNodesWithText("Record from guitar").assertCountEquals(0)
    }
}
