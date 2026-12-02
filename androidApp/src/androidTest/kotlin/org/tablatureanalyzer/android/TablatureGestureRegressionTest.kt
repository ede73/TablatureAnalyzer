package org.tablatureanalyzer.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.tablatureanalyzer.app.TabDocument
import org.tablatureanalyzer.app.TablatureApp

class TablatureGestureRegressionTest {
    @get:Rule
    val compose = createComposeRule()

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

        score.performTouchInput { click(Offset(100.dp.toPx(), 114.dp.toPx())) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        score.performTouchInput { drawEllipseAround(285.dp.toPx(), 114.dp.toPx()) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        compose.onNodeWithText("Select notes").performClick()

        score.performTouchInput { drawEllipseAround(100.dp.toPx(), 114.dp.toPx()) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 1 selected")

        score.performTouchInput { click(Offset(285.dp.toPx(), 114.dp.toPx())) }
        score.assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")

        score.performTouchInput { click(Offset(100.dp.toPx(), 114.dp.toPx())) }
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

    private fun emptyScore() = TabDocument(
        tuning = listOf(64, 59, 55, 50, 45, 40),
        events = emptyList()
    )
}
