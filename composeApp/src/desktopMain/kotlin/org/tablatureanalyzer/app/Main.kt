package org.tablatureanalyzer.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Taskbar
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.delay

private data class DesktopLayoutState(val label: String, val page: Int = 0, val edit: Boolean = false, val select: Boolean = false)

private val desktopLayoutStates = listOf(
    DesktopLayoutState("Tab view"),
    DesktopLayoutState("Scales", page = 1),
    DesktopLayoutState("Chords", page = 2),
    DesktopLayoutState("Tab edit", edit = true),
    DesktopLayoutState("Tab select", edit = true, select = true)
)

fun main(args: Array<String>) {
    System.setProperty("apple.awt.application.name", "Tablature Analyzer")
    val iconImage = loadDesktopIcon()
    val iconPainter = iconImage?.toComposeImageBitmap()?.let(::BitmapPainter)
    val initialPreviewState = args.firstOrNull { it.startsWith("--layout-preview=") }
        ?.substringAfter('=')
    application {
        val selectedPreviewState = desktopLayoutStates.firstOrNull {
            it.label.equals(initialPreviewState?.replace('-', ' '), ignoreCase = true)
        }
        val initialDocument = if (initialPreviewState != null) desktopLayoutPreviewDocument() else args.firstOrNull()?.takeUnless { it.startsWith("--") }?.let { path ->
            runCatching { TabCodec.parse(File(path).readText()) }.getOrNull()
        }
        Window(
            onCloseRequest = ::exitApplication,
            title = selectedPreviewState?.let { "Tablature Analyzer · Desktop ${it.label}" } ?: "Tablature Analyzer",
            icon = iconPainter,
            state = rememberWindowState(size = DpSize(1200.dp, 1100.dp))
        ) {
            key(selectedPreviewState) {
                TablatureApp(
                    initialDocument = initialDocument,
                    persistLastTabDocument = initialPreviewState == null,
                    initialEditMode = selectedPreviewState?.edit == true,
                    initialSelectMode = selectedPreviewState?.select == true,
                    initialPage = selectedPreviewState?.page ?: 0
                )
            }
            LaunchedEffect(Unit) {
                setDesktopTaskbarIcon(iconImage)
            }
            if (System.getProperty("compose.aot.training-run") == "true") {
                LaunchedEffect(Unit) {
                    // Let the initial editor draw once so the AOT archive includes startup code paths.
                    delay(5_000)
                    exitApplication()
                }
            }
        }
    }
}

private fun desktopLayoutPreviewDocument() = TabDocument(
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

private fun loadDesktopIcon(): BufferedImage? = Thread.currentThread().contextClassLoader
    .getResourceAsStream("TablatureAnalyzer.png")
    ?.use { ImageIO.read(it) }

private fun setDesktopTaskbarIcon(icon: BufferedImage?) {
    if (icon == null) return
    if (!Taskbar.isTaskbarSupported()) return

    val taskbar = Taskbar.getTaskbar()
    if (!taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) return
    taskbar.iconImage = icon
}
