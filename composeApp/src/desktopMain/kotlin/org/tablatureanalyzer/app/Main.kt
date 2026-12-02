package org.tablatureanalyzer.app

import androidx.compose.runtime.LaunchedEffect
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

fun main(args: Array<String>) {
    System.setProperty("apple.awt.application.name", "Tablature Analyzer")
    val iconImage = loadDesktopIcon()
    val iconPainter = iconImage?.toComposeImageBitmap()?.let(::BitmapPainter)
    application {
        val initialDocument = args.firstOrNull()?.let { path ->
            runCatching { TabCodec.parse(File(path).readText()) }.getOrNull()
        }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Tablature Analyzer",
            icon = iconPainter,
            state = rememberWindowState(size = DpSize(1200.dp, 1100.dp))
        ) {
            TablatureApp(initialDocument)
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
