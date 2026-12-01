package org.tablatureanalyzer.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

@Composable
actual fun PlatformMidiPlayerButton(document: TabDocument, replayEventIndex: Int?, durationPreviewRequestId: Int, playheadEventIndex: Int, selectedPlaybackRange: IntRange?, playbackResetRequestId: Int, onPlayingEvent: (Int?) -> Unit) {
    var playing by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(100) }
    var speedMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val callback by rememberUpdatedState(onPlayingEvent)
    val hasNotes = document.parts.any { part -> part.events.any { it.restDurationUnits == null && it.frets.any { fret -> fret != null && fret >= 0 } } }

    fun start(range: IntRange?, loop: Boolean, preview: Boolean = false) {
        if (!hasNotes) return
        error = null
        previewing = preview
        try {
            AndroidTabPlayback.start(document, range, loop, speed, callback, onFinished = {
                playing = false
                paused = false
                previewing = false
            })
            playing = true
            paused = false
        } catch (failure: Throwable) {
            playing = false
            paused = false
            error = failure.message ?: "Could not start audio playback."
            callback(null)
        }
    }

    LaunchedEffect(durationPreviewRequestId) {
        if (durationPreviewRequestId > 0) {
            val index = replayEventIndex ?: return@LaunchedEffect
            start(selectedNoteContextRangeAndroid(document, index), loop = false, preview = true)
        }
    }
    LaunchedEffect(playbackResetRequestId) {
        if (playbackResetRequestId > 0) {
            AndroidTabPlayback.stop()
            playing = false
            paused = false
            previewing = false
            callback(null)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            AndroidTabPlayback.stop()
            callback(null)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Button(
            onClick = {
                when {
                    playing && !paused && !previewing -> { AndroidTabPlayback.pause(); paused = true }
                    playing && paused && !previewing -> { AndroidTabPlayback.resume(); paused = false }
                    else -> {
                        val safeSelection = selectedPlaybackRange?.let { it.first.coerceAtLeast(0)..it.last.coerceAtMost(document.events.lastIndex) }
                            ?.takeIf { document.events.isNotEmpty() && it.first <= it.last }
                        val startRange = safeSelection ?: if (document.events.isNotEmpty()) playheadEventIndex.coerceIn(0, document.events.lastIndex)..document.events.lastIndex else null
                        start(startRange, loop = safeSelection != null)
                    }
                }
            },
            enabled = hasNotes,
            modifier = Modifier.semantics { contentDescription = if (playing && !paused) "Pause tab playback" else if (paused) "Resume tab playback" else "Play tab" }
        ) { Text(if (playing && !paused && !previewing) "Ⅱ Pause" else if (paused) "▶ Resume" else "▶ Play") }
        OutlinedButton(onClick = {
            AndroidTabPlayback.stop()
            playing = false
            paused = false
            previewing = false
            callback(null)
        }, enabled = playing) { Text("■ Stop") }
        Box {
            OutlinedButton(onClick = { speedMenu = true }, modifier = Modifier.semantics { contentDescription = "Playback speed $speed percent" }) { Text("${speed}% ▾") }
            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                listOf(200, 150, 100, 75, 50, 25).forEach { value ->
                    DropdownMenuItem(text = { Text("$value%") }, onClick = { speed = value; AndroidTabPlayback.setSpeed(value); speedMenu = false })
                }
            }
        }
        error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
    }
}

private fun selectedNoteContextRangeAndroid(document: TabDocument, selectedEvent: Int): IntRange? {
    val noteEvents = document.events.indices.filter { document.events[it].restDurationUnits == null && document.events[it].frets.any { fret -> fret != null } }
    if (noteEvents.isEmpty()) return null
    val position = noteEvents.indexOfFirst { it >= selectedEvent }.let { if (it < 0) noteEvents.lastIndex else it }
    return minOf(selectedEvent, noteEvents[(position - 4).coerceAtLeast(0)])..maxOf(selectedEvent, noteEvents[(position + 4).coerceAtMost(noteEvents.lastIndex)])
}

private data class AndroidSoundNote(val pitch: Int, val duration: Double, val program: Int, val isPercussion: Boolean)
private data class AndroidSoundEvent(val index: Int, val durationSeconds: Double, val tempoBpm: Int, val notes: List<AndroidSoundNote>)

private object AndroidTabPlayback {
    private const val SAMPLE_RATE = 22_050
    private val main = Handler(Looper.getMainLooper())
    private class Session(val track: AudioTrack, speed: Int) {
        @Volatile var worker: Thread? = null
        @Volatile var paused = false
        @Volatile var stopped = false
        @Volatile var speedPercent = speed
        val pauseLock = Object()
    }
    @Volatile private var current: Session? = null

