package org.tablatureanalyzer.android

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.tablatureanalyzer.app.PlatformPreferences
import org.tablatureanalyzer.app.TabCodec
import org.tablatureanalyzer.app.TabDocument
import org.tablatureanalyzer.app.TabEvent

@RunWith(AndroidJUnit4::class)
class TabRotationPersistenceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun openedTabAndEditModeSurviveActivityRecreation() {
        compose.waitForIdle()
        val openedTab = TabDocument(
            tuning = listOf(64, 59, 55, 50, 45, 40),
            events = listOf(TabEvent(listOf(3, null, null, null, null, null)))
        )
        PlatformPreferences.put("lastTabDocument", TabCodec.encodeInternal(openedTab))

        compose.onNodeWithContentDescription("Pull up to open Tab controls").performClick()
        compose.onNodeWithContentDescription("Edit mode").performClick()
        compose.waitForIdle()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        compose.onNodeWithTag("tablature-score")
            .assertContentDescriptionEquals("Tablature score: 1 note, 0 selected")
        compose.onNodeWithContentDescription("Pull up to open Tab controls").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Play tab").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit mode").assertIsDisplayed()
        compose.onNodeWithText("Select notes").assertIsDisplayed()
    }
}
