package org.tablatureanalyzer.android

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import org.tablatureanalyzer.app.TabDocument
import org.tablatureanalyzer.app.TabEvent
import org.tablatureanalyzer.app.TablatureApp

private val previewTab = TabDocument(
    tuning = listOf(64, 59, 55, 50, 45, 40),
    events = listOf(
        TabEvent(listOf(0, null, null, null, null, null)),
        TabEvent(listOf(null, 1, null, null, null, null)),
        TabEvent(listOf(null, null, 0, null, null, null)),
        TabEvent(listOf(null, null, null, 2, null, null), barAfter = true),
        TabEvent(listOf(null, null, 2, null, null, null)),
        TabEvent(listOf(null, null, null, 0, null, null)),
        TabEvent(listOf(null, null, null, null, 2, null)),
        TabEvent(listOf(null, null, null, null, null, 0), barAfter = true)
    )
)

@Composable
private fun TabScreenPreview(editMode: Boolean, controlsExpanded: Boolean = editMode) {
    TablatureApp(
        initialDocument = previewTab,
        persistLastTabDocument = false,
        initialEditMode = editMode,
        initialControlsExpanded = controlsExpanded
    )
}

@Preview(name = "Mobile portrait · view", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitViewPreview() = TabScreenPreview(editMode = false)

@Preview(name = "Mobile portrait · edit", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitEditPreview() = TabScreenPreview(editMode = true)

@Preview(name = "Mobile landscape · view", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeViewPreview() = TabScreenPreview(editMode = false)

@Preview(name = "Mobile landscape · edit", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeEditPreview() = TabScreenPreview(editMode = true, controlsExpanded = false)

@Preview(name = "Tablet portrait · view", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitViewPreview() = TabScreenPreview(editMode = false)

@Preview(name = "Tablet portrait · edit", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitEditPreview() = TabScreenPreview(editMode = true)

@Preview(name = "Tablet landscape · view", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeViewPreview() = TabScreenPreview(editMode = false)

@Preview(name = "Tablet landscape · edit", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeEditPreview() = TabScreenPreview(editMode = true)