    fun start(document: TabDocument, range: IntRange?, loop: Boolean, speed: Int, onEvent: (Int?) -> Unit, onFinished: () -> Unit) {
        stop()
        val plan = buildPlan(document, range)
        require(plan.isNotEmpty()) { "Add notes to the tab before playing." }
        val minBuffer = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minBuffer > 0) { "Android audio output is unavailable." }
        val audio = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(minBuffer, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        check(audio.state == AudioTrack.STATE_INITIALIZED) {
            audio.release()
            "Android audio output could not be initialized."
        }
        val session = Session(audio, speed)
        current = session
        val worker = Thread({
            try {
                audio.play()
                do {
                    for (event in plan) {
                        if (session.stopped) break
                        awaitResume(session)
                        if (session.stopped) break
                        main.post { onEvent(event.index) }
                        playEvent(session, event)
                    }
                } while (loop && !session.stopped)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: Throwable) {
                // AudioTrack may fail during device route changes; the UI is reset below.
            } finally {
                runCatching { audio.pause(); audio.flush(); audio.release() }
                if (current === session) {
                    current = null
                    main.post { onEvent(null); onFinished() }
                }
            }
        }, "tab-playback").apply { isDaemon = true }
        session.worker = worker
        worker.start()
    }

    fun pause() {
        current?.let { session -> session.paused = true; runCatching { session.track.pause() } }
    }
    fun resume() {
        current?.let { session ->
            session.paused = false
            synchronized(session.pauseLock) { session.pauseLock.notifyAll() }
            runCatching { session.track.play() }
        }
    }
    fun stop() {
        current?.let { session ->
            session.stopped = true
            session.paused = false
            synchronized(session.pauseLock) { session.pauseLock.notifyAll() }
            runCatching { session.track.pause(); session.track.flush() }
            session.worker?.interrupt()
        }
    }
    fun setSpeed(value: Int) { current?.speedPercent = value.coerceIn(25, 200) }

    private fun awaitResume(session: Session) {
        synchronized(session.pauseLock) { while (session.paused && !session.stopped) session.pauseLock.wait() }
    }

    private fun buildPlan(document: TabDocument, range: IntRange?): List<AndroidSoundEvent> {
        val timeline = document.activePart.takeIf { it.events.isNotEmpty() } ?: document.parts.firstOrNull { it.events.isNotEmpty() } ?: document.activePart
        val visits = playbackEventIndices(timeline.events)
        val selected = visits.withIndex().filter { (_, eventIndex) -> range == null || eventIndex in range }
        if (selected.isEmpty()) return emptyList()
        return selected.map { (_, eventIndex) ->
            val event = timeline.events[eventIndex]
            val divisions = timeline.divisions.coerceAtLeast(1)
            val unit = event.restDurationUnits ?: event.durationUnits.filterNotNull().maxOrNull()
                ?: event.lengthCodes.filterNotNull().maxOrNull()?.let { durationUnitsForLengthCode(it, divisions) }
                ?: divisions
            val bpm = timeline.tempoChanges.filter { it.eventIndex <= eventIndex }.maxByOrNull { it.eventIndex }?.beatsPerMinute ?: 120
            val seconds = unit.toDouble() / divisions * 60.0 / bpm.coerceIn(20, 400)
            val notes = document.parts.flatMap { part ->
                val partEvent = part.events.getOrNull(eventIndex) ?: return@flatMap emptyList()
                if (partEvent.restDurationUnits != null) return@flatMap emptyList()
                partEvent.frets.mapIndexedNotNull { string, fret ->
                    if (fret == null || fret < 0) null else {
                        val noteDuration = partEvent.durationUnits.getOrNull(string)?.toDouble()?.div(part.divisions.coerceAtLeast(1))
                            ?: partEvent.lengthCodes.getOrNull(string)?.let { durationUnitsForLengthCode(it, part.divisions).toDouble() / part.divisions.coerceAtLeast(1) }
                            ?: 1.0
                        AndroidSoundNote(
                            pitch = ((part.tuning.getOrNull(string) ?: return@mapIndexedNotNull null) + fret).coerceIn(0, 127),
                            duration = noteDuration.coerceIn(0.05, 8.0),
                            program = part.midiProgram.coerceIn(0, 127),
                            isPercussion = part.isPercussion,
                        )
                    }
                }
            }
            AndroidSoundEvent(eventIndex, seconds.coerceIn(0.04, 12.0), bpm.coerceIn(20, 400), notes)
        }.also { if (range != null) require(it.isNotEmpty()) { "No notes in the selected passage." } }
    }

