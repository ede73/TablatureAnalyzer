package org.tablatureanalyzer.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay

fun main(args: Array<String>) = application {
    val initialDocument = args.firstOrNull()?.let { path ->
        runCatching { TabCodec.parse(File(path).readText()) }.getOrNull()
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Tablature Analyzer",
        state = rememberWindowState(size = DpSize(1200.dp, 1100.dp))
    ) {
        TablatureApp(initialDocument)
        if (System.getProperty("compose.aot.training-run") == "true") {
            LaunchedEffect(Unit) {
                // Let the initial editor draw once so the AOT archive includes startup code paths.
                delay(5_000)
                exitApplication()
            }
        }
    }
}
