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
private fun TabScreenPreview(
    page: Int = 0,
    editMode: Boolean = false,
    controlsExpanded: Boolean = false,
    menuOpen: Boolean = false
) {
    TablatureApp(
        initialDocument = previewTab,
        persistLastTabDocument = false,
        initialPage = page,
        initialEditMode = editMode,
        initialControlsExpanded = controlsExpanded,
        initialMenuOpen = menuOpen
    )
}

@Preview(name = "Mobile portrait · Tab · view", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitTabViewPreview() = TabScreenPreview(page = 0)

@Preview(name = "Mobile portrait · Scales", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitScalesPreview() = TabScreenPreview(page = 1)

@Preview(name = "Mobile portrait · Chords", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitChordsPreview() = TabScreenPreview(page = 2)

@Preview(name = "Mobile portrait · Controls expanded", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitControlsPreview() = TabScreenPreview(editMode = true, controlsExpanded = true)

@Preview(name = "Mobile portrait · Pull-up controls", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitPullUpPreview() = TabScreenPreview(controlsExpanded = true)

@Preview(name = "Mobile portrait · Hamburger menu", device = "spec:width=393dp,height=873dp,dpi=420", showSystemUi = true)
@Composable
private fun MobilePortraitHamburgerPreview() = TabScreenPreview(menuOpen = true)

@Preview(name = "Mobile landscape · Tab · view", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeTabViewPreview() = TabScreenPreview(page = 0)

@Preview(name = "Mobile landscape · Scales", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeScalesPreview() = TabScreenPreview(page = 1)

@Preview(name = "Mobile landscape · Chords", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeChordsPreview() = TabScreenPreview(page = 2)

@Preview(name = "Mobile landscape · Controls expanded", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeControlsPreview() = TabScreenPreview(editMode = true, controlsExpanded = false)

@Preview(name = "Mobile landscape · Pull-up controls", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapePullUpPreview() = TabScreenPreview(editMode = true, controlsExpanded = true)

@Preview(name = "Mobile landscape · Hamburger menu", device = "spec:width=873dp,height=393dp,dpi=420", showSystemUi = true)
@Composable
private fun MobileLandscapeHamburgerPreview() = TabScreenPreview(menuOpen = true)

@Preview(name = "Tablet portrait · Tab · view", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitTabViewPreview() = TabScreenPreview(page = 0)

@Preview(name = "Tablet portrait · Scales", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitScalesPreview() = TabScreenPreview(page = 1)

@Preview(name = "Tablet portrait · Chords", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitChordsPreview() = TabScreenPreview(page = 2)

@Preview(name = "Tablet portrait · Controls expanded", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitControlsPreview() = TabScreenPreview(editMode = true, controlsExpanded = true)

@Preview(name = "Tablet portrait · Pull-up controls", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitPullUpPreview() = TabScreenPreview(controlsExpanded = true)

@Preview(name = "Tablet portrait · Hamburger menu", device = "spec:width=800dp,height=1280dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletPortraitHamburgerPreview() = TabScreenPreview(menuOpen = true)

@Preview(name = "Tablet landscape · Tab · view", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeTabViewPreview() = TabScreenPreview(page = 0)

@Preview(name = "Tablet landscape · Scales", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeScalesPreview() = TabScreenPreview(page = 1)

@Preview(name = "Tablet landscape · Chords", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeChordsPreview() = TabScreenPreview(page = 2)

@Preview(name = "Tablet landscape · Controls expanded", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeControlsPreview() = TabScreenPreview(editMode = true, controlsExpanded = true)

@Preview(name = "Tablet landscape · Pull-up controls", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapePullUpPreview() = TabScreenPreview(controlsExpanded = true)

@Preview(name = "Tablet landscape · Hamburger menu", device = "spec:width=1280dp,height=800dp,dpi=320", showSystemUi = true)
@Composable
private fun TabletLandscapeHamburgerPreview() = TabScreenPreview(menuOpen = true)