    private fun playEvent(session: Session, event: AndroidSoundEvent) {
        val audio = session.track
        val duration = event.durationSeconds * 100.0 / session.speedPercent.coerceIn(25, 200)
        val frameCount = (duration * SAMPLE_RATE).toInt().coerceIn(1, SAMPLE_RATE * 12)
        val pcm = ShortArray(1024)
        var frame = 0
        while (frame < frameCount && !session.stopped) {
            awaitResume(session)
            if (session.stopped) break
            val count = minOf(pcm.size, frameCount - frame)
            for (i in 0 until count) {
                val t = (frame + i).toDouble() / SAMPLE_RATE
                var sample = 0.0
                event.notes.forEach { note ->
                    val noteSeconds = minOf(duration, note.duration * 60.0 / event.tempoBpm * 100.0 / session.speedPercent.coerceIn(25, 200))
                    if (note.isPercussion) {
                        sample += percussionSampleAt(note.pitch, note.program, frame + i, SAMPLE_RATE) * 0.78
                    } else if (t < noteSeconds) {
                        val frequency = 440.0 * Math.pow(2.0, (note.pitch - 69) / 12.0)
                        val attack = (1.0 - exp(-t * 70.0)).coerceIn(0.0, 1.0)
                        val release = if (t > noteSeconds * 0.82) ((noteSeconds - t) / (noteSeconds * 0.18)).coerceIn(0.0, 1.0) else 1.0
                        val family = note.program / 8
                        val secondHarmonic = when (family) { 0 -> 0.28; 2 -> 0.12; 3 -> 0.20; 4 -> 0.35; 6 -> 0.48; 7 -> 0.15; else -> 0.22 }
                        val thirdHarmonic = when (family) { 0 -> 0.12; 2 -> 0.04; 3 -> 0.10; 4 -> 0.24; 6 -> 0.32; 7 -> 0.06; else -> 0.10 }
                        val envelope = attack * release * 0.16
                        val phase = 2.0 * PI * frequency * t
                        sample += (sin(phase) * (1.0 - secondHarmonic - thirdHarmonic) + sin(phase * 2.01) * secondHarmonic + sin(phase * 3.0) * thirdHarmonic) * envelope
                    }
                }
                pcm[i] = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
            }
            val written = audio.write(pcm, 0, count, AudioTrack.WRITE_BLOCKING)
            if (written <= 0) break
            frame += written
        }
    }

}

actual fun PlatformAuditionNote(midiPitch: Int, midiProgram: Int, isPercussion: Boolean) =
    AndroidNoteAudition.play(midiPitch, midiProgram, isPercussion)

private object AndroidNoteAudition {
    private var requestId = 0
    private var currentTrack: AudioTrack? = null
    private var currentWorker: Thread? = null

    @Synchronized
    fun play(midiPitch: Int, midiProgram: Int, isPercussion: Boolean) {
        if (midiPitch !in 0..127) return
        val request = ++requestId
        currentWorker?.interrupt()
        currentTrack?.let { track -> runCatching { track.pause(); track.flush() } }
        currentTrack = null

        val worker = Thread({
            var audio: AudioTrack? = null
            try {
                val sampleRate = 22_050
                val sampleCount = sampleRate * 45 / 100
                val pcm = ByteArray(sampleCount * 2)
                val frequency = 440.0 * Math.pow(2.0, (midiPitch - 69) / 12.0)
                for (i in 0 until sampleCount) {
                    val t = i.toDouble() / sampleRate
                    val envelope = kotlin.math.exp(-5.0 * t) * (1.0 - kotlin.math.exp(-90.0 * t))
                    val tone = if (isPercussion) {
                        percussionSampleAt(midiPitch, midiProgram, i, sampleRate) * 0.8
                    } else {
                        (kotlin.math.sin(2.0 * Math.PI * frequency * t) * 0.68 +
                            kotlin.math.sin(2.0 * Math.PI * frequency * 2.01 * t) * 0.22 +
                            kotlin.math.sin(2.0 * Math.PI * frequency * 3.0 * t) * 0.10) * envelope
                    }
                    val sample = (tone * Short.MAX_VALUE * 0.7).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    pcm[i * 2] = sample.toByte()
                    pcm[i * 2 + 1] = (sample.toInt() shr 8).toByte()
                }
                val format = AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setBufferSizeInBytes(pcm.size).setTransferMode(AudioTrack.MODE_STATIC).build()
                audio = track
                track.write(pcm, 0, pcm.size)
                synchronized(this) {
                    if (requestId != request) return@Thread
                    currentTrack = track
                    track.play()
                }
                Thread.sleep(470)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: Throwable) {
                // A new fret preview can replace this short audition at any time.
            } finally {
                synchronized(this) {
                    if (currentTrack === audio) currentTrack = null
                    if (requestId == request) currentWorker = null
                    audio?.let { track -> runCatching { track.pause(); track.flush(); track.release() } }
                }
            }
        }, "tab-note-audition").apply { isDaemon = true }
        currentWorker = worker
        worker.start()
    }
}
