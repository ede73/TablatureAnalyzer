package org.tablatureanalyzer.app


import androidx.compose.runtime.Composable

internal const val LAST_TAB_DOCUMENT_PREFERENCE = "lastTabDocument"

internal expect val IsAndroidPlatform: Boolean

@Composable
expect fun PlatformOpenTabButton(onBytes: (ByteArray) -> Unit)

@Composable
expect fun PlatformSaveMusicXmlButton(contents: String)

@Composable
expect fun PlatformSaveProjectButton(contents: String)

@Composable
expect fun PlatformMidiPlayerButton(document: TabDocument, replayEventIndex: Int?, durationPreviewRequestId: Int, playheadEventIndex: Int, selectedPlaybackRange: IntRange?, playbackResetRequestId: Int, onPlayingEvent: (Int?) -> Unit)

/** Play a brief preview when a tab note is added or edited. */
expect fun PlatformAuditionNote(midiPitch: Int, midiProgram: Int = 24, isPercussion: Boolean = false)

expect object PlatformPreferences {
    fun get(key: String): String?
    fun put(key: String, value: String)
}
