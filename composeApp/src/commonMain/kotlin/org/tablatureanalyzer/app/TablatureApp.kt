package org.tablatureanalyzer.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ink = Color(0xFFE6ECE9)
private val green = Color(0xFF69C5A7)
private val paper = Color(0xFF121715)
private val surface = Color(0xFF1B2220)
private val surfaceRaised = Color(0xFF252F2B)
private val line = Color(0xFF74827D)
private val stringLine = Color(0xFFB1BCB7)
private val muted = Color(0xFFA5B0AB)
private val highlight = Color(0xFF79C7B2)
private val selection = Color(0xFF294A3F)
private val error = Color(0xFFF29A90)
private const val UNDO_HISTORY_LIMIT = 100
private const val SEMITONES_PER_OCTAVE = 12

private fun restoreLastTabDocument(): TabDocument? = PlatformPreferences.get(LAST_TAB_DOCUMENT_PREFERENCE)
    ?.let { runCatching { TabCodec.parse(it) }.getOrNull() }

private fun pitchClassOf(midiPitch: Int): Int = midiPitch.mod(SEMITONES_PER_OCTAVE)

private enum class MarkerPlacement { BAR, REPEAT_START, REPEAT_END }

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun TablatureApp(
    initialDocument: TabDocument? = null,
    persistLastTabDocument: Boolean = true,
    initialEditMode: Boolean = false,
    initialControlsExpanded: Boolean = false,
    initialPage: Int = 0,
    initialMenuOpen: Boolean = false,
    initialSelectMode: Boolean = false,
    onAuditionNote: (Int, Int, Boolean) -> Unit = { midiPitch, midiProgram, isPercussion ->
        PlatformAuditionNote(midiPitch, midiProgram, isPercussion)
    }
) {
    var document by remember {
        mutableStateOf(initialDocument ?: restoreLastTabDocument() ?: TabDocument(listOf(64, 59, 55, 50, 45, 40), emptyList()))
    }
    LaunchedEffect(document, persistLastTabDocument) {
        if (persistLastTabDocument) PlatformPreferences.put(LAST_TAB_DOCUMENT_PREFERENCE, TabCodec.encodeInternal(document))
    }
    var selectedEvent by remember { mutableIntStateOf(-1) }
    var selectedString by remember { mutableIntStateOf(-1) }
    var playheadEventIndex by remember { mutableIntStateOf(0) }
    var editMode by remember { mutableStateOf(initialEditMode) }
    var selectionClipboard by remember { mutableStateOf<TabNoteClipboard?>(null) }
    var playbackResetRequestId by remember { mutableIntStateOf(0) }
    var selectedPlaybackRange by remember { mutableStateOf<IntRange?>(null) }
    var undoHistory by remember { mutableStateOf(emptyList<TabDocument>()) }
    var redoHistory by remember { mutableStateOf(emptyList<TabDocument>()) }
    var lastUndoCoalesceKey by remember { mutableStateOf<String?>(null) }
    var historyResetRequestId by remember { mutableIntStateOf(0) }
    fun updateDocument(next: TabDocument, coalesceKey: String? = null) {
        if (next == document) return
        if (coalesceKey == null || coalesceKey != lastUndoCoalesceKey) {
            undoHistory = (undoHistory + document).takeLast(UNDO_HISTORY_LIMIT)
        }
        redoHistory = emptyList()
        lastUndoCoalesceKey = coalesceKey
        document = next
    }
    fun loadDocument(next: TabDocument) {
        playbackResetRequestId += 1
        document = next
        undoHistory = emptyList()
        redoHistory = emptyList()
        lastUndoCoalesceKey = null
        historyResetRequestId += 1
        selectedEvent = -1
        selectedString = -1
        playheadEventIndex = 0
        selectedPlaybackRange = null
    }
    fun undoDocument() {
        val previous = undoHistory.lastOrNull() ?: return
        undoHistory = undoHistory.dropLast(1)
        redoHistory = (redoHistory + document).takeLast(UNDO_HISTORY_LIMIT)
        lastUndoCoalesceKey = null
        document = previous
        historyResetRequestId += 1
        selectedEvent = -1
        selectedString = -1
        playheadEventIndex = playheadEventIndex.coerceIn(0, previous.events.lastIndex.coerceAtLeast(0))
        selectedPlaybackRange = null
    }
    fun redoDocument() {
        val next = redoHistory.lastOrNull() ?: return
        redoHistory = redoHistory.dropLast(1)
        undoHistory = (undoHistory + document).takeLast(UNDO_HISTORY_LIMIT)
        lastUndoCoalesceKey = null
        document = next
        historyResetRequestId += 1
        selectedEvent = -1
        selectedString = -1
        playheadEventIndex = playheadEventIndex.coerceIn(0, next.events.lastIndex.coerceAtLeast(0))
        selectedPlaybackRange = null
    }
    val storedTempo = document.tempoChanges.firstOrNull { it.eventIndex == 0 }?.beatsPerMinute ?: 120
    var tempoInput by remember { mutableStateOf(storedTempo.toString()) }
    LaunchedEffect(storedTempo) {
        if (tempoInput.toIntOrNull() != storedTempo) tempoInput = storedTempo.toString()
    }
    var page by remember { mutableIntStateOf(initialPage.coerceIn(0, 2)) }
    LaunchedEffect(page) {
        if (page != 0) editMode = false
    }
    PlatformAudioTestControl { page = it }
    var defaultNaming by remember {
        mutableStateOf(ChordNamingSystem.values().firstOrNull { it.name == PlatformPreferences.get("defaultNaming") } ?: ChordNamingSystem.US)
    }
    var tabNamingOverride by remember {
        mutableStateOf(ChordNamingSystem.values().firstOrNull { it.name == PlatformPreferences.get("tabNamingOverride") })
    }
    var chordNamingOverride by remember {
        mutableStateOf(ChordNamingSystem.values().firstOrNull { it.name == PlatformPreferences.get("chordNamingOverride") })
    }
    val tabNaming = tabNamingOverride ?: defaultNaming
    val chordNaming = chordNamingOverride ?: defaultNaming
    LaunchedEffect(defaultNaming, tabNamingOverride, chordNamingOverride) {
        PlatformPreferences.put("defaultNaming", defaultNaming.name)
        PlatformPreferences.put("tabNamingOverride", tabNamingOverride?.name ?: "DEFAULT")
        PlatformPreferences.put("chordNamingOverride", chordNamingOverride?.name ?: "DEFAULT")
    }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var openError by remember { mutableStateOf<String?>(null) }
    var showNewTabConfirmation by remember { mutableStateOf(false) }
    var openTabControlsRequest by remember { mutableIntStateOf(if (initialMenuOpen) 1 else 0) }
    var playingEventIndex by remember { mutableIntStateOf(-1) }
    var upcomingNoteZoomEnabled by remember {
        mutableStateOf(PlatformPreferences.get("upcomingNoteZoomEnabled")?.toBooleanStrictOrNull() ?: true)
    }
    LaunchedEffect(upcomingNoteZoomEnabled) {
        PlatformPreferences.put("upcomingNoteZoomEnabled", upcomingNoteZoomEnabled.toString())
    }
    var durationEditedEventIndex by remember { mutableIntStateOf(-1) }
    var durationPreviewRequestId by remember { mutableIntStateOf(0) }
    val chordDatabase = ChordDatabase.BuiltIn
    val chordDatabaseLoaded = true
    MaterialTheme(colorScheme = darkColorScheme(
        primary = green,
        onPrimary = paper,
        secondary = highlight,
        onSecondary = paper,
        background = paper,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceRaised,
        onSurfaceVariant = muted,
        outline = line
    )) {
        BoxWithConstraints(Modifier.fillMaxSize().background(paper)) {
            // Use the shorter window edge so a phone stays in the compact
            // controls-drawer layout after rotating to landscape.
            val phoneLayout = minOf(maxWidth, maxHeight) < 600.dp
            val phoneLandscape = IsAndroidPlatform && phoneLayout && maxWidth > maxHeight
            val tabletLayout = IsAndroidPlatform && !phoneLayout
            val tabletLandscape = tabletLayout && maxWidth > maxHeight
            val appStringGap = if (phoneLayout) 20.dp else 32.dp
            val tabControlsMaxHeight = if (tabletLandscape) {
                (maxHeight - 32.dp).coerceAtLeast(0.dp)
            } else {
                (maxHeight * 0.42f).coerceAtMost(if (tabletLayout) 560.dp else 440.dp)
            }
            fun requestNewTab() {
                val hasContent = document.events.isNotEmpty() ||
                    document.tempoChanges != listOf(TabTempoChange(0, 120)) ||
                    document.timeSignatures != listOf(TabTimeSignatureChange(0, 4, 4))
                if (hasContent) showNewTabConfirmation = true
                else loadDocument(TabDocument(document.tuning, emptyList()))
            }
            val editorFileActions: @Composable FlowRowScope.() -> Unit = {
                OutlinedButton(onClick = ::requestNewTab) { Text("New") }
                PlatformOpenTabButton(onBytes = { bytes ->
                    runCatching { TabCodec.parse(bytes) }
                        .onSuccess(::loadDocument)
                        .onFailure { openError = it.message ?: "Could not read this file." }
                })
                OutlinedButton(onClick = { showImport = true }) { Text("Paste") }
                PlatformSaveProjectButton(TabCodec.encodeInternal(document))
                if (document.hasUnplayableNotes()) {
                    OutlinedButton(onClick = {}, enabled = false) { Text("Fix fret errors before MusicXML") }
                } else {
                    PlatformSaveMusicXmlButton(MusicXmlCodec.encode(document))
                }
            }
            val editorHistoryActions: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = ::undoDocument, enabled = editMode && undoHistory.isNotEmpty()) { Text("↶ Undo") }
                    OutlinedButton(onClick = ::redoDocument, enabled = editMode && redoHistory.isNotEmpty()) { Text("↷ Redo") }
                }
            }
            val editorHeader: @Composable () -> Unit = {
                if (page == 0) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        editorFileActions()
                        OutlinedButton(onClick = ::undoDocument, enabled = editMode && undoHistory.isNotEmpty()) { Text("↶ Undo") }
                        OutlinedButton(onClick = ::redoDocument, enabled = editMode && redoHistory.isNotEmpty()) { Text("↷ Redo") }
                        OutlinedTextField(
                            value = tempoInput,
                            onValueChange = { value ->
                                tempoInput = value.filter(Char::isDigit).take(3)
                                tempoInput.toIntOrNull()?.takeIf { it in 20..400 }?.let { bpm ->
                                    updateDocument(document.copy(tempoChanges = listOf(TabTempoChange(0, bpm)) + document.tempoChanges.filter { it.eventIndex > 0 }), "tempo")
                                }
                            },
                            modifier = Modifier.width(90.dp),
                            enabled = editMode,
                            label = { Text("BPM") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                        if (!phoneLayout) PlatformMidiPlayerButton(document, durationEditedEventIndex.takeIf { page == 0 && it >= 0 }, durationPreviewRequestId, playheadEventIndex, selectedPlaybackRange, playbackResetRequestId) { eventIndex -> playingEventIndex = eventIndex ?: -1 }
                        OutlinedButton(onClick = {
                            playheadEventIndex = 0
                            selectedPlaybackRange = null
                        }) { Text("⏮ Start") }
                        RadioOption("Preview next note", upcomingNoteZoomEnabled) {
                            upcomingNoteZoomEnabled = !upcomingNoteZoomEnabled
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (editMode) {
                        GuitarInputPanel(GuitarInputMode.TAB_RECORD, document.tuning, tabNaming, compactLandscape = phoneLandscape || tabletLandscape) { pitches, _ ->
                            val event = tabEventForPitches(document.tuning, pitches) ?: return@GuitarInputPanel
                            val eventIndex = document.events.size
                            updateDocument(document.copy(events = document.events + event))
                            selectedEvent = eventIndex
                            selectedString = event.frets.indexOfFirst { it != null }
                            playheadEventIndex = eventIndex
                        }
                    }
                }
            }
            val phonePlaybackButton: @Composable () -> Unit = {
                PlatformMidiPlayerButton(document, durationEditedEventIndex.takeIf { it >= 0 }, durationPreviewRequestId, playheadEventIndex, selectedPlaybackRange, playbackResetRequestId) { eventIndex -> playingEventIndex = eventIndex ?: -1 }
            }
            val phonePlaybackOptions: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = tempoInput,
                            onValueChange = { value ->
                                tempoInput = value.filter(Char::isDigit).take(3)
                                tempoInput.toIntOrNull()?.takeIf { it in 20..400 }?.let { bpm ->
                                    updateDocument(document.copy(tempoChanges = listOf(TabTempoChange(0, bpm)) + document.tempoChanges.filter { it.eventIndex > 0 }), "tempo")
                                }
                            },
                            modifier = Modifier.width(92.dp),
                            label = { Text("BPM") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                        OutlinedButton(onClick = { playheadEventIndex = 0; selectedPlaybackRange = null }) { Text("⏮ Start") }
                    }
                    RadioOption("Preview next note", upcomingNoteZoomEnabled) { upcomingNoteZoomEnabled = !upcomingNoteZoomEnabled }
                }
            }
            val phoneRecordingControls: @Composable () -> Unit = {
                GuitarInputPanel(GuitarInputMode.TAB_RECORD, document.tuning, tabNaming, compactPortrait = true) { pitches, _ ->
                    val event = tabEventForPitches(document.tuning, pitches) ?: return@GuitarInputPanel
                    val eventIndex = document.events.size
                    updateDocument(document.copy(events = document.events + event))
                    selectedEvent = eventIndex
                    selectedString = event.frets.indexOfFirst { it != null }
                    playheadEventIndex = eventIndex
                }
            }
        Row(Modifier.fillMaxSize()) {
            if (phoneLandscape) {
                Column(
                    Modifier.width(64.dp).fillMaxHeight().background(surface).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    listOf("Tab", "Scales", "Chords").forEachIndexed { index, label ->
                        Box(
                            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 3.dp, vertical = 3.dp)
                                .background(if (page == index) selection else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable { page = index },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, maxLines = 1, color = if (page == index) green else muted, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { openTabControlsRequest++ }, modifier = Modifier.semantics { contentDescription = "Open menu" }) {
                        Text("☰", color = green, fontSize = 18.sp)
                    }
                    NamingSelector("Default", defaultNaming, allowDefault = false) { defaultNaming = it ?: ChordNamingSystem.US }
                }
            }
        Column(
            Modifier.weight(1f).fillMaxHeight().background(paper).padding(horizontal = if (phoneLayout) 4.dp else 18.dp, vertical = if (phoneLayout) 2.dp else 14.dp)
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || (!event.isMetaPressed && !event.isCtrlPressed)) false
                    else when {
                        editMode && event.key == Key.Z && event.isShiftPressed && redoHistory.isNotEmpty() -> { redoDocument(); true }
                        editMode && event.key == Key.Z && !event.isShiftPressed && undoHistory.isNotEmpty() -> { undoDocument(); true }
                        editMode && event.key == Key.Y && redoHistory.isNotEmpty() -> { redoDocument(); true }
                        else -> false
                    }
                }
        ) {
            if (!phoneLandscape) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TabRow(selectedTabIndex = page, modifier = Modifier.weight(1f)) {
                    listOf("Tab editor", "Scales", "Chords").forEachIndexed { i, label ->
                        Tab(selected = page == i, onClick = { page = i }, text = { Text(if (phoneLayout && i == 0) "Tab" else label, maxLines = 1) })
                    }
                }
                if (phoneLayout && page == 0) {
                    IconButton(onClick = { openTabControlsRequest++ }, modifier = Modifier.semantics { contentDescription = "Open menu" }) {
                        Text("☰", color = green, fontSize = 20.sp)
                    }
                } else if (!phoneLayout) {
                    NamingSelector("Default", defaultNaming, allowDefault = false) { defaultNaming = it ?: ChordNamingSystem.US }
                    if (tabletLayout && page == 0) {
                        IconButton(onClick = { openTabControlsRequest++ }, modifier = Modifier.semantics { contentDescription = "Open menu" }) {
                            Text("☰", color = green, fontSize = 20.sp)
                        }
                    }
                }
            }
            if (!phoneLayout && !tabletLayout) editorHeader()
            if (!phoneLandscape) Spacer(Modifier.height(6.dp))
            if (page == 0) {
                EditorPage(
                    document = document,
                    selectedEvent = selectedEvent,
                    selectedString = selectedString,
                    playingEventIndex = playingEventIndex,
                    playheadEventIndex = playheadEventIndex,
                    upcomingNoteZoomEnabled = upcomingNoteZoomEnabled,
                    editMode = editMode,
                    onEditModeChange = { editMode = it },
                    selectionClipboard = selectionClipboard,
                    onCopyNotes = { positions -> selectionClipboard = copySelectedNotes(document, positions) },
                    onCutNotes = { positions ->
                        selectionClipboard = copySelectedNotes(document, positions)
                        updateDocument(cutSelectedNotes(document, positions))
                    },
                    onPasteNotes = { clipboard, targetEvent ->
                        val insertionIndex = targetEvent.coerceIn(0, document.events.size)
                        val pasted = pasteSelectedNotes(document, clipboard, insertionIndex)
                        if (pasted != document) updateDocument(pasted)
                        playheadEventIndex = insertionIndex + clipboard.events.size
                        clipboard.events.flatMapIndexed { offset, event ->
                            event.frets.mapIndexedNotNull { stringIndex, fret ->
                                NotePosition(insertionIndex + offset, stringIndex).takeIf { fret != null }
                            }
                        }.toSet()
                    },
                    onTransposeSelectedNotes = { positions, semitones ->
                        val result = transposeSelectedNotes(document, positions, semitones)
                        if (result.applied) updateDocument(result.document)
                        result.movedSelection
                    },
                    historyResetRequestId = historyResetRequestId,
                    naming = tabNaming,
                    namingOverride = tabNamingOverride,
                    onNamingOverride = { tabNamingOverride = it },
                    phoneLayout = phoneLayout,
                    phoneLandscape = phoneLandscape,
                    tabletLayout = tabletLayout,
                    tabletLandscape = tabletLandscape,
                    selectedPlaybackRange = selectedPlaybackRange,
                    openControlsRequest = openTabControlsRequest,
                    controlsSheetMaxHeight = if ((phoneLayout && !phoneLandscape) || tabletLayout) tabControlsMaxHeight else 0.dp,
                    fileActions = { FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { editorFileActions() } },
                    historyActions = editorHistoryActions,
                    phonePlaybackButton = phonePlaybackButton,
                    phonePlaybackOptions = phonePlaybackOptions,
                    phoneRecordingControls = phoneRecordingControls,
                    initialControlsExpanded = initialControlsExpanded,
                    initialSelectMode = initialSelectMode,
                    actions = EditorPageActions(
                        onSelectPart = { partId ->
                            if (partId != document.activePart.id) {
                                document = document.selectPart(partId)
                                selectedEvent = -1
                                selectedString = -1
                                selectedPlaybackRange = null
                                playheadEventIndex = 0
                                historyResetRequestId += 1
                            }
                        },
                        onAddPart = { preset ->
                            updateDocument(document.addInstrument(preset))
                            selectedEvent = -1
                            selectedString = -1
                            selectedPlaybackRange = null
                            playheadEventIndex = 0
                            historyResetRequestId += 1
                        },
                        onSetPartProgram = { program ->
                            updateDocument(document.updatePart(document.activePart.id) { it.copy(midiProgram = program) })
                        },
                        onSetPlaybackStart = { playheadEventIndex = it },
                        onPlaybackSelectionChanged = { selectedPlaybackRange = it },
                        onSelect = { event, string ->
                            selectedEvent = event
                            selectedString = string
                        },
                        onMove = { event, from, target ->
                            val updated = moveNote(document, event, from, target)
                            if (updated != document) {
                                updateDocument(updated)
                                selectedEvent = event
                                selectedString = target
                                updated.tuning.getOrNull(target)
                                    ?.plus(updated.events.getOrNull(event)?.frets?.getOrNull(target) ?: 0)
                                    ?.let { onAuditionNote(it, updated.activePart.midiProgram, updated.activePart.isPercussion) }
                            }
                        },
                        onSetFret = { event, string, fret ->
                            val updated = setNoteFret(document, event, string, fret)
                            updateDocument(updated)
                        },
                        onAuditionFret = { string, fret ->
                            document.activePart.tuning.getOrNull(string)?.plus(fret)
                                ?.let { onAuditionNote(it, document.activePart.midiProgram, document.activePart.isPercussion) }
                        },
                        onMoveDirection = { selection, direction ->
                            val notesToMove = selection.ifEmpty {
                                if (selectedEvent >= 0 && selectedString >= 0) {
                                    setOf(NotePosition(selectedEvent, selectedString))
                                } else {
                                    emptySet()
                                }
                            }
                            val result = moveNotesInDirection(document, notesToMove, direction)
                            if (result.applied) {
                                updateDocument(result.document)
                                result.movedSelection.singleOrNull()?.let { moved ->
                                    selectedEvent = moved.eventIndex
                                    selectedString = moved.stringIndex
                                }
                            }
                            if (result.applied) result.movedSelection else selection
                        },
                        onAdd = { event, string, fret, lengthCode, insertAtNewEvent ->
                            updateDocument(addNoteAt(document, event, string, fret, lengthCode, insertAtNewEvent))
                            selectedEvent = event.coerceIn(0, document.events.lastIndex.coerceAtLeast(0))
                            selectedString = string
                            document.tuning.getOrNull(string)?.plus(fret)
                                ?.let { onAuditionNote(it, document.activePart.midiProgram, document.activePart.isPercussion) }
                        },
                        onSetLength = { positions, code ->
                            updateDocument(setNoteLengthsAt(document, positions, code))
                            durationEditedEventIndex = selectedEvent.takeIf { eventIndex ->
                                eventIndex >= 0 && positions.any { it.eventIndex == eventIndex }
                            } ?: positions.minOfOrNull { it.eventIndex } ?: -1
                            durationPreviewRequestId += 1
                        },
                        onConvertToRest = { eventIndices ->
                            updateDocument(convertEventsToRests(document, eventIndices))
                            selectedEvent = -1
                            selectedString = -1
                        },
                        onRemoveRest = { eventIndex ->
                            updateDocument(removeRestAt(document, eventIndex))
                        },
                        onSetRestLength = { eventIndex, code ->
                            updateDocument(setRestLengthAt(document, eventIndex, code))
                            durationEditedEventIndex = eventIndex
                            durationPreviewRequestId += 1
                        },
                        onRemoveBar = { eventIndex ->
                            updateDocument(removeMeasureMarker(document, eventIndex))
                        },
                        onAddBar = { eventIndex ->
                            updateDocument(addMeasureBar(document, eventIndex))
                        },
                        onAddRepeatStart = { eventIndex ->
                            updateDocument(addRepeatStart(document, eventIndex))
                        },
                        onAddRepeatEnd = { eventIndex ->
                            updateDocument(addRepeatEnd(document, eventIndex))
                        },
                        onAdjustRepeatCount = { eventIndex, delta ->
                            updateDocument(adjustRepeatCount(document, eventIndex, delta), "repeat-count-$eventIndex")
                        },
                        onMoveBar = { fromEvent, toEvent ->
                            val moved = moveMeasureBar(document, fromEvent, toEvent)
                            val didMove = moved != document
                            updateDocument(moved)
                            didMove
                        },
                        onDeleteNotes = { positions ->
                            val updated = positions
                                .sortedWith(compareByDescending<NotePosition> { it.eventIndex }.thenByDescending { it.stringIndex })
                                .fold(document) { current, position -> deleteNoteAt(current, position.eventIndex, position.stringIndex) }
                            updateDocument(updated)
                            selectedEvent = -1
                            selectedString = -1
                        },
                        onGroupTransform = { request ->
                            val result = applyGroupFretOperation(document, request)
                            if (result.applied) {
                                val coalesceKey = request.operation.takeIf { it != GroupFretOperation.TRANSPOSE }
                                    ?.let { "fret-range-$it" }
                                updateDocument(result.document, coalesceKey)
                                selectedEvent = -1
                                selectedString = -1
                            }
                            result
                        },
                    ),
                )
            } else if (page == 1) {
                ScalePage(document.tuning, chordDatabase, chordDatabaseLoaded, defaultNaming, appStringGap.takeIf { IsAndroidPlatform }, compactLayout = phoneLayout)
            } else {
                ChordPage(
                    tuning = document.tuning,
                    database = chordDatabase,
                    databaseLoaded = chordDatabaseLoaded,
                    naming = chordNaming,
                    namingOverride = chordNamingOverride,
                    onNamingOverride = { chordNamingOverride = it },
                    compactLandscape = phoneLandscape || tabletLandscape,
                    tablatureStringGap = appStringGap.takeIf { IsAndroidPlatform },
                    compactPortrait = phoneLayout && !phoneLandscape,
                )
            }
        }
        }
        if (showImport) {
            AlertDialog(onDismissRequest = { showImport = false }, title = { Text("Paste tab, MusicXML, or project") },
                text = {
                    Column {
                        Box(Modifier.fillMaxWidth().height(132.dp).background(surfaceRaised, RoundedCornerShape(8.dp)).padding(10.dp)) {
                            if (importText.isEmpty()) Text("Paste tab text here", color = muted, fontSize = 13.sp)
                            BasicTextField(
                                value = importText,
                                onValueChange = { importText = it; importError = null },
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                textStyle = LocalTextStyle.current.copy(color = ink, fontSize = 13.sp)
                            )
                        }
                        importError?.let { Text(it, color = error, fontSize = 12.sp) }
                    }
                }, confirmButton = { Button(onClick = {
                    runCatching { TabCodec.parse(importText) }.onSuccess { parsed ->
                        loadDocument(parsed)
                        importText = ""
                        importError = null
                        showImport = false
                    }.onFailure { importError = it.message ?: "Could not read this tab." }
                }, enabled = importText.isNotBlank()) { Text("Load") } }, dismissButton = { TextButton(onClick = { showImport = false }) { Text("Cancel") } })
        }
        if (showNewTabConfirmation) {
            AlertDialog(
                onDismissRequest = { showNewTabConfirmation = false },
                title = { Text("Start a new tab?") },
                text = { Text("Clear the current notes, bars, repeats, and tempo changes? The current tuning will be kept.") },
                confirmButton = {
                    Button(onClick = {
                        loadDocument(TabDocument(document.tuning, emptyList()))
                        showNewTabConfirmation = false
                    }) { Text("Clear tab") }
                },
                dismissButton = { TextButton(onClick = { showNewTabConfirmation = false }) { Text("Cancel") } }
            )
        }
        openError?.let { message ->
            AlertDialog(
                onDismissRequest = { openError = null },
                title = { Text("Could not open file") },
                text = { Text(message) },
                confirmButton = { TextButton(onClick = { openError = null }) { Text("OK") } }
            )
        }
        }
    }
}

@Composable
private fun NamingSelector(
    label: String,
    selected: ChordNamingSystem?,
    allowDefault: Boolean = true,
    inherited: ChordNamingSystem = ChordNamingSystem.US,
    onSelect: (ChordNamingSystem?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val shown = selected ?: inherited
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
            Text("$label: ${shown.shortLabel} ▾", fontSize = 11.sp, maxLines = 1)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            if (allowDefault) DropdownMenuItem(text = { Text("Use default (${inherited.label})") }, onClick = { onSelect(null); expanded = false })
            ChordNamingSystem.values().forEach { system ->
                DropdownMenuItem(text = { Text(system.label) }, onClick = { onSelect(system); expanded = false })
            }
        }
    }
}

@Composable
private fun PartSelector(
    document: TabDocument,
    onSelect: (String) -> Unit,
    onAdd: (TabInstrumentPreset) -> Unit,
    onSetProgram: (Int) -> Unit,
    compactLayout: Boolean = false
) {
    var partsExpanded by remember { mutableStateOf(false) }
    var addExpanded by remember { mutableStateOf(false) }
    var programMenuExpanded by remember { mutableStateOf(false) }
    val selectorContent: @Composable () -> Unit = {
        if (document.parts.size > 1) {
            Box {
                TextButton(onClick = { partsExpanded = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                    Text("Channel: ${document.activePart.name} ▾", fontSize = 11.sp, maxLines = 1)
                }
                DropdownMenu(partsExpanded, onDismissRequest = { partsExpanded = false }) {
                    document.parts.forEach { part ->
                        DropdownMenuItem(
                            text = { Text("${if (part.id == document.activePart.id) "✓ " else ""}${part.name}") },
                            onClick = { onSelect(part.id); partsExpanded = false }
                        )
                    }
                }
            }
        } else {
            Text("Channel: ${document.activePart.name}", fontSize = 11.sp, color = muted, maxLines = 1)
        }
        Box {
            OutlinedButton(onClick = { addExpanded = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text("+ Add instrument", fontSize = 11.sp, maxLines = 1)
            }
            DropdownMenu(addExpanded, onDismissRequest = { addExpanded = false }) {
                TabInstrumentPreset.values().forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(preset.displayName) },
                        onClick = { onAdd(preset); addExpanded = false }
                    )
                }
            }
        }
        Box {
            val midiProgramNames = GeneralMidiPrograms.namesFor(document.activePart)
            val midiProgramName = midiProgramNames.getOrElse(document.activePart.midiProgram) { "Unknown" }
            OutlinedButton(
                onClick = { programMenuExpanded = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("MIDI: $midiProgramName ▾", fontSize = 11.sp, maxLines = 1)
            }
            DropdownMenu(programMenuExpanded, onDismissRequest = { programMenuExpanded = false }) {
                midiProgramNames.forEachIndexed { program, name ->
                    DropdownMenuItem(
                        text = { Text("${if (program == document.activePart.midiProgram) "✓ " else ""}${program + 1}. $name") },
                        onClick = { onSetProgram(program); programMenuExpanded = false }
                    )
                }
            }
        }
    }
    if (compactLayout) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) { selectorContent() }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { selectorContent() }
    }
}

private object GeneralMidiPrograms {
    private val gmPrograms = """
        Acoustic Grand Piano|Bright Acoustic Piano|Electric Grand Piano|Honky-tonk Piano|Electric Piano 1|Electric Piano 2|Harpsichord|Clavinet|
        Celesta|Glockenspiel|Music Box|Vibraphone|Marimba|Xylophone|Tubular Bells|Dulcimer|
        Drawbar Organ|Percussive Organ|Rock Organ|Church Organ|Reed Organ|Accordion|Harmonica|Tango Accordion|
        Acoustic Guitar (nylon)|Acoustic Guitar (steel)|Electric Guitar (jazz)|Electric Guitar (clean)|Electric Guitar (muted)|Overdriven Guitar|Distortion Guitar|Guitar harmonics|
        Acoustic Bass|Electric Bass (finger)|Electric Bass (pick)|Fretless Bass|Slap Bass 1|Slap Bass 2|Synth Bass 1|Synth Bass 2|
        Violin|Viola|Cello|Contrabass|Tremolo Strings|Pizzicato Strings|Orchestral Harp|Timpani|
        String Ensemble 1|String Ensemble 2|Synth Strings 1|Synth Strings 2|Choir Aahs|Voice Oohs|Synth Voice|Orchestra Hit|
        Trumpet|Trombone|Tuba|Muted Trumpet|French Horn|Brass Section|Synth Brass 1|Synth Brass 2|
        Soprano Sax|Alto Sax|Tenor Sax|Baritone Sax|Oboe|English Horn|Bassoon|Clarinet|
        Piccolo|Flute|Recorder|Pan Flute|Blown Bottle|Shakuhachi|Whistle|Ocarina|
        Lead 1 (square)|Lead 2 (sawtooth)|Lead 3 (calliope)|Lead 4 (chiff)|Lead 5 (charang)|Lead 6 (voice)|Lead 7 (fifths)|Lead 8 (bass + lead)|
        Pad 1 (new age)|Pad 2 (warm)|Pad 3 (polysynth)|Pad 4 (choir)|Pad 5 (bowed)|Pad 6 (metallic)|Pad 7 (halo)|Pad 8 (sweep)|
        FX 1 (rain)|FX 2 (soundtrack)|FX 3 (crystal)|FX 4 (atmosphere)|FX 5 (brightness)|FX 6 (goblins)|FX 7 (echoes)|FX 8 (sci-fi)|
        Sitar|Banjo|Shamisen|Koto|Kalimba|Bag pipe|Fiddle|Shanai|
        Tinkle Bell|Agogo|Steel Drums|Woodblock|Taiko Drum|Melodic Tom|Synth Drum|Reverse Cymbal|
        Guitar Fret Noise|Breath Noise|Seashore|Bird Tweet|Telephone Ring|Helicopter|Applause|Gunshot
    """.trimIndent().replace("\n", "").split('|').map(String::trim)

    private val drumKits = listOf(
        "Standard Kit", "Room Kit", "Power Kit", "Electronic Kit", "TR-808 Kit", "Jazz Kit", "Brush Kit", "Orchestra Kit"
    )

    fun namesFor(part: TabPart): List<String> = if (part.isPercussion) drumKits else gmPrograms
}

private fun stringLabel(part: TabPart, stringIndex: Int, naming: ChordNamingSystem): String {
    if (part.isPercussion) return listOf("Ride", "Crash", "Open", "Hi-hat", "Snare", "Kick").getOrElse(stringIndex) { "Drum ${stringIndex + 1}" }
    return listOf("e", noteName(11, naming), "G", "D", "A", "E").getOrElse(stringIndex) { "S${stringIndex + 1}" }
}

private data class EditorPageActions(
    val onSelectPart: (String) -> Unit,
    val onAddPart: (TabInstrumentPreset) -> Unit,
    val onSetPartProgram: (Int) -> Unit,
    val onSetPlaybackStart: (Int) -> Unit,
    val onPlaybackSelectionChanged: (IntRange?) -> Unit,
    val onSelect: (Int, Int) -> Unit,
    val onMove: (Int, Int, Int) -> Unit,
    val onSetFret: (Int, Int, Int) -> Unit,
    val onAuditionFret: (Int, Int) -> Unit,
    val onMoveDirection: (Set<NotePosition>, Int) -> Set<NotePosition>,
    val onAdd: (Int, Int, Int, Int, Boolean) -> Unit,
    val onSetLength: (Set<NotePosition>, Int) -> Unit,
    val onConvertToRest: (Set<Int>) -> Unit,
    val onRemoveRest: (Int) -> Unit,
    val onSetRestLength: (Int, Int) -> Unit,
    val onRemoveBar: (Int) -> Unit,
    val onAddBar: (Int) -> Unit,
    val onAddRepeatStart: (Int) -> Unit,
    val onAddRepeatEnd: (Int) -> Unit,
    val onAdjustRepeatCount: (Int, Int) -> Unit,
    val onMoveBar: (Int, Int) -> Boolean,
    val onDeleteNotes: (Set<NotePosition>) -> Unit,
    val onGroupTransform: (GroupFretRequest) -> GroupFretResult,
)

@Composable
private fun PhoneCollapsibleControlSection(
    title: String,
    summary: String,
    preferenceKey: String,
    initiallyExpanded: Boolean = false,
    trailingContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var expanded by remember(preferenceKey) {
        mutableStateOf(PlatformPreferences.get(preferenceKey)?.toBooleanStrictOrNull() ?: initiallyExpanded)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    expanded = !expanded
                    PlatformPreferences.put(preferenceKey, expanded.toString())
                },
                modifier = Modifier.size(36.dp).semantics {
                    contentDescription = if (expanded) "Collapse $title controls" else "Expand $title controls"
                }
            ) {
                Text(if (expanded) "⌃" else "⌄", color = muted, fontSize = 14.sp)
            }
            Text(title, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            if (!expanded) {
                Text(
                    summary,
                    modifier = Modifier.weight(1f).padding(start = 8.dp, end = 6.dp),
                    color = muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingContent()
        }
        if (expanded) Column(Modifier.fillMaxWidth().padding(start = 4.dp)) { content() }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
private fun EditorPage(
    document: TabDocument,
    selectedEvent: Int,
    selectedString: Int,
    playingEventIndex: Int,
    playheadEventIndex: Int,
    upcomingNoteZoomEnabled: Boolean,
    editMode: Boolean,
    onEditModeChange: (Boolean) -> Unit,
    selectionClipboard: TabNoteClipboard?,
    onCopyNotes: (Set<NotePosition>) -> Unit,
    onCutNotes: (Set<NotePosition>) -> Unit,
    onPasteNotes: (TabNoteClipboard, Int) -> Set<NotePosition>,
    onTransposeSelectedNotes: (Set<NotePosition>, Int) -> Set<NotePosition>,
    historyResetRequestId: Int,
    naming: ChordNamingSystem,
    namingOverride: ChordNamingSystem?,
    onNamingOverride: (ChordNamingSystem?) -> Unit,
    phoneLayout: Boolean,
    phoneLandscape: Boolean,
    tabletLayout: Boolean,
    tabletLandscape: Boolean,
    selectedPlaybackRange: IntRange?,
    openControlsRequest: Int,
    controlsSheetMaxHeight: Dp,
    fileActions: @Composable () -> Unit,
    historyActions: @Composable () -> Unit,
    phonePlaybackButton: @Composable () -> Unit,
    phonePlaybackOptions: @Composable () -> Unit,
    phoneRecordingControls: @Composable () -> Unit,
    initialControlsExpanded: Boolean,
    initialSelectMode: Boolean,
    actions: EditorPageActions,
) {
    val onSelectPart = actions.onSelectPart
    val onAddPart = actions.onAddPart
    val onSetPartProgram = actions.onSetPartProgram
    val onSetPlaybackStart = actions.onSetPlaybackStart
    val onPlaybackSelectionChanged = actions.onPlaybackSelectionChanged
    val onSelect = actions.onSelect
    val onMove = actions.onMove
    val onSetFret = actions.onSetFret
    val onAuditionFret = actions.onAuditionFret
    val onMoveDirection = actions.onMoveDirection
    val onAdd = actions.onAdd
    val onSetLength = actions.onSetLength
    val onConvertToRest = actions.onConvertToRest
    val onRemoveRest = actions.onRemoveRest
    val onSetRestLength = actions.onSetRestLength
    val onRemoveBar = actions.onRemoveBar
    val onAddBar = actions.onAddBar
    val onAddRepeatStart = actions.onAddRepeatStart
    val onAddRepeatEnd = actions.onAddRepeatEnd
    val onAdjustRepeatCount = actions.onAdjustRepeatCount
    val onMoveBar = actions.onMoveBar
    val onDeleteNotes = actions.onDeleteNotes
    val onGroupTransform = actions.onGroupTransform
    val textMeasurer = rememberTextMeasurer()
    val tabStringGap = 18.dp
    val tabStringTop = if (tabletLandscape) 18.dp else 8.dp
    // A fixed system height leaves the same 36 dp gutter after low E in every orientation.
    val tabSystemVerticalPadding = 36.dp
    val tabSystemMinHeight = tabSystemVerticalPadding + tabStringGap * 5
    val maxVisibleScoreSystems = 8
    var dragTargetString by remember { mutableIntStateOf(-1) }
    var dragTargetFret by remember { mutableIntStateOf(-1) }
    var groupDragActive by remember { mutableStateOf(false) }
    var groupDragFretDelta by remember { mutableIntStateOf(0) }
    var groupDragStringDelta by remember { mutableIntStateOf(0) }
    var heldNote by remember { mutableStateOf<NotePosition?>(null) }
    var transposeSemitones by remember { mutableStateOf("0") }
    var groupTransformMessage by remember { mutableStateOf("") }
    var selectedNotes by remember { mutableStateOf(emptySet<NotePosition>()) }
    var selectMode by remember { mutableStateOf(initialSelectMode) }
    var selectedRestEvent by remember { mutableIntStateOf(-1) }
    var selectedBarEvent by remember { mutableIntStateOf(-1) }
    val selectedNotePositions = selectedNotes.filter { position ->
        document.events.getOrNull(position.eventIndex)?.frets?.getOrNull(position.stringIndex) != null
    }.toSet()
    val scoreContentDescription = remember(document.events, selectedNotePositions) {
        val noteCount = document.events.sumOf { event -> event.frets.count { it != null } }
        val noteLabel = if (noteCount == 1) "1 note" else "$noteCount notes"
        "Tablature score: $noteLabel, ${selectedNotePositions.size} selected"
    }
    val selectedFretValues = selectedNotePositions.mapNotNull { position ->
        document.events.getOrNull(position.eventIndex)?.frets?.getOrNull(position.stringIndex)
    }
    val selectedFretSummary = when {
        selectedFretValues.isEmpty() -> "No notes selected"
        selectedFretValues.minOrNull() == selectedFretValues.maxOrNull() -> "${selectedNotePositions.size} ${if (selectedNotePositions.size == 1) "note" else "notes"} · fret ${selectedFretValues.first()}"
        else -> "${selectedNotePositions.size} notes · frets ${selectedFretValues.minOrNull()}–${selectedFretValues.maxOrNull()}"
    }
    val unplayableNoteCount = document.unplayableNotePositions().size
    val noteClipboardCanPaste = selectionClipboard?.let { it.sourcePartId == document.activePart.id && it.stringCount == document.tuning.size } == true
    val notePositionsToDelete = if (selectedNotePositions.isNotEmpty()) selectedNotePositions else if (selectMode) {
        emptySet()
    } else if (selectedEvent >= 0 && selectedString >= 0 && document.events.getOrNull(selectedEvent)?.frets?.getOrNull(selectedString) != null) {
            setOf(NotePosition(selectedEvent, selectedString))
        } else {
            emptySet()
    }
    val deleteSelectedNotes: () -> Unit = {
        if (editMode && notePositionsToDelete.isNotEmpty()) {
            onDeleteNotes(notePositionsToDelete)
            selectedNotes = emptySet()
            selectedRestEvent = -1
            selectedBarEvent = -1
            onSelect(-1, -1)
        }
    }
    LaunchedEffect(historyResetRequestId) {
        selectedNotes = emptySet()
        selectedRestEvent = -1
        selectedBarEvent = -1
        onSelect(-1, -1)
    }
    LaunchedEffect(selectedRestEvent, document.events) {
        if (selectedRestEvent >= 0 && document.events.getOrNull(selectedRestEvent)?.restDurationUnits == null) {
            selectedRestEvent = -1
        }
    }
    LaunchedEffect(selectedNotes, document.events) {
        val eventIndices = selectedNotes.filter { position ->
            document.events.getOrNull(position.eventIndex)?.let { it.restDurationUnits == null && it.frets.getOrNull(position.stringIndex) != null } == true
        }.map { it.eventIndex }
        // A normal single-note click sets the playback start; looping that one
        // note is surprising. Treat only an explicit multi-note selection as a loop.
        onPlaybackSelectionChanged(eventIndices.takeIf { it.size > 1 }?.let { indices ->
            indices.minOrNull()!!..indices.maxOrNull()!!
        })
    }
    var selectionRect by remember { mutableStateOf<Rect?>(null) }
    var selectionLasso by remember { mutableStateOf<List<Offset>?>(null) }
    var markerPlacement by remember { mutableStateOf<MarkerPlacement?>(null) }
    LaunchedEffect(editMode) {
        if (!editMode) {
            markerPlacement = null
            selectMode = false
        }
    }
    var entryFret by remember { mutableIntStateOf(0) }
    var selectedLengthCode by remember { mutableIntStateOf(5) }
    var showLengthMenu by remember { mutableStateOf(false) }
    var durationMenuTargets by remember { mutableStateOf(emptySet<NotePosition>()) }
    var durationPreview by remember { mutableStateOf<Pair<NotePosition, Int>?>(null) }
    val editorFocusRequester = remember { FocusRequester() }
    val staffScrollState = rememberScrollState()
    var staffViewportTopOnScreen by remember { mutableFloatStateOf(0f) }
    var staffViewportHeightPx by remember { mutableIntStateOf(0) }
    var staffCanvasTopOnScreen by remember { mutableFloatStateOf(0f) }
    val anticipationGlow = remember { Animatable(0f) }
    val nextPlaybackEventIndex = remember(document.events, playingEventIndex) {
        if (playingEventIndex < 0) -1 else
            ((playingEventIndex + 1)..document.events.lastIndex).firstOrNull { index ->
                val event = document.events[index]
                event.restDurationUnits == null && event.frets.any { it != null }
            } ?: -1
    }
    LaunchedEffect(playingEventIndex, upcomingNoteZoomEnabled) {
        if (playingEventIndex >= 0 && upcomingNoteZoomEnabled) {
            anticipationGlow.snapTo(0.12f)
            anticipationGlow.animateTo(0.72f, tween(durationMillis = 420))
        } else {
            anticipationGlow.snapTo(0f)
        }
    }
    val mobileControlsDrawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    val tabletLandscapeControlsDrawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    var showLandscapeControls by remember { mutableStateOf(initialControlsExpanded && phoneLandscape) }
    LaunchedEffect(openControlsRequest) {
        if (phoneLandscape && openControlsRequest > 0) showLandscapeControls = true
        else if (phoneLayout && openControlsRequest > 0) mobileControlsDrawer.open()
        else if (tabletLayout && openControlsRequest > 0) mobileControlsDrawer.open()
    }
    val selectAllNotes: () -> Unit = {
        selectedNotes = document.events.flatMapIndexed { eventIndex, event ->
            event.frets.mapIndexedNotNull { stringIndex, fret ->
                if (fret == null) null else NotePosition(eventIndex, stringIndex)
            }
        }.toSet()
        selectedRestEvent = -1
        selectedBarEvent = -1
    }
    val editorActionButtons: @Composable (Boolean) -> Unit = { compactMobileControls ->
        if (editMode) {
                    Spacer(Modifier.height(12.dp))
                    val movable = selectedEvent >= 0 && selectedString >= 0 && document.events.getOrNull(selectedEvent)?.frets?.getOrNull(selectedString) != null
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (compactMobileControls) Arrangement.spacedBy(6.dp) else Arrangement.SpaceEvenly,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        maxItemsInEachRow = Int.MAX_VALUE,
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!compactMobileControls) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                if (selectedNotePositions.isNotEmpty()) {
                                    OutlinedButton(onClick = { onCopyNotes(selectedNotePositions) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text("Copy") }
                                    OutlinedButton(onClick = {
                                        onCutNotes(selectedNotePositions)
                                        selectedNotes = emptySet()
                                    }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text("Cut") }
                                }
                                if (noteClipboardCanPaste) {
                                    OutlinedButton(onClick = {
                                        selectedNotes = onPasteNotes(selectionClipboard!!, playheadEventIndex)
                                    }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Text("Paste") }
                                }
                                if (notePositionsToDelete.isNotEmpty()) {
                                    OutlinedButton(onClick = deleteSelectedNotes, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text(if (notePositionsToDelete.size == 1) "Delete note" else "Delete ${notePositionsToDelete.size}")
                                    }
                                }
                                if (selectedNotes.size > 1) {
                                    OutlinedButton(onClick = { selectedNotes = onMoveDirection(selectedNotes, 1) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), modifier = Modifier.semantics { contentDescription = "Move selection down one string" }) { Text("Move ↓") }
                                    OutlinedButton(onClick = { selectedNotes = onMoveDirection(selectedNotes, -1) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), modifier = Modifier.semantics { contentDescription = "Move selection up one string" }) { Text("Move ↑") }
                                }
                            }
                        } else {
                            if (selectedNotePositions.isNotEmpty()) {
                                OutlinedButton(onClick = { onCopyNotes(selectedNotePositions) }) { Text("Copy") }
                                OutlinedButton(onClick = {
                                    onCutNotes(selectedNotePositions)
                                    selectedNotes = emptySet()
                                }) { Text("Cut") }
                            }
                            if (noteClipboardCanPaste) {
                                OutlinedButton(onClick = {
                                    selectedNotes = onPasteNotes(selectionClipboard!!, playheadEventIndex)
                                }) { Text("Paste notes") }
                            }
                        }
                        listOf(
                            MarkerPlacement.BAR to "Place bar line",
                            MarkerPlacement.REPEAT_START to "Repeat start",
                            MarkerPlacement.REPEAT_END to "Repeat end"
                        ).forEach { (marker, label) ->
                            IconButton(
                                onClick = { markerPlacement = if (markerPlacement == marker) null else marker },
                                modifier = Modifier.size(if (compactMobileControls) 44.dp else 40.dp)
                                    .background(if (markerPlacement == marker) selection else Color.Transparent, RoundedCornerShape(10.dp))
                                    .semantics { contentDescription = label }
                            ) { TabMarkerActionIcon(marker) }
                        }
                        document.events.getOrNull(selectedBarEvent)?.takeIf { it.repeatEndAfter }?.let { repeatEvent ->
                            RepeatCountDragControl(repeatEvent.repeatCount) { delta -> onAdjustRepeatCount(selectedBarEvent, delta) }
                        }
                        if (selectedNotes.isNotEmpty() || selectedRestEvent >= 0) {
                            RadioOption("Rest", selectedRestEvent >= 0) {
                                if (selectedRestEvent >= 0) {
                                    val restoredEventIndex = selectedRestEvent
                                    val restored = document.events.getOrNull(restoredEventIndex)?.frets
                                        ?.mapIndexedNotNull { string, fret -> if (fret != null) NotePosition(restoredEventIndex, string) else null }
                                        .orEmpty()
                                    onRemoveRest(restoredEventIndex)
                                    selectedNotes = restored.toSet()
                                    restored.firstOrNull()?.let { onSelect(it.eventIndex, it.stringIndex) }
                                    selectedRestEvent = -1
                                } else {
                                    val eventIndices = selectedNotes.map { it.eventIndex }.toSet()
                                    val firstEvent = eventIndices.minOrNull()
                                    if (firstEvent != null) {
                                        val event = document.events[firstEvent]
                                        val units = event.frets.indices.mapNotNull { string ->
                                            if (event.frets[string] == null) null
                                            else event.durationUnits.getOrNull(string)
                                                ?: event.lengthCodes.getOrNull(string)?.let { durationUnitsForLengthCode(it, document.divisions) }
                                                ?: document.divisions
                                        }.maxOrNull() ?: document.divisions
                                        selectedLengthCode = lengthCodeForUnits(units, document.divisions) ?: 5
                                        onConvertToRest(eventIndices)
                                        selectedNotes = emptySet()
                                        selectedBarEvent = -1
                                        selectedRestEvent = firstEvent
                                        onSelect(-1, -1)
                                    }
                                }
        }
                            }
                        }
                        if (!phoneLayout) {
                            Box {
                                OutlinedButton(
                                    onClick = { showLengthMenu = true },
                                    modifier = Modifier.semantics { contentDescription = "Note duration: ${legacyLengthLabel(selectedLengthCode)}" }
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        DurationGlyphIcon(selectedLengthCode, Modifier.size(24.dp, 22.dp))
                                        Text("▾")
                                    }
                                }
                                DropdownMenu(expanded = showLengthMenu, onDismissRequest = {
                                    showLengthMenu = false
                                    durationMenuTargets = emptySet()
                                }) {
                                    (1..12).forEach { code ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    Modifier.fillMaxWidth().semantics { contentDescription = legacyLengthLabel(code) },
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    DurationGlyphIcon(code, Modifier.size(28.dp, 24.dp))
                                                    when (code) {
                                                        1 -> Text("1", color = muted, fontSize = 12.sp)
                                                        3 -> Text("2", color = muted, fontSize = 12.sp)
                                                        5 -> Text("4", color = muted, fontSize = 12.sp)
                                                        7 -> Text("8", color = muted, fontSize = 12.sp)
                                                    }
                                                }
                                            },
                                            onClick = {
                                                selectedLengthCode = code
                                                val targets = durationMenuTargets.ifEmpty { selectedNotes.ifEmpty {
                                                    if (movable) setOf(NotePosition(selectedEvent, selectedString)) else emptySet()
                                                } }
                                                if (selectedRestEvent >= 0) onSetRestLength(selectedRestEvent, code)
                                                else if (targets.isNotEmpty()) onSetLength(targets, code)
                                                durationMenuTargets = emptySet()
                                                showLengthMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (selectedBarEvent >= 0) OutlinedButton(onClick = {
                            onRemoveBar(selectedBarEvent)
                            selectedBarEvent = -1
                        }) { Text("Remove selected marker") }
                    }
                    if (selectedNotes.isNotEmpty() || selectedRestEvent >= 0 || selectedBarEvent >= 0) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val selectedMarker = document.events.getOrNull(selectedBarEvent)
                            val selectionLabel = when {
                                selectedRestEvent >= 0 -> "Rest selected"
                                selectedBarEvent < 0 -> "${selectedNotes.size} selected"
                                selectedMarker?.repeatStartBefore == true && selectedMarker.repeatEndAfter -> "Repeat markers selected"
                                selectedMarker?.repeatStartBefore == true -> "Repeat start selected"
                                selectedMarker?.repeatEndAfter == true -> "Repeat end selected"
                                else -> "Bar line selected"
                            }
                            Text(selectionLabel, fontSize = 12.sp, color = muted)
                            TextButton(onClick = {
                                selectedNotes = emptySet()
                                selectedRestEvent = -1
                                selectedBarEvent = -1
                                onSelect(-1, -1)
                            }) { Text("Clear selection") }
                        }
                    }
        if (editMode) {
        if (!compactMobileControls) Spacer(Modifier.height(10.dp))
        Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(12.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(
                    horizontal = if (compactMobileControls) 10.dp else 8.dp,
                    vertical = if (compactMobileControls) 8.dp else 2.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (compactMobileControls) {
                    Text("Selection & transpose", color = green, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(selectedFretSummary, Modifier.weight(1f), color = if (selectedFretValues.isEmpty()) muted else ink, fontSize = 12.sp)
                        OutlinedButton(
                            onClick = selectAllNotes,
                            enabled = document.events.any { event -> event.frets.any { it != null } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("Select all") }
                    }
                    Text("Transpose selection", fontSize = 12.sp, color = ink)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(transposeSemitones, { raw ->
                            transposeSemitones = raw.filterIndexed { index, char -> char.isDigit() || index == 0 && char == '-' }.take(3)
                        }, Modifier.width(112.dp), label = { Text("Semitones", maxLines = 1) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberSigned))
                        Button(
                            enabled = selectedNotePositions.isNotEmpty() && transposeSemitones.toIntOrNull()?.let { it in -48..48 && it != 0 } == true,
                            onClick = {
                                val result = onGroupTransform(GroupFretRequest(
                                    GroupFretOperation.TRANSPOSE,
                                    minimumFret = 0,
                                    maximumFret = 36,
                                    semitones = transposeSemitones.toIntOrNull() ?: 999,
                                    selectedNotes = selectedNotePositions
                                ))
                                groupTransformMessage = result.message
                                if (result.applied) selectedNotes = result.movedSelection
                            }
                        ) { Text("Transpose") }
                    }
                    if (groupTransformMessage.isNotBlank()) {
                        Text(groupTransformMessage, fontSize = 12.sp, color = if (groupTransformMessage.contains("Could not") || groupTransformMessage.contains("must be") || groupTransformMessage.contains("Select notes")) error else muted)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Selection", color = green, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(selectedFretSummary, Modifier.weight(1f), color = if (selectedNotePositions.isEmpty()) muted else ink, fontSize = 13.sp)
                                OutlinedButton(
                                    onClick = selectAllNotes,
                                    enabled = document.events.any { event -> event.frets.any { it != null } },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text("Select all") }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Transpose", color = green, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(transposeSemitones, { raw ->
                                    transposeSemitones = raw.filterIndexed { index, char -> char.isDigit() || index == 0 && char == '-' }.take(3)
                                }, Modifier.width(112.dp), label = { Text("Semitones", maxLines = 1) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberSigned))
                                Button(
                                    enabled = selectedNotePositions.isNotEmpty() && transposeSemitones.toIntOrNull()?.let { it in -48..48 && it != 0 } == true,
                                    onClick = {
                                        val result = onGroupTransform(GroupFretRequest(
                                            GroupFretOperation.TRANSPOSE,
                                            minimumFret = 0,
                                            maximumFret = 36,
                                            semitones = transposeSemitones.toIntOrNull() ?: 999,
                                            selectedNotes = selectedNotePositions
                                        ))
                                        groupTransformMessage = result.message
                                        if (result.applied) selectedNotes = result.movedSelection
                                    }
                                ) { Text("Selected") }
                                OutlinedButton(
                                    enabled = document.events.any { event -> event.frets.any { it != null } } && transposeSemitones.toIntOrNull()?.let { it in -48..48 && it != 0 } == true,
                                    onClick = {
                                        val allNotes = document.events.flatMapIndexed { eventIndex, event ->
                                            event.frets.mapIndexedNotNull { stringIndex, fret -> if (fret == null) null else NotePosition(eventIndex, stringIndex) }
                                        }.toSet()
                                        val result = onGroupTransform(GroupFretRequest(
                                            GroupFretOperation.TRANSPOSE,
                                            minimumFret = 0,
                                            maximumFret = 36,
                                            semitones = transposeSemitones.toIntOrNull() ?: 999,
                                            selectedNotes = allNotes
                                        ))
                                        groupTransformMessage = result.message
                                        if (result.applied) selectedNotes = emptySet()
                                    }
                                ) { Text("Song") }
                            }
                        }
                    }
                    if (groupTransformMessage.isNotBlank()) {
                        Text(groupTransformMessage, fontSize = 12.sp, color = if (groupTransformMessage.contains("Could not") || groupTransformMessage.contains("must be") || groupTransformMessage.contains("Select notes")) error else muted)
                    }
                }
            }
        }
        }
    }
    val editorActions: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditModeToggle(editMode, onEditModeChange)
            if (editMode) {
                OutlinedButton(
                    onClick = { selectMode = !selectMode },
                    modifier = Modifier.semantics {
                        contentDescription = if (selectMode) "Select mode on" else "Select notes"
                    }
                ) { Text(if (selectMode) "Select mode on" else "Select notes") }
            }
        }
        editorActionButtons(false)
    }
    ModalNavigationDrawer(
        drawerState = mobileControlsDrawer,
        gesturesEnabled = phoneLayout && !phoneLandscape,
        drawerContent = {
            if ((phoneLayout && !phoneLandscape) || tabletLayout) {
                ModalDrawerSheet(
                    modifier = Modifier.heightIn(max = 400.dp).widthIn(max = if (tabletLayout) 420.dp else 320.dp),
                    drawerContainerColor = surface
                ) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Menu", modifier = Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { coroutineScope.launch { mobileControlsDrawer.close() } }) { Text("Done") }
                        }
                        NamingSelector("Tab names", namingOverride, inherited = naming, onSelect = onNamingOverride)
                        Text("File", color = green, fontWeight = FontWeight.SemiBold)
                        fileActions()
                        if (!tabletLayout && editMode) {
                            Text("History", color = green, fontWeight = FontWeight.SemiBold)
                            historyActions()
                        }
                    }
                }
            }
        }
    ) {
    val tabControlsSheetPeekHeight = if (tabletLayout) 64.dp else 72.dp
    val tabControlsSheetState = rememberBottomSheetScaffoldState()
    val tabControlsVisibleHeight = when {
        controlsSheetMaxHeight <= 0.dp || tabletLandscape -> 0.dp
        tabControlsSheetState.bottomSheetState.currentValue == SheetValue.Expanded -> controlsSheetMaxHeight
        else -> tabControlsSheetPeekHeight
    }
    LaunchedEffect(initialControlsExpanded, phoneLandscape, tabletLayout, tabletLandscape) {
        if (initialControlsExpanded && !phoneLandscape && !tabletLandscape && (phoneLayout || tabletLayout)) {
            tabControlsSheetState.bottomSheetState.expand()
        }
    }
    val tabPullupControls: @Composable ColumnScope.() -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = controlsSheetMaxHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    phonePlaybackButton()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Note entry", modifier = Modifier.weight(1f), color = ink, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        TextButton(
                            onClick = deleteSelectedNotes,
                            enabled = editMode && notePositionsToDelete.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.semantics {
                                contentDescription = when (notePositionsToDelete.size) {
                                    0 -> "Delete selected notes, no note selected"
                                    1 -> "Delete selected note"
                                    else -> "Delete ${notePositionsToDelete.size} selected notes"
                                }
                            }
                        ) {
                            Text(when (notePositionsToDelete.size) {
                                0 -> "Delete"
                                1 -> "Delete note"
                                else -> "Delete ${notePositionsToDelete.size}"
                            }, fontSize = 11.sp)
                        }
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        EditModeToggle(editMode, onEditModeChange)
                        if (editMode) {
                            OutlinedButton(onClick = { selectMode = !selectMode }) {
                                Text(if (selectMode) "Select mode on" else "Select notes")
                            }
                        }
                    }
                    if (editMode) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            OutlinedButton(
                                onClick = { entryFret = (entryFret - 1).coerceAtLeast(0) },
                                enabled = entryFret > 0,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("−") }
                            Text("Fret $entryFret", modifier = Modifier.padding(horizontal = 4.dp), color = ink, fontSize = 13.sp)
                            OutlinedButton(
                                onClick = { entryFret = (entryFret + 1).coerceAtMost(24) },
                                enabled = entryFret < 24,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("+") }
                            }
                            Box {
                            OutlinedButton(
                                onClick = { showLengthMenu = true },
                                modifier = Modifier.semantics { contentDescription = "Note duration: ${legacyLengthLabel(selectedLengthCode)}" },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                DurationGlyphIcon(selectedLengthCode, Modifier.size(22.dp, 20.dp))
                                Text(" ▾", fontSize = 12.sp)
                            }
                            DropdownMenu(expanded = showLengthMenu, onDismissRequest = {
                                showLengthMenu = false
                                durationMenuTargets = emptySet()
                            }) {
                                (1..12).forEach { code ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                DurationGlyphIcon(code, Modifier.size(28.dp, 24.dp))
                                                Text(legacyLengthLabel(code))
                                            }
                                        },
                                        onClick = {
                                            selectedLengthCode = code
                                            if (selectedRestEvent >= 0) onSetRestLength(selectedRestEvent, code)
                                            else if (selectedNotes.isNotEmpty()) onSetLength(selectedNotes, code)
                                            else if (selectedEvent >= 0 && selectedString >= 0) onSetLength(setOf(NotePosition(selectedEvent, selectedString)), code)
                                            durationMenuTargets = emptySet()
                                            showLengthMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        Text(
                            if (selectMode) "Draw around notes to add them; tap a selected note to remove it."
                            else "Tap a string line to add at the next time slot; tap between notes to insert.",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
                            color = muted,
                            fontSize = 11.sp
                        )
                        if (unplayableNoteCount > 0) {
                            Text("$unplayableNoteCount invalid fret${if (unplayableNoteCount == 1) "" else "s"}: correct before playback or MusicXML export.", color = error, fontSize = 11.sp)
                        }
                    } else {
                        Text("Turn on Edit mode to add, move, or change notes.", Modifier.padding(horizontal = 4.dp), color = muted, fontSize = 11.sp)
                    }
                }
                if (editMode) {
                    Text("Editing", Modifier.padding(start = 12.dp, top = 12.dp), color = green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (tabletLayout) historyActions()
                    editorActionButtons(true)
                }
                Text("Playback", Modifier.padding(start = 12.dp, top = 12.dp), color = green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                phonePlaybackOptions()
                if (editMode) {
                    Text("Recording", Modifier.padding(start = 12.dp, top = 12.dp), color = green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    phoneRecordingControls()
                }
        }
        }
    }
    val tabScreenContent: @Composable ColumnScope.() -> Unit = {
        Card(
            modifier = Modifier.weight(1f),
            colors = CardDefaults.cardColors(containerColor = surface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (phoneLayout) {
                    if (phoneLayout) {
                        val programName = GeneralMidiPrograms.namesFor(document.activePart)
                            .getOrElse(document.activePart.midiProgram) { "Unknown" }
                        PhoneCollapsibleControlSection(
                            title = "Instrument",
                            summary = "${document.activePart.name} · $programName",
                            preferenceKey = if (phoneLandscape) "phoneTabInstrumentControlsExpandedLandscape" else "phoneTabInstrumentControlsExpandedV2",
                            initiallyExpanded = false,
                        ) {
                            PartSelector(document, onSelectPart, onAddPart, onSetPartProgram, compactLayout = true)
                        }
                    } else {
                        PartSelector(document, onSelectPart, onAddPart, onSetPartProgram, compactLayout = true)
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = if (document.events.isEmpty()) 10.dp else 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PartSelector(document, onSelectPart, onAddPart, onSetPartProgram)
                        NamingSelector("Tab names", namingOverride, inherited = naming, onSelect = onNamingOverride)
                        Text("Click empty position to set play start · select notes to loop · drag up/down: string · left/right: fret", fontSize = 12.sp, color = muted)
                    }
                }
                Spacer(Modifier.height(if (document.events.isEmpty()) 4.dp else 12.dp))
                Column(
                    Modifier.fillMaxWidth().weight(1f)
                        .testTag("tablature-score-viewport")
                        .onGloballyPositioned {
                            staffViewportTopOnScreen = it.positionInRoot().y
                            staffViewportHeightPx = it.size.height
                        }
                        .verticalScroll(staffScrollState)
                        .padding(if (document.events.isEmpty()) 10.dp else 16.dp)
                ) {
                    if (document.events.isEmpty()) {
                        val emptyStringGap = tabStringGap
                        val emptySystemHeight = maxOf(tabSystemMinHeight, tabSystemVerticalPadding + emptyStringGap * (document.tuning.size - 1))
                        val emptySystemHeightPx = with(LocalDensity.current) { emptySystemHeight.roundToPx() }
                        val emptySystems = scoreSystemCountForViewport(
                            staffViewportHeightPx,
                            emptySystemHeightPx,
                            includePartialSystem = phoneLandscape,
                            maxSystems = maxVisibleScoreSystems
                        )
                        Canvas(
                                Modifier.fillMaxWidth().height(emptySystemHeight * emptySystems)
                                    .background(paper, RoundedCornerShape(12.dp))
                                    .testTag("tablature-score")
                                    .semantics {
                                        contentDescription = scoreContentDescription
                                    }
                                    .pointerInput(editMode, selectMode, markerPlacement, selectedLengthCode, entryFret, document.tuning, emptyStringGap) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val systemHeightPx = emptySystemHeight.toPx()
                                            val system = (down.position.y / systemHeightPx).toInt().coerceIn(0, emptySystems - 1)
                                            val localY = down.position.y - system * systemHeightPx
                                            val string = ((localY - tabStringTop.toPx()) / emptyStringGap.toPx()).roundToInt().coerceIn(0, document.tuning.lastIndex)
                                            val left = 38.dp.toPx()
                                            val columnGap = 62.dp.toPx()
                                            val columnsPerSystem = ((size.width - left - 8.dp.toPx()) / columnGap).toInt().coerceAtLeast(1)
                                            val localEvent = (((down.position.x - left) / columnGap).roundToInt() - 1).coerceIn(0, columnsPerSystem - 1)
                                            val event = system * columnsPerSystem + localEvent
                                            val pastSlop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                            if (pastSlop == null) {
                                                onSetPlaybackStart(event)
                                                when (markerPlacement) {
                                                    MarkerPlacement.BAR -> {
                                                        onAddBar(event)
                                                        selectedBarEvent = event
                                                        selectedNotes = emptySet()
                                                        markerPlacement = null
                                                    }
                                                    MarkerPlacement.REPEAT_START -> {
                                                        onAddRepeatStart(event)
                                                        selectedBarEvent = event
                                                        selectedNotes = emptySet()
                                                        markerPlacement = null
                                                    }
                                                    MarkerPlacement.REPEAT_END -> {
                                                        onAddRepeatEnd(event)
                                                        selectedBarEvent = event
                                                        selectedNotes = emptySet()
                                                        markerPlacement = null
                                                    }
                                                    null -> {
                                                        selectedBarEvent = -1
                                                        if (editMode && !selectMode) {
                                                            onAdd(event, string, entryFret, selectedLengthCode, false)
                                                        } else if (!editMode) {
                                                            selectedNotes = emptySet()
                                                            onSelect(-1, -1)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                            ) {
                                val systemHeightPx = emptySystemHeight.toPx()
                                val rowGap = emptyStringGap.toPx()
                                val left = 38.dp.toPx()
                                repeat(emptySystems) { system ->
                                    val top = system * systemHeightPx
                                    if (system > 0) drawLine(muted.copy(alpha = 0.22f), Offset(0f, top), Offset(size.width, top), 1f)
                                    document.tuning.forEachIndexed { string, _ ->
                                        val y = top + tabStringTop.toPx() + rowGap * string
                                        drawLine(stringLine, Offset(left, y), Offset(size.width - 8.dp.toPx(), y), strokeWidth = 1.7f)
                                        drawText(textMeasurer, stringLabel(document.activePart, string, naming), Offset(5f, y - 8.dp.toPx()), style = TextStyle(color = ink, fontSize = 12.sp))
                                    }
                                }
                            }
                    } else {
                        BoxWithConstraints(
                            Modifier.fillMaxWidth().onGloballyPositioned {
                                staffCanvasTopOnScreen = it.positionInRoot().y
                            }
                        ) {
                            val density = LocalDensity.current
                            val colGapPx = with(density) { 62.dp.toPx() }
                            val leftPx = with(density) { 38.dp.toPx() }
                            val columnsPerSystem = ((constraints.maxWidth.toFloat() - leftPx - with(density) { 8.dp.toPx() }) / colGapPx).toInt().coerceAtLeast(1)
                            val scoreSystems = ((document.events.size + columnsPerSystem - 1) / columnsPerSystem).coerceAtLeast(1)
                            val systemHeight = maxOf(tabSystemMinHeight, tabSystemVerticalPadding + tabStringGap * (document.tuning.size - 1))
                            val visibleSystems = scoreSystemCountForViewport(
                                staffViewportHeightPx,
                                with(density) { systemHeight.roundToPx() },
                                includePartialSystem = phoneLandscape,
                                maxSystems = maxVisibleScoreSystems
                            )
                            val systems = maxOf(scoreSystems + if (editMode) 1 else 0, visibleSystems)
                            val stringGap = tabStringGap
                            LaunchedEffect(playingEventIndex, columnsPerSystem, systemHeight) {
                                val activeSystem = if (playingEventIndex < 0) -1 else (playingEventIndex / columnsPerSystem).coerceIn(0, systems - 1)
                                if (activeSystem >= 0) {
                                    val systemHeightPx = with(density) { systemHeight.roundToPx() }
                                    val currentScroll = staffScrollState.value
                                    val viewportTop = staffViewportTopOnScreen
                                    val systemTopOnScreen = staffCanvasTopOnScreen + activeSystem * systemHeightPx
                                    val systemTopInViewport = systemTopOnScreen - viewportTop
                                    val viewportHeight = staffScrollState.viewportSize.toFloat()
                                    val bottomClearance = with(density) { 24.dp.roundToPx() }
                                    val target = playbackFollowTargetScroll(
                                        currentScroll = currentScroll,
                                        systemTopInViewport = systemTopInViewport,
                                        systemHeight = systemHeightPx,
                                        viewportHeight = viewportHeight.roundToInt(),
                                        bottomClearance = bottomClearance,
                                        maxScroll = staffScrollState.maxValue
                                    )
                                    if (target != currentScroll) staffScrollState.animateScrollTo(target)
                                }
                            }
                            Canvas(Modifier.fillMaxWidth().height(systemHeight * systems)
                                .testTag("tablature-score")
                                .semantics {
                                    contentDescription = scoreContentDescription
                                }
                                .focusRequester(editorFocusRequester)
                                .focusable()
                                .onKeyEvent { keyEvent ->
                                    val code = if (keyEvent.type == KeyEventType.KeyDown) when (keyEvent.key) {
                                        Key.One, Key.NumPad1 -> 1
                                        Key.Two, Key.NumPad2 -> 3
                                        Key.Four, Key.NumPad4 -> 5
                                        Key.Eight, Key.NumPad8 -> 7
                                        else -> null
                                    } else null
                                    if (editMode && code != null && selectedNotes.isNotEmpty()) {
                                        selectedLengthCode = code
                                        onSetLength(selectedNotes, code)
                                        true
                                    } else false
                                }
                                .pointerInput(document, columnsPerSystem, editMode, markerPlacement, selectedLengthCode, selectedRestEvent, entryFret, phoneLayout, selectMode, selectedNotes) {
                                    awaitEachGesture {
                                        var downEvent = awaitPointerEvent()
                                        while (downEvent.changes.none { it.pressed }) downEvent = awaitPointerEvent()
                                        val down = downEvent.changes.first { it.pressed }
                                        val system = (down.position.y / systemHeight.toPx()).toInt().coerceIn(0, systems - 1)
                                        val localColumn = ((down.position.x - leftPx) / colGapPx).roundToInt() - 1
                                        val rawEvent = system * columnsPerSystem + localColumn
                                        val slotPosition = (down.position.x - leftPx) / colGapPx
                                        val nearestEvent = slotPosition.roundToInt() - 1
                                        val nearestCenterX = leftPx + colGapPx * (nearestEvent + 1)
                                        val insertAtNewEvent = editMode && document.events.isNotEmpty() &&
                                            kotlin.math.abs(down.position.x - nearestCenterX) > colGapPx * 0.28f
                                        val startEvent = when {
                                            insertAtNewEvent -> (system * columnsPerSystem + slotPosition.toInt()).coerceIn(0, document.events.size)
                                            editMode || markerPlacement != null -> rawEvent.coerceAtLeast(0)
                                            else -> rawEvent.coerceIn(0, document.events.lastIndex.coerceAtLeast(0))
                                        }
                                        val localY = down.position.y - system * systemHeight.toPx()
                                        val startString = ((localY - tabStringTop.toPx()) / stringGap.toPx()).roundToInt().coerceIn(0, document.tuning.lastIndex)
                                        if (editMode && downEvent.buttons.isSecondaryPressed) {
                                            val hit = nearestNoteAt(document, down.position, systemHeight.toPx(), leftPx, colGapPx, columnsPerSystem, tabStringTop.toPx(), stringGap.toPx(), 22.dp.toPx())
                                            if (hit != null) {
                                                selectedBarEvent = -1
                                                selectedNotes = setOf(hit)
                                                onSelect(hit.eventIndex, hit.stringIndex)
                                                editorFocusRequester.requestFocus()
                                                var dragged = false
                                                var previewCode = currentLengthCode(document, hit)
                                                val currentIndex = DURATION_DRAG_CODES.indexOf(previewCode).coerceAtLeast(0)
                                                val stepPx = 36.dp.toPx()
                                                drag(down.id) { change ->
                                                    val deltaX = change.position.x - down.position.x
                                                    if (kotlin.math.abs(deltaX) > viewConfiguration.touchSlop) dragged = true
                                                    if (dragged) {
                                                        val step = (deltaX / stepPx).toInt()
                                                        previewCode = DURATION_DRAG_CODES[(currentIndex + step).coerceIn(DURATION_DRAG_CODES.indices)]
                                                        durationPreview = hit to previewCode
                                                        change.consume()
                                                    }
                                                }
                                                if (dragged) {
                                                    selectedLengthCode = previewCode
                                                    onSetLength(setOf(hit), previewCode)
                                                } else {
                                                    durationMenuTargets = setOf(hit)
                                                    selectedLengthCode = previewCode
                                                    showLengthMenu = true
                                                }
                                                durationPreview = null
                                            }
                                            return@awaitEachGesture
                                        }
                                        editorFocusRequester.requestFocus()
                                        onSetPlaybackStart(startEvent)
                                        if (editMode) markerPlacement?.let { placement ->
                                            when (placement) {
                                                MarkerPlacement.BAR -> onAddBar(startEvent)
                                                MarkerPlacement.REPEAT_START -> onAddRepeatStart(startEvent)
                                                MarkerPlacement.REPEAT_END -> onAddRepeatEnd(startEvent)
                                            }
                                            selectedBarEvent = startEvent
                                            selectedRestEvent = -1
                                            selectedNotes = emptySet()
                                            onSelect(-1, -1)
                                            markerPlacement = null
                                            return@awaitEachGesture
                                        }
                                        val clickedRestEvent = document.events.indices.firstOrNull { eventIndex ->
                                            val event = document.events[eventIndex]
                                            if (event.restDurationUnits == null) return@firstOrNull false
                                            val eventSystem = eventIndex / columnsPerSystem
                                            val local = eventIndex % columnsPerSystem
                                            val x = leftPx + colGapPx * (local + 1)
                                            val y = eventSystem * systemHeight.toPx() + tabStringTop.toPx() + stringGap.toPx() * ((document.tuning.size - 1) / 2f)
                                            kotlin.math.abs(down.position.x - x) <= 18.dp.toPx() && kotlin.math.abs(down.position.y - y) <= 24.dp.toPx()
                                        }
                                        if (clickedRestEvent != null) {
                                            selectedRestEvent = if (selectedRestEvent == clickedRestEvent) -1 else clickedRestEvent
                                            if (selectedRestEvent >= 0) {
                                                selectedLengthCode = document.events[selectedRestEvent].restDurationUnits
                                                    ?.let { lengthCodeForUnits(it, document.divisions) } ?: 5
                                            }
                                            selectedNotes = emptySet()
                                            selectedBarEvent = -1
                                            onSelect(-1, -1)
                                            down.consume()
                                            return@awaitEachGesture
                                        }
                                        selectedRestEvent = -1
                                        val clickedRepeatStart = if (editMode) document.events.indices.firstOrNull { eventIndex ->
                                            val event = document.events[eventIndex]
                                            if (!event.repeatStartBefore) false else {
                                                val local = eventIndex % columnsPerSystem
                                                val x = leftPx + colGapPx * (local + 1) - colGapPx / 2
                                                val localClickY = down.position.y - (eventIndex / columnsPerSystem) * systemHeight.toPx()
                                                val lineBottom = minOf(214.dp.toPx(), systemHeight.toPx() - 4.dp.toPx())
                                                kotlin.math.abs(down.position.x - x) <= 12.dp.toPx() && localClickY in 8.dp.toPx()..lineBottom
                                            }
                                        } else null
                                        val clickedBar = clickedRepeatStart ?: if (editMode) document.events.indices.firstOrNull { eventIndex ->
                                            val event = document.events[eventIndex]
                                            val eventSystem = eventIndex / columnsPerSystem
                                            val local = eventIndex % columnsPerSystem
                                            val x = leftPx + colGapPx * (local + 1)
                                            val localClickY = down.position.y - eventSystem * systemHeight.toPx()
                                            val lineBottom = minOf(214.dp.toPx(), systemHeight.toPx() - 4.dp.toPx())
                                            val withinLine = localClickY in 8.dp.toPx()..lineBottom
                                            val onEnd = (event.barAfter || event.repeatEndAfter) && kotlin.math.abs(down.position.x - (x + colGapPx / 2)) <= 12.dp.toPx()
                                            withinLine && onEnd
                                        } else null
                                        if (clickedBar != null) {
                                            if (selectedBarEvent == clickedBar) {
                                                selectedBarEvent = -1
                                                selectedNotes = emptySet()
                                                onSelect(-1, -1)
                                                return@awaitEachGesture
                                            }
                                            selectedBarEvent = clickedBar
                                            selectedNotes = emptySet()
                                            onSelect(-1, -1)
                                            var destinationEvent = clickedBar
                                            val pastSlop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                            if (pastSlop != null) {
                                                drag(down.id) { change ->
                                                    val targetSystem = (change.position.y / systemHeight.toPx()).toInt().coerceIn(0, systems - 1)
                                                    val targetLocal = ((change.position.x - leftPx) / colGapPx - 1.5f).roundToInt().coerceIn(0, columnsPerSystem - 1)
                                                    destinationEvent = (targetSystem * columnsPerSystem + targetLocal).coerceIn(0, document.events.lastIndex)
                                                    change.consume()
                                                }
                                                if (onMoveBar(clickedBar, destinationEvent)) selectedBarEvent = destinationEvent
                                            }
                                            return@awaitEachGesture
                                        }
                                        val hasNote = !insertAtNewEvent && document.events.getOrNull(startEvent)
                                            ?.let { it.restDurationUnits == null && it.frets.getOrNull(startString) != null } == true
                                        var lastAuditionedFret = document.events.getOrNull(startEvent)?.frets?.getOrNull(startString) ?: -1
                                        fun auditionFretPreview(isHorizontalDrag: Boolean) {
                                            if (isHorizontalDrag && dragTargetFret in 0..36 && dragTargetFret != lastAuditionedFret) {
                                                lastAuditionedFret = dragTargetFret
                                                onAuditionFret(startString, dragTargetFret)
                                            }
                                        }
                                        heldNote = NotePosition(startEvent, startString).takeIf { hasNote }
                                        var draggingNote = false
                                        var draggingSelection = false
                                        var selectingRectangle = false
                                        var selectingLasso = false
                                        var scrollingStaff = false
                                        var rectangleEnd = down.position
                                        val lassoPoints = mutableListOf(down.position)
                                        var noteDragDelta = Offset.Zero
                                        fun updateGroupDragPreview(delta: Offset) {
                                            groupDragFretDelta = if (kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) {
                                                (delta.x / 20.dp.toPx()).roundToInt()
                                            } else 0
                                            groupDragStringDelta = if (kotlin.math.abs(delta.y) >= kotlin.math.abs(delta.x)) {
                                                (delta.y / stringGap.toPx()).roundToInt()
                                            } else 0
                                        }
                                        var crossedTouchSlop = false
                                        val pastSlop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                            crossedTouchSlop = true
                                            val delta = change.position - down.position
                                            if (phoneLayout && !selectMode && !hasNote && kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x)) {
                                                scrollingStaff = true
                                            } else if (hasNote && editMode && selectedNotes.size > 1 && NotePosition(startEvent, startString) in selectedNotes) {
                                                draggingSelection = true
                                                groupDragActive = true
                                                onSelect(startEvent, startString)
                                                noteDragDelta = delta
                                                updateGroupDragPreview(delta)
                                                change.consume()
                                            } else if (IsAndroidPlatform && selectMode) {
                                                selectingLasso = true
                                                lassoPoints += change.position
                                                selectionLasso = lassoPoints.toList()
                                                change.consume()
                                            } else if (hasNote && editMode) {
                                                draggingNote = true
                                                onSelect(startEvent, startString)
                                                // The first movement that crosses touch slop may also be the
                                                // release position (common for a short desktop drag). Keep it.
                                                noteDragDelta = change.position - down.position
                                                val targetSystem = (change.position.y / systemHeight.toPx()).toInt().coerceIn(0, systems - 1)
                                                val targetLocalY = change.position.y - targetSystem * systemHeight.toPx()
                                                val horizontalDrag = kotlin.math.abs(noteDragDelta.x) > kotlin.math.abs(noteDragDelta.y)
                                                dragTargetString = if (!horizontalDrag) {
                                                    ((targetLocalY - tabStringTop.toPx()) / stringGap.toPx()).roundToInt().coerceIn(0, document.tuning.lastIndex)
                                                } else startString
                                                val originalFret = document.events.getOrNull(startEvent)?.frets?.getOrNull(startString)
                                                val fretDelta = (noteDragDelta.x / 20.dp.toPx()).roundToInt()
                                                dragTargetFret = when {
                                                    originalFret == null -> -1
                                                    horizontalDrag -> (originalFret + fretDelta).coerceIn(0, 36)
                                                    dragTargetString in document.tuning.indices -> originalFret + document.tuning[startString] - document.tuning[dragTargetString]
                                                    else -> -1
                                                }
                                                auditionFretPreview(horizontalDrag)
                                                change.consume()
                                            } else if (hasNote && phoneLayout) {
                                                scrollingStaff = kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x)
                                            } else if (!hasNote && !phoneLayout) {
                                                selectingRectangle = true
                                                selectionRect = Rect(
                                                    minOf(down.position.x, change.position.x), minOf(down.position.y, change.position.y),
                                                    maxOf(down.position.x, change.position.x), maxOf(down.position.y, change.position.y)
                                                )
                                                change.consume()
                                            }
                                        }
                                        if (scrollingStaff) return@awaitEachGesture
                                        // A drag on an empty staff can intentionally remain unconsumed so the
                                        // parent scroll view can handle it. It still must never fall through
                                        // to the discrete-tap note-entry action.
                                        if (pastSlop == null && !crossedTouchSlop) {
                                            if (IsAndroidPlatform && selectMode && hasNote) {
                                                val tapped = NotePosition(startEvent, startString)
                                                selectedNotes = if (tapped in selectedNotes) selectedNotes - tapped else selectedNotes + tapped
                                                selectedBarEvent = -1
                                                onSelect(startEvent, startString)
                                            } else if (editMode && !selectMode && !hasNote) {
                                                onAdd(startEvent, startString, entryFret, selectedLengthCode, insertAtNewEvent)
                                                selectedNotes = setOf(NotePosition(startEvent, startString))
                                                selectedRestEvent = -1
                                                selectedBarEvent = -1
                                            } else if (hasNote && !draggingNote) {
                                                selectedBarEvent = -1
                                                onSelect(startEvent, startString)
                                                val tapped = NotePosition(startEvent, startString)
                                                selectedNotes = setOf(tapped)
                                                editorFocusRequester.requestFocus()
                                            } else {
                                                selectedBarEvent = -1
                                                onSelect(-1, -1)
                                                selectedNotes = emptySet()
                                            }
                                        } else if (draggingSelection && editMode) {
                                            drag(down.id) { change ->
                                                noteDragDelta = change.position - down.position
                                                updateGroupDragPreview(noteDragDelta)
                                                change.consume()
                                            }
                                            if (groupDragFretDelta != 0) {
                                                selectedNotes = onTransposeSelectedNotes(selectedNotes, groupDragFretDelta)
                                            } else if (groupDragStringDelta != 0) {
                                                selectedNotes = onMoveDirection(selectedNotes, groupDragStringDelta)
                                            }
                                            groupDragActive = false
                                            groupDragFretDelta = 0
                                            groupDragStringDelta = 0
                                        } else if (draggingNote && editMode) {
                                            drag(down.id) { change ->
                                                noteDragDelta = change.position - down.position
                                                val targetSystem = (change.position.y / systemHeight.toPx()).toInt().coerceIn(0, systems - 1)
                                                val targetLocalY = change.position.y - targetSystem * systemHeight.toPx()
                                                val target = ((targetLocalY - tabStringTop.toPx()) / stringGap.toPx()).roundToInt().coerceIn(0, document.tuning.lastIndex)
                                                val horizontalDrag = kotlin.math.abs(noteDragDelta.x) > kotlin.math.abs(noteDragDelta.y)
                                                dragTargetString = if (horizontalDrag) startString else target
                                                val originalFret = document.events.getOrNull(startEvent)?.frets?.getOrNull(startString)
                                                val fretDelta = (noteDragDelta.x / 20.dp.toPx()).roundToInt()
                                                dragTargetFret = when {
                                                    originalFret == null -> -1
                                                    horizontalDrag -> (originalFret + fretDelta).coerceIn(0, 36)
                                                    dragTargetString in document.tuning.indices -> originalFret + document.tuning[startString] - document.tuning[dragTargetString]
                                                    else -> -1
                                                }
                                                auditionFretPreview(horizontalDrag)
                                                change.consume()
                                            }
                                            if (kotlin.math.abs(noteDragDelta.x) > kotlin.math.abs(noteDragDelta.y)) {
                                                val originalFret = document.events.getOrNull(startEvent)?.frets?.getOrNull(startString)
                                                if (originalFret != null && dragTargetFret >= 0 && dragTargetFret != originalFret) onSetFret(startEvent, startString, dragTargetFret)
                                                selectedNotes = setOf(NotePosition(startEvent, startString))
                                            } else {
                                                val target = dragTargetString
                                                if (target in document.tuning.indices && target != startString) {
                                                    onMove(startEvent, startString, target)
                                                    selectedNotes = setOf(NotePosition(startEvent, target))
                                                } else {
                                                    selectedNotes = setOf(NotePosition(startEvent, startString))
                                                }
                                            }
                                            dragTargetString = -1
                                            dragTargetFret = -1
                                        } else if (selectingLasso) {
                                            drag(down.id) { change ->
                                                val point = change.position
                                                val lastPoint = lassoPoints.lastOrNull()
                                                if (lastPoint == null || (point - lastPoint).getDistance() >= 6.dp.toPx()) {
                                                    lassoPoints += point
                                                    selectionLasso = lassoPoints.toList()
                                                }
                                                change.consume()
                                            }
                                            if (lassoPoints.size >= 3) {
                                                val added = document.events.flatMapIndexed { eventIndex, event ->
                                                    if (event.restDurationUnits != null) return@flatMapIndexed emptyList()
                                                    val eventSystem = eventIndex / columnsPerSystem
                                                    val local = eventIndex % columnsPerSystem
                                                    val x = leftPx + colGapPx * (local + 1)
                                                    event.frets.mapIndexedNotNull { stringIndex, fret ->
                                                        if (fret == null) null else {
                                                            val y = eventSystem * systemHeight.toPx() + tabStringTop.toPx() + stringGap.toPx() * stringIndex
                                                            NotePosition(eventIndex, stringIndex).takeIf { pointInPolygon(Offset(x, y), lassoPoints) }
                                                        }
                                                    }
                                                }.toSet()
                                                selectedNotes = selectedNotes + added
                                            }
                                            selectionLasso = null
                                        } else if (selectingRectangle) {
                                            drag(down.id) { change ->
                                                rectangleEnd = change.position
                                                selectionRect = Rect(
                                                    minOf(down.position.x, rectangleEnd.x), minOf(down.position.y, rectangleEnd.y),
                                                    maxOf(down.position.x, rectangleEnd.x), maxOf(down.position.y, rectangleEnd.y)
                                                )
                                                change.consume()
                                            }
                                            val rect = selectionRect
                                            if (rect != null) {
                                                val added = document.events.flatMapIndexed { eventIndex, event ->
                                                    if (event.restDurationUnits != null) return@flatMapIndexed emptyList()
                                                    val eventSystem = eventIndex / columnsPerSystem
                                                    val local = eventIndex % columnsPerSystem
                                                    val x = leftPx + colGapPx * (local + 1)
                                                    event.frets.mapIndexedNotNull { stringIndex, fret ->
                                                        if (fret == null) null else {
                                                            val y = eventSystem * systemHeight.toPx() + tabStringTop.toPx() + stringGap.toPx() * stringIndex
                                                            NotePosition(eventIndex, stringIndex).takeIf { x in rect.left..rect.right && y in rect.top..rect.bottom }
                                                        }
                                                    }
                                                }.toSet()
                                                selectedNotes = added
                                            }
                                            selectionRect = null
                                        }
                                        heldNote = null
                                    }
                                }) {
                                val systemHeightPx = systemHeight.toPx()
                                val rowGap = stringGap.toPx()
                                val left = leftPx
                                repeat(systems) { system ->
                                    val top = system * systemHeightPx
                                    if (system > 0) drawLine(muted.copy(alpha = 0.22f), Offset(0f, top), Offset(size.width, top), 1f)
                                    for (s in document.tuning.indices) {
                                        val y = top + tabStringTop.toPx() + rowGap * s
                                        drawLine(stringLine, Offset(left, y), Offset(size.width - 8.dp.toPx(), y), strokeWidth = 1.7f)
                                        drawText(textMeasurer, stringLabel(document.activePart, s, naming), Offset(5f, y - 8.dp.toPx()), style = TextStyle(color = ink, fontSize = 12.sp))
                                    }
                                }
                                document.events.forEachIndexed { i, event ->
                                    val system = i / columnsPerSystem
                                    val local = i % columnsPerSystem
                                    val top = system * systemHeightPx
                                    val x = left + colGapPx * (local + 1)
                                    if (playheadEventIndex == i) {
                                        val cursorTop = top + 12.dp.toPx()
                                        val cursorBottom = top + minOf(214.dp.toPx(), systemHeightPx - 4.dp.toPx())
                                        var dashY = cursorTop
                                        while (dashY < cursorBottom) {
                                            drawLine(highlight.copy(alpha = 0.82f), Offset(x, dashY), Offset(x, minOf(dashY + 5.dp.toPx(), cursorBottom)), strokeWidth = 1.5.dp.toPx())
                                            dashY += 9.dp.toPx()
                                        }
                                        val cursorTip = Path().apply {
                                            moveTo(x - 4.dp.toPx(), top + 5.dp.toPx())
                                            lineTo(x + 4.dp.toPx(), top + 5.dp.toPx())
                                            lineTo(x, top + 11.dp.toPx())
                                            close()
                                        }
                                        drawPath(cursorTip, highlight)
                                    }
                                    if (event.repeatStartBefore) {
                                        val repeatX = x - colGapPx / 2
                                        val repeatColor = if (i == selectedBarEvent) highlight else green
                                        val barBottom = minOf(214.dp.toPx(), systemHeightPx - 4.dp.toPx())
                                        drawLine(repeatColor, Offset(repeatX, top + 8.dp.toPx()), Offset(repeatX, top + barBottom), 3.5f)
                                        drawLine(repeatColor.copy(alpha = 0.75f), Offset(repeatX + 4.dp.toPx(), top + 8.dp.toPx()), Offset(repeatX + 4.dp.toPx(), top + barBottom), 1.5f)
                                        val dotY = top + tabStringTop.toPx() + rowGap * ((document.tuning.size - 1) / 2f)
                                        drawCircle(repeatColor, 2.2.dp.toPx(), Offset(repeatX + 8.dp.toPx(), dotY - 4.dp.toPx()))
                                        drawCircle(repeatColor, 2.2.dp.toPx(), Offset(repeatX + 8.dp.toPx(), dotY + 4.dp.toPx()))
                                    }
                                    if (event.barAfter) {
                                        val barColor = if (i == selectedBarEvent) highlight else green
                                        val barBottom = minOf(214.dp.toPx(), systemHeightPx - 4.dp.toPx())
                                        val repeatX = x + colGapPx / 2
                                        if (event.repeatEndAfter) {
                                            drawLine(barColor.copy(alpha = 0.75f), Offset(repeatX - 4.dp.toPx(), top + 8.dp.toPx()), Offset(repeatX - 4.dp.toPx(), top + barBottom), 1.5f)
                                        }
                                        drawLine(barColor, Offset(repeatX, top + 8.dp.toPx()), Offset(repeatX, top + barBottom), if (event.repeatEndAfter || i == selectedBarEvent) 3.5f else 2f)
                                        if (event.repeatEndAfter) {
                                            val dotY = top + tabStringTop.toPx() + rowGap * ((document.tuning.size - 1) / 2f)
                                            drawCircle(barColor, 2.2.dp.toPx(), Offset(repeatX - 8.dp.toPx(), dotY - 4.dp.toPx()))
                                            drawCircle(barColor, 2.2.dp.toPx(), Offset(repeatX - 8.dp.toPx(), dotY + 4.dp.toPx()))
                                            drawText(textMeasurer, "×${event.repeatCount}", Offset(repeatX - 16.dp.toPx(), top + 2.dp.toPx()), style = TextStyle(color = barColor, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                                        }
                                    }
                                    if (event.restDurationUnits != null) {
                                        val restCenter = Offset(x, top + tabStringTop.toPx() + rowGap * ((document.tuning.size - 1) / 2f))
                                        val restColor = if (selectedRestEvent == i || playingEventIndex == i) highlight else green
                                        if (selectedRestEvent == i) {
                                            drawRoundRect(
                                                selection.copy(alpha = 0.55f),
                                                Offset(restCenter.x - 17.dp.toPx(), restCenter.y - 21.dp.toPx()),
                                                androidx.compose.ui.geometry.Size(34.dp.toPx(), 42.dp.toPx()),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx())
                                            )
                                        }
                                        val restCode = lengthCodeForUnits(event.restDurationUnits, document.divisions) ?: 5
                                        drawRestGlyph(restCode, restCenter, restColor, 1.7f)
                                        if (playingEventIndex == i) {
                                            drawCircle(highlight, radius = 4.dp.toPx(), center = Offset(restCenter.x - 18.dp.toPx(), restCenter.y))
                                        }
                                    }
                                    if (event.restDurationUnits == null) event.frets.forEachIndexed { s, fret ->
                                        if (fret != null) {
                                            val y = top + tabStringTop.toPx() + rowGap * s
                                            val selected = NotePosition(i, s) in selectedNotes
                                            val groupPreview = groupDragActive && selected
                                            val groupTargetString = (s + groupDragStringDelta).takeIf { it in document.tuning.indices } ?: s
                                            val groupTargetFret = when {
                                                !groupPreview -> fret
                                                groupDragFretDelta != 0 -> fret + groupDragFretDelta
                                                groupDragStringDelta != 0 -> fret + document.tuning[s] - document.tuning[groupTargetString]
                                                else -> fret
                                            }
                                            val chosen = i == selectedEvent && s == selectedString
                                            val dropTarget = i == selectedEvent && s == dragTargetString && dragTargetString != selectedString
                                            val fretPreview = chosen && dragTargetString == selectedString && dragTargetFret >= 0
                                            val verticalMovePreview = chosen && dragTargetString in document.tuning.indices && dragTargetString != s
                                            val action = event.actions.getOrNull(s)
                                            // The notehead circle already delimits the fret; do not add notation parentheses.
                                            val noteLabel = (if (fretPreview) dragTargetFret else if (groupPreview) groupTargetFret else fret).toString()
                                            val isPlaying = playingEventIndex == i
                                            val isNextToPlay = upcomingNoteZoomEnabled && nextPlaybackEventIndex == i
                                            val normalRadius = 14.dp.toPx()
                                            val radius = when {
                                                isPlaying -> 22.dp.toPx()
                                                isNextToPlay -> (18f + anticipationGlow.value * 10f).dp.toPx()
                                                else -> normalRadius
                                            }
                                            val invalidFret = fret !in 0..36
                                            val noteFill = when {
                                                invalidFret -> error
                                                isPlaying -> highlight
                                                isNextToPlay -> selection
                                                fretPreview || selected -> selection
                                                dropTarget -> surfaceRaised
                                                chosen -> green
                                                else -> surfaceRaised
                                            }
                                            val noteOutline = when {
                                                invalidFret -> error
                                                isPlaying || isNextToPlay || fretPreview || selected || dropTarget || chosen -> highlight
                                                else -> line
                                            }
                                            val originAlpha = if (verticalMovePreview || groupPreview) 0.30f else 1f
                                            if (isPlaying) {
                                                drawCircle(highlight.copy(alpha = 0.32f), radius = radius + 9.dp.toPx(), center = Offset(x, y))
                                            } else if (isNextToPlay) {
                                                drawCircle(highlight.copy(alpha = anticipationGlow.value), radius = radius + 8.dp.toPx(), center = Offset(x, y))
                                            }
                                            drawCircle(noteFill.copy(alpha = originAlpha), radius = radius, center = Offset(x, y))
                                            drawCircle(noteOutline.copy(alpha = originAlpha), radius = radius, center = Offset(x, y), style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (isPlaying || selected || fretPreview) 3.dp.toPx() else 1.8.dp.toPx()))
                                            val labelFontSize = when {
                                                isPlaying -> 17.sp
                                                isNextToPlay -> (14f + anticipationGlow.value * 7f).sp
                                                else -> 11.sp
                                            }
                                            val labelHalfWidth = when {
                                                noteLabel.length > 2 && isPlaying -> 14.dp.toPx()
                                                noteLabel.length > 2 -> 11.dp.toPx()
                                                isPlaying -> 6.dp.toPx()
                                                isNextToPlay -> 8.dp.toPx()
                                                else -> 5.dp.toPx()
                                            }
                                            drawText(textMeasurer, noteLabel, Offset(x - labelHalfWidth, y - if (isPlaying) 11.dp.toPx() else 8.dp.toPx()), style = TextStyle(color = ink.copy(alpha = originAlpha), fontSize = labelFontSize, fontWeight = FontWeight.Bold))
                                            if (verticalMovePreview && dragTargetFret in 0..36) {
                                                val previewY = top + tabStringTop.toPx() + rowGap * dragTargetString
                                                val targetEmpty = event.frets.getOrNull(dragTargetString) == null
                                                val previewFill = if (targetEmpty) selection else surfaceRaised
                                                drawCircle(previewFill.copy(alpha = 0.94f), radius = radius, center = Offset(x, previewY))
                                                drawCircle(green, radius = radius, center = Offset(x, previewY), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
                                                val previewLabel = dragTargetFret.toString()
                                                drawText(textMeasurer, previewLabel, Offset(x - if (previewLabel.length > 2) 11.dp.toPx() else 5.dp.toPx(), previewY - 8.dp.toPx()), style = TextStyle(color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                                            }
                                            if (groupPreview && (groupDragFretDelta != 0 || groupDragStringDelta != 0)) {
                                                val previewY = top + tabStringTop.toPx() + rowGap * groupTargetString
                                                val targetIsSelected = NotePosition(i, groupTargetString) in selectedNotes
                                                val targetAvailable = event.frets.getOrNull(groupTargetString) == null || targetIsSelected
                                                val previewColor = if (groupTargetFret !in 0..36 || !targetAvailable) error else selection
                                                drawCircle(previewColor.copy(alpha = 0.94f), radius = radius, center = Offset(x, previewY))
                                                drawCircle(previewColor, radius = radius, center = Offset(x, previewY), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
                                                drawText(textMeasurer, groupTargetFret.toString(), Offset(x - 10.dp.toPx(), previewY - 8.dp.toPx()), style = TextStyle(color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                                            }
                                            if (heldNote == NotePosition(i, s)) {
                                                drawMoveArrows(Offset(x, y), radius, green)
                                            }
                                            if (fretPreview) {
                                                val previewText = "Fret $dragTargetFret"
                                                val previewLayout = textMeasurer.measure(previewText, style = TextStyle(color = paper, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                                                val bubbleWidth = previewLayout.size.width + 12.dp.toPx()
                                                val bubbleHeight = previewLayout.size.height + 6.dp.toPx()
                                                val bubbleLeft = (x - bubbleWidth / 2).coerceIn(0f, size.width - bubbleWidth)
                                                val bubbleTop = (y - radius - bubbleHeight - 5.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                                drawRoundRect(green, Offset(bubbleLeft, bubbleTop), androidx.compose.ui.geometry.Size(bubbleWidth, bubbleHeight), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                                                drawText(textMeasurer, previewText, Offset(bubbleLeft + 6.dp.toPx(), bubbleTop + 3.dp.toPx()), style = TextStyle(color = paper, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                                            }
                                            val shownLength = durationPreview?.takeIf { it.first == NotePosition(i, s) }?.second
                                                ?: event.lengthCodes.getOrNull(s)
                                                ?: event.durationUnits.getOrNull(s)?.let { lengthCodeForUnits(it, document.divisions) }
                                            shownLength?.let { code ->
                                                drawDurationGlyph(code, Offset(x + radius + 8.dp.toPx(), y - 7.dp.toPx()), green, 1.dp.toPx())
                                                if (durationPreview?.first == NotePosition(i, s)) {
                                                    drawText(textMeasurer, durationFraction(code), Offset(x + radius + 8.dp.toPx(), y - 22.dp.toPx()), style = TextStyle(color = green, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                                                }
                                            }
                                            if (action?.lowercaseChar() == 'v') {
                                                val waveWidth = 28.dp.toPx()
                                                val waveHeight = 3.dp.toPx()
                                                val waveY = y - radius - 4.dp.toPx()
                                                val segment = waveWidth / 3f
                                                val wave = Path().apply {
                                                    moveTo(x - waveWidth / 2, waveY)
                                                    repeat(3) { waveIndex ->
                                                        val startX = x - waveWidth / 2 + waveIndex * segment
                                                        cubicTo(startX + segment / 4, waveY - waveHeight, startX + segment * 3 / 4, waveY + waveHeight, startX + segment, waveY)
                                                    }
                                                }
                                                drawPath(wave, green, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                                            } else if (action != null) {
                                                val preferredActionX = if (local < columnsPerSystem - 1) x + colGapPx / 2 else x + 25.dp.toPx()
                                                // Keep labels inside the canvas: drawText derives its max width from the
                                                // remaining canvas area and throws if the origin is beyond the edge.
                                                val actionX = preferredActionX.coerceIn(10.dp.toPx(), (size.width - 18.dp.toPx()).coerceAtLeast(10.dp.toPx()))
                                                drawText(textMeasurer, action.toString(), Offset(actionX - 4.dp.toPx(), y - 8.dp.toPx()), style = TextStyle(color = green, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                                            }
                                        }
                                    }
                                }
                                selectionRect?.let { rect ->
                                    drawRect(green.copy(alpha = 0.20f), Offset(rect.left, rect.top), androidx.compose.ui.geometry.Size(rect.width, rect.height))
                                    drawRect(green, Offset(rect.left, rect.top), androidx.compose.ui.geometry.Size(rect.width, rect.height), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f))
                                }
                                selectionLasso?.takeIf { it.size > 1 }?.let { points ->
                                    points.zipWithNext().forEach { (start, end) ->
                                        drawLine(green, start, end, strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                    }
                                    drawLine(green, points.last(), points.first(), strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                }
                            }
                        }
                    }
            }
        }
        }
        if (phoneLandscape) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                phonePlaybackButton()
                Text("${document.tempoChanges.firstOrNull { it.eventIndex == 0 }?.beatsPerMinute ?: 120} BPM", modifier = Modifier.padding(start = 8.dp), color = muted, fontSize = 11.sp)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                EditModeToggle(editMode, onEditModeChange)
                if (editMode) {
                OutlinedButton(onClick = { selectMode = !selectMode }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(if (selectMode) "Select on" else "Select notes")
                }
                if (selectedNotePositions.isNotEmpty()) {
                    OutlinedButton(onClick = { onCopyNotes(selectedNotePositions) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("Copy") }
                    OutlinedButton(onClick = { onCutNotes(selectedNotePositions); selectedNotes = emptySet() }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("Cut") }
                }
                if (noteClipboardCanPaste) {
                    OutlinedButton(onClick = { selectedNotes = onPasteNotes(selectionClipboard!!, playheadEventIndex) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("Paste") }
                }
                OutlinedButton(onClick = deleteSelectedNotes, enabled = notePositionsToDelete.isNotEmpty(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(if (notePositionsToDelete.size == 1) "Delete note" else "Delete")
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    OutlinedButton(onClick = { entryFret = (entryFret - 1).coerceAtLeast(0) }, enabled = entryFret > 0, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("−") }
                    Text("Fret $entryFret", modifier = Modifier.padding(horizontal = 2.dp), color = ink, fontSize = 12.sp)
                    OutlinedButton(onClick = { entryFret = (entryFret + 1).coerceAtMost(24) }, enabled = entryFret < 24, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) { Text("+") }
                }
                Box {
                    OutlinedButton(
                        onClick = { showLengthMenu = true },
                        modifier = Modifier.semantics { contentDescription = "Note duration: ${legacyLengthLabel(selectedLengthCode)}" },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        DurationGlyphIcon(selectedLengthCode, Modifier.size(20.dp, 18.dp))
                        Text(" ▾", fontSize = 11.sp)
                    }
                    DropdownMenu(expanded = showLengthMenu, onDismissRequest = { showLengthMenu = false; durationMenuTargets = emptySet() }) {
                        (1..12).forEach { code ->
                            DropdownMenuItem(
                                text = { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { DurationGlyphIcon(code, Modifier.size(28.dp, 24.dp)); Text(legacyLengthLabel(code)) } },
                                onClick = {
                                    selectedLengthCode = code
                                    if (selectedRestEvent >= 0) onSetRestLength(selectedRestEvent, code)
                                    else if (selectedNotes.isNotEmpty()) onSetLength(selectedNotes, code)
                                    else if (selectedEvent >= 0 && selectedString >= 0) onSetLength(setOf(NotePosition(selectedEvent, selectedString)), code)
                                    showLengthMenu = false
                                    durationMenuTargets = emptySet()
                                }
                            )
                        }
                    }
                }
                }
            }
            if (editMode) {
                PhoneCollapsibleControlSection(
                    title = "Editing",
                    summary = "Bar lines · repeats · note tools · transpose",
                    preferenceKey = "phoneTabEditingControlsExpandedLandscape",
                    initiallyExpanded = false,
                    content = { editorActionButtons(phoneLayout) }
                )
            }
        }
        if (!phoneLayout && !tabletLayout) editorActions()
    }
    if ((phoneLayout && !phoneLandscape) || (tabletLayout && !tabletLandscape)) {
        BottomSheetScaffold(
            modifier = Modifier.navigationBarsPadding(),
            scaffoldState = tabControlsSheetState,
            // The Android navigation gesture area overlays the window in edge-to-edge mode.
            sheetPeekHeight = tabControlsSheetPeekHeight + 24.dp,
            sheetContainerColor = surface,
            sheetContentColor = ink,
            sheetDragHandle = {
                Column(
                    Modifier.fillMaxWidth().clickable {
                        coroutineScope.launch {
                            val sheet = tabControlsSheetState.bottomSheetState
                            if (sheet.currentValue == SheetValue.PartiallyExpanded) sheet.expand() else sheet.partialExpand()
                        }
                    }.semantics { contentDescription = "Pull up to open Tab controls" },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { BottomSheetDefaults.DragHandle() }
            },
            sheetContent = tabPullupControls
        ) { innerPadding ->
            Column(Modifier.fillMaxSize().padding(innerPadding), content = tabScreenContent)
        }
    } else if (tabletLandscape) {
        DismissibleNavigationDrawer(
            drawerState = tabletLandscapeControlsDrawer,
            // Keep score-wide horizontal gestures, such as lasso selection, out of the drawer drag detector.
            gesturesEnabled = false,
            drawerContent = {
                DismissibleDrawerSheet(
                    modifier = Modifier.widthIn(max = 420.dp),
                    drawerContainerColor = surface
                ) {
                    Column(
                        Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tab controls", Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { coroutineScope.launch { tabletLandscapeControlsDrawer.close() } }) {
                                Text("Done")
                            }
                        }
                        tabPullupControls()
                    }
                }
            }
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().padding(start = 28.dp),
                    content = tabScreenContent
                )
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(24.dp)
                        .pointerInput(tabletLandscapeControlsDrawer.currentValue) {
                            var horizontalDrag = 0f
                            val dragThreshold = 24.dp.toPx()
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, dragAmount ->
                                    horizontalDrag += dragAmount
                                    change.consume()
                                },
                                onDragEnd = {
                                    when {
                                        horizontalDrag > dragThreshold && tabletLandscapeControlsDrawer.currentValue == DrawerValue.Closed ->
                                            coroutineScope.launch { tabletLandscapeControlsDrawer.open() }
                                        horizontalDrag < -dragThreshold && tabletLandscapeControlsDrawer.currentValue == DrawerValue.Open ->
                                            coroutineScope.launch { tabletLandscapeControlsDrawer.close() }
                                    }
                                },
                                onDragCancel = { horizontalDrag = 0f }
                            )
                        }
                        .clickable { coroutineScope.launch { tabletLandscapeControlsDrawer.open() } }
                        .semantics { contentDescription = "Pull out Tab controls" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.width(4.dp).height(56.dp)
                            .background(green, RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize(), content = tabScreenContent)
    }
    }
    if (phoneLandscape && showLandscapeControls) {
        AlertDialog(
            onDismissRequest = { showLandscapeControls = false },
            title = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Menu", Modifier.weight(1f))
                    TextButton(onClick = { showLandscapeControls = false }) { Text("Done") }
                }
            },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NamingSelector("Tab names", namingOverride, inherited = naming, onSelect = onNamingOverride)
                    Text("File", color = green, fontWeight = FontWeight.SemiBold)
                    fileActions()
                    if (editMode) {
                        Text("History", color = green, fontWeight = FontWeight.SemiBold)
                        historyActions()
                        Text("Recording", color = green, fontWeight = FontWeight.SemiBold)
                        phoneRecordingControls()
                    }
                    Text("Playback", color = green, fontWeight = FontWeight.SemiBold)
                    phonePlaybackOptions()
                }
            },
            confirmButton = {}
        )
    }

}

@Composable
private fun EditModeToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.heightIn(min = 40.dp)
            .semantics { contentDescription = "Edit mode" }
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Edit mode", fontSize = 13.sp, color = ink)
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun pointInPolygon(point: Offset, polygon: List<Offset>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var previous = polygon.last()
    for (current in polygon) {
        val crossesScanline = (current.y > point.y) != (previous.y > point.y)
        if (crossesScanline) {
            val crossingX = (previous.x - current.x) * (point.y - current.y) / (previous.y - current.y) + current.x
            if (point.x < crossingX) inside = !inside
        }
        previous = current
    }
    return inside
}

@Composable
private fun RadioOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(32.dp)
            .semantics { contentDescription = label }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(Modifier.size(18.dp)) {
            val radius = size.minDimension / 2f - 1.dp.toPx()
            drawCircle(if (selected) green else muted, radius, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
            if (selected) drawCircle(green, radius = radius * 0.52f)
        }
        Text(label, fontSize = 13.sp, color = ink)
    }
}

@Composable
private fun RepeatCountDragControl(repeatCount: Int, onAdjust: (Int) -> Unit) {
    val density = LocalDensity.current
    val latestOnAdjust = rememberUpdatedState(onAdjust)
    Box(
        Modifier
            .background(surfaceRaised, RoundedCornerShape(50))
            .pointerInput(Unit) {
                val step = with(density) { 24.dp.toPx() }
                var remainder = 0f
                detectHorizontalDragGestures(
                    onDragStart = { remainder = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        remainder += amount
                        while (remainder >= step) {
                            latestOnAdjust.value(1)
                            remainder -= step
                        }
                        while (remainder <= -step) {
                            latestOnAdjust.value(-1)
                            remainder += step
                        }
                    }
                )
            }
            .semantics { contentDescription = "Repeat count $repeatCount; drag left or right to adjust" }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("↔", color = green, fontSize = 15.sp)
            Text("×$repeatCount", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun legacyLengthLabel(code: Int): String = when (code) {
    1 -> "Whole"
    2 -> "Dotted whole"
    3 -> "Half"
    4 -> "Dotted half"
    5 -> "Quarter"
    6 -> "Dotted quarter"
    7 -> "Eighth"
    8 -> "Dotted eighth"
    9 -> "16th"
    10 -> "Dotted 16th"
    11 -> "32nd"
    12 -> "Dotted 32nd"
    else -> "Quarter"
}

private val DURATION_DRAG_CODES = listOf(9, 7, 5, 3, 1) // Sixteenth through whole note.

private fun currentLengthCode(document: TabDocument, position: NotePosition): Int =
    document.events.getOrNull(position.eventIndex)?.let { event ->
        event.lengthCodes.getOrNull(position.stringIndex)
            ?: event.durationUnits.getOrNull(position.stringIndex)?.let { lengthCodeForUnits(it, document.divisions) }
    } ?: 5

private fun durationFraction(code: Int): String = when (code) {
    1 -> "1/1"
    2 -> "3/2"
    3 -> "1/2"
    4 -> "3/4"
    5 -> "1/4"
    6 -> "3/8"
    7 -> "1/8"
    8 -> "3/16"
    9 -> "1/16"
    10 -> "3/32"
    11 -> "1/32"
    12 -> "3/64"
    else -> "1/4"
}

private fun scoreSystemCountForViewport(
    viewportHeightPx: Int,
    systemHeightPx: Int,
    includePartialSystem: Boolean,
    maxSystems: Int
): Int {
    val safeSystemHeightPx = systemHeightPx.coerceAtLeast(1)
    val count = if (includePartialSystem) {
        (viewportHeightPx + safeSystemHeightPx - 1) / safeSystemHeightPx
    } else {
        viewportHeightPx / safeSystemHeightPx
    }
    return count.coerceIn(1, maxSystems)
}

private fun nearestNoteAt(document: TabDocument, position: Offset, systemHeightPx: Float, leftPx: Float, columnGapPx: Float, columnsPerSystem: Int, rowTopPx: Float, rowGapPx: Float, hitRadiusPx: Float): NotePosition? {
    var closest: NotePosition? = null
    var closestDistance = Float.POSITIVE_INFINITY
    document.events.forEachIndexed { eventIndex, event ->
        val system = eventIndex / columnsPerSystem
        val local = eventIndex % columnsPerSystem
        event.frets.forEachIndexed { stringIndex, fret ->
            if (fret != null) {
                val x = leftPx + columnGapPx * (local + 1)
                val y = system * systemHeightPx + rowTopPx + rowGapPx * stringIndex
                val dx = position.x - x
                val dy = position.y - y
                val distance = dx * dx + dy * dy
                if (distance < closestDistance) {
                    closestDistance = distance
                    closest = NotePosition(eventIndex, stringIndex)
                }
            }
        }
    }
    return closest?.takeIf { closestDistance <= hitRadiusPx * hitRadiusPx }
}

private fun lengthCodeForUnits(units: Int, divisions: Int): Int? = (1..12).firstOrNull { code ->
    val expected = when (code) {
        1 -> divisions * 4
        2 -> divisions * 6
        3 -> divisions * 2
        4 -> divisions * 3
        5 -> divisions
        6 -> divisions * 3 / 2
        7 -> divisions / 2
        8 -> divisions * 3 / 4
        9 -> divisions / 4
        10 -> divisions * 3 / 8
        11 -> divisions / 8
        else -> divisions * 3 / 16
    }
    expected == units
}

@Composable
private fun DurationGlyphIcon(code: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawDurationGlyph(code, Offset(size.width / 2f, size.height - 4.dp.toPx()), green, 1.dp.toPx())
    }
}

@Composable
private fun TabMarkerActionIcon(marker: MarkerPlacement) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 2.dp.toPx()
        val centerX = size.width / 2f
        val top = 2.dp.toPx()
        val bottom = size.height - top
        val barX = if (marker == MarkerPlacement.REPEAT_END) size.width * 0.65f else size.width * 0.35f
        drawLine(green, Offset(barX, top), Offset(barX, bottom), strokeWidth = stroke)
        if (marker == MarkerPlacement.BAR) {
            drawLine(green, Offset(centerX, top), Offset(centerX, bottom), strokeWidth = stroke)
        } else {
            val dotsX = if (marker == MarkerPlacement.REPEAT_START) size.width * 0.68f else size.width * 0.32f
            listOf(size.height * 0.38f, size.height * 0.62f).forEach { y ->
                drawCircle(green, radius = 1.7.dp.toPx(), center = Offset(dotsX, y))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMoveArrows(center: Offset, noteRadius: Float, color: Color) {
    val gap = 2.dp.toPx()
    val arrowLength = 5.dp.toPx()
    val headLength = 2.5.dp.toPx()
    val halfHeadWidth = 1.8.dp.toPx()
    val stroke = 1.4.dp.toPx()
    listOf(Offset(0f, -1f), Offset(0f, 1f), Offset(-1f, 0f), Offset(1f, 0f)).forEach { direction ->
        val start = center + direction * (noteRadius + gap)
        val tip = start + direction * arrowLength
        val back = tip - direction * headLength
        val perpendicular = Offset(-direction.y, direction.x) * halfHeadWidth
        drawLine(color, start, tip, strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, tip, back + perpendicular, strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, tip, back - perpendicular, strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDurationGlyph(code: Int, headCenter: Offset, color: Color, unit: Float) {
    val headWidth = 6f * unit
    val headHeight = 4f * unit
    val head = androidx.compose.ui.geometry.Rect(
        headCenter.x - headWidth / 2f,
        headCenter.y - headHeight / 2f,
        headCenter.x + headWidth / 2f,
        headCenter.y + headHeight / 2f
    )
    val openHead = code <= 4
    drawOval(
        color,
        topLeft = Offset(head.left, head.top),
        size = androidx.compose.ui.geometry.Size(head.width, head.height),
        style = if (openHead) androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4f * unit) else androidx.compose.ui.graphics.drawscope.Fill
    )
    if (code >= 3) {
        val stemX = head.right - 0.5f * unit
        val stemTop = headCenter.y - 15f * unit
        drawLine(color, Offset(stemX, headCenter.y), Offset(stemX, stemTop), strokeWidth = 1.4f * unit)
        val flags = ((code - 5) / 2).coerceIn(0, 3)
        repeat(flags) { index ->
            val flagTop = stemTop + index * 3.5f * unit
            val flag = Path().apply {
                moveTo(stemX, flagTop)
                cubicTo(stemX + 6f * unit, flagTop + 1f * unit, stemX + 6f * unit, flagTop + 4f * unit, stemX + 2f * unit, flagTop + 6f * unit)
            }
            drawPath(flag, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.3f * unit))
        }
    }
    if (code in 2..12 && code % 2 == 0) {
        drawCircle(color, radius = 1.2f * unit, center = Offset(head.right + 3f * unit, headCenter.y))
    }
}

/** Draw a staff-style rest mark centered at the event's single time position. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRestGlyph(code: Int, center: Offset, color: Color, unit: Float) {
    if (code in 1..4) {
        val y = center.y + if (code <= 2) 1f else -4f * unit
        drawRect(color, Offset(center.x - 4f * unit, y), androidx.compose.ui.geometry.Size(8f * unit, 3f * unit))
        if (code == 2 || code == 4) drawCircle(color, radius = 1.5f * unit, center = Offset(center.x + 7f * unit, center.y - 1f * unit))
        return
    }
    val spine = Path().apply {
        moveTo(center.x + 2f * unit, center.y - 9f * unit)
        cubicTo(center.x - 5f * unit, center.y - 8f * unit, center.x + 4f * unit, center.y - 4f * unit, center.x - 1f * unit, center.y - 1f * unit)
        cubicTo(center.x - 5f * unit, center.y + 2f * unit, center.x + 4f * unit, center.y + 5f * unit, center.x - 2f * unit, center.y + 9f * unit)
        lineTo(center.x - 4f * unit, center.y + 12f * unit)
    }
    drawPath(spine, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * unit, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    val flags = when (code) {
        7, 8 -> 1
        9, 10 -> 2
        11, 12 -> 3
        else -> 0
    }
    repeat(flags) { index ->
        val y = center.y - 6f * unit + index * 4.5f * unit
        val flag = Path().apply {
            moveTo(center.x + 1f * unit, y)
            cubicTo(center.x + 7f * unit, y + 1f * unit, center.x + 5f * unit, y + 5f * unit, center.x + 2f * unit, y + 6f * unit)
        }
        drawPath(flag, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8f * unit, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
    if (code in 2..12 && code % 2 == 0) {
        drawCircle(color, radius = 1.5f * unit, center = Offset(center.x + 7f * unit, center.y - 1f * unit))
    }
}

@Composable
private fun ChordPage(
    tuning: List<Int>,
    database: ChordDatabase,
    databaseLoaded: Boolean,
    naming: ChordNamingSystem,
    namingOverride: ChordNamingSystem?,
    onNamingOverride: (ChordNamingSystem?) -> Unit,
    compactLandscape: Boolean = false,
    tablatureStringGap: Dp? = null,
    compactPortrait: Boolean = false,
) {
    var selectedFrets by remember(tuning) { mutableStateOf(List<Int?>(tuning.size) { null }) }
    var micPitchGuesses by remember(tuning) { mutableStateOf(emptyList<Int>()) }
    val selectedPitchClasses = remember(tuning, selectedFrets) {
        selectedFrets.mapIndexedNotNull { string, fret -> fret?.let { ((tuning[string] + it) % 12 + 12) % 12 } }.toSet()
    }
    val detectedChord = remember(selectedPitchClasses) { identifyChord(selectedPitchClasses) }
    val detectedPossibilities = remember(selectedPitchClasses) { identifyChordPossibilities(selectedPitchClasses) }
    var chordQuery by remember { mutableStateOf("") }
    val searchedChord = remember(chordQuery, naming) { parseChordSymbol(chordQuery, naming) }
    val voicings = remember(tuning, database, searchedChord) {
        searchedChord?.let { database.find(tuning, it) }.orEmpty()
    }
    val changeBuilderFrets: (List<Int?>) -> Unit = { frets ->
        selectedFrets = frets
        val notes = frets.mapIndexedNotNull { string, fret -> fret?.let { ((tuning[string] + it) % 12 + 12) % 12 } }.toSet()
        chordQuery = identifyChord(notes)?.name(naming).orEmpty()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = compactLandscape && maxWidth > maxHeight
        if (landscape) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GuitarInputPanel(GuitarInputMode.CHORD_GUESS, tuning, naming, compactLandscape = true) { pitches, rankedGuess ->
                            micPitchGuesses = pitches
                            rankedGuess?.let { chordQuery = it.name(naming) }
                        }
                        ChordBuilderCard(tuning, selectedFrets, selectedPitchClasses, detectedChord, chordQuery, { chordQuery = it }, naming, namingOverride, onNamingOverride, micPitchGuesses,
                            compactLandscape = true, tablatureStringGap = tablatureStringGap, showChordInput = false,
                            onFretsChanged = changeBuilderFrets,
                            possibilities = detectedPossibilities,
                            onChoosePossibility = { chordQuery = it.name(naming) },
                            onClear = { changeBuilderFrets(List(tuning.size) { null }) })
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = chordQuery, onValueChange = { chordQuery = it }, placeholder = { Text("Name a chord") }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
                        ChordLookupPanel(
                            searchedChord, voicings, databaseLoaded, changeBuilderFrets, naming,
                            onChooseChord = { chordQuery = it.name(naming) }
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compactPortrait) 6.dp else 12.dp)) {
                GuitarInputPanel(GuitarInputMode.CHORD_GUESS, tuning, naming, compactPortrait = compactPortrait) { pitches, rankedGuess ->
                    micPitchGuesses = pitches
                    rankedGuess?.let { chordQuery = it.name(naming) }
                }
                ChordBuilderCard(tuning, selectedFrets, selectedPitchClasses, detectedChord, chordQuery, { chordQuery = it }, naming, namingOverride, onNamingOverride, micPitchGuesses, tablatureStringGap = tablatureStringGap, compactPortrait = compactPortrait,
                    onFretsChanged = changeBuilderFrets,
                    possibilities = detectedPossibilities,
                    onChoosePossibility = { chordQuery = it.name(naming) },
                    onClear = { changeBuilderFrets(List(tuning.size) { null }) })
                ChordLookupPanel(
                    searchedChord, voicings, databaseLoaded, changeBuilderFrets, naming,
                    onChooseChord = { chordQuery = it.name(naming) }
                )
            }
        }
    }
}

@Composable
private fun ChordLookupPanel(
    chord: ChordSymbol?,
    voicings: List<ChordVoicing>,
    databaseLoaded: Boolean,
    onLoadShape: (List<Int?>) -> Unit,
    naming: ChordNamingSystem,
    onChooseChord: (ChordSymbol) -> Unit = {},
    showStarterChords: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (chord == null && showStarterChords) {
            Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Chord shapes", fontSize = 18.sp, color = ink, fontWeight = FontWeight.SemiBold)
                    Text("Type a chord above or start with a common shape.", fontSize = 13.sp, color = muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("C", "G", "D", "A", "E", "Am", "Em", "Dm", "Cm").mapNotNull { parseChordSymbol(it, naming) }.forEach { suggestion ->
                            FilterChip(
                                selected = false,
                                onClick = { onChooseChord(suggestion) },
                                label = { Text(suggestion.name(naming)) }
                            )
                        }
                    }
                }
            }
        }
        chord?.let {
            Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("${it.name(naming)} · ${it.pitchClasses.sorted().joinToString(" · ") { pc -> noteName(pc, naming) }}", fontSize = 18.sp, color = ink, fontWeight = FontWeight.SemiBold)
                    when {
                        !databaseLoaded -> Text("Loading shapes…", fontSize = 13.sp, color = muted)
                        voicings.isEmpty() -> Text("No built-in fingering for this chord.", fontSize = 13.sp, color = muted)
                        else -> {
                            val open = voicings.filter { shape -> shape.kind == VoicingKind.OPEN }
                            val barre = voicings.filter { shape -> shape.kind == VoicingKind.BARRE }
                            val fretted = voicings.filter { shape -> shape.kind == VoicingKind.OTHER }
                            if (open.isNotEmpty()) VoicingStrip("OPEN", open, onLoadShape, naming)
                            if (barre.isNotEmpty()) VoicingStrip("BARRE", barre, onLoadShape, naming)
                            if (fretted.isNotEmpty()) VoicingStrip("FRETTED", fretted, onLoadShape, naming)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChordBuilderCard(
    tuning: List<Int>,
    selectedFrets: List<Int?>,
    pitchClasses: Set<Int>,
    chord: ChordSymbol?,
    chordQuery: String,
    onChordQueryChange: (String) -> Unit,
    naming: ChordNamingSystem,
    namingOverride: ChordNamingSystem?,
    onNamingOverride: (ChordNamingSystem?) -> Unit,
    micPitchGuesses: List<Int>,
    compactLandscape: Boolean = false,
    tablatureStringGap: Dp? = null,
    compactPortrait: Boolean = false,
    showChordInput: Boolean = true,
    onFretsChanged: (List<Int?>) -> Unit,
    possibilities: List<ChordSymbol>,
    onChoosePossibility: (ChordSymbol) -> Unit,
    onClear: () -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    var showInstructions by remember { mutableStateOf(false) }
    val stringNames = listOf("e", noteName(11, naming), "G", "D", "A", "E")
    val chartLabelWidth = 64.dp
    val fretCellWidth = 58.dp
    Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(if (compactLandscape) 8.dp else if (compactPortrait) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 2.dp else 0.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
              val compactHeader = compactLandscape || maxWidth < 600.dp
              if (compactHeader) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  if (showChordInput) OutlinedTextField(value = chordQuery, onValueChange = onChordQueryChange, placeholder = { Text("Name a chord") }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NamingSelector("Chord names", namingOverride, inherited = naming, onSelect = onNamingOverride)
                    Text("${selectedFrets.count { it != null }} / ${tuning.size}", fontSize = 12.sp, color = muted)
                    TextButton(onClick = { showInstructions = !showInstructions }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text(if (showInstructions) "Hide help" else "How to", fontSize = 12.sp) }
                  }
                }
              } else Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = chordQuery,
                    onValueChange = onChordQueryChange,
                    placeholder = { Text("Name a chord") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.width(12.dp))
                NamingSelector("Chord names", namingOverride, inherited = naming, onSelect = onNamingOverride)
                Text("${selectedFrets.count { it != null }} / ${tuning.size} strings", fontSize = 12.sp, color = muted)
                TextButton(onClick = { showInstructions = !showInstructions }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(if (showInstructions) "Hide help" else "How to", fontSize = 12.sp)
                }
              }
            }
            if (showInstructions) {
                Text("Tap a fret for each string. Fret 0 is open; tap × to mute a string. A matching chord name appears below.", fontSize = 12.sp, color = muted)
            }
            if (!compactLandscape || micPitchGuesses.isNotEmpty()) Text(
                if (micPitchGuesses.isEmpty()) "Mic pitch guesses · none detected" else
                    "Mic pitch guesses · orange · ${micPitchGuesses.sorted().joinToString(" · ") { "${noteName(it, naming)} (${it})" }}",
                fontSize = 11.sp,
                color = if (micPitchGuesses.isEmpty()) muted else Color(0xFFE6A34C),
                maxLines = if (compactLandscape) 1 else Int.MAX_VALUE
            )
            Spacer(Modifier.height(if (compactPortrait) 2.dp else 4.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val responsivePhoneChart = maxWidth < 600.dp
                val labelWidthDp = if (responsivePhoneChart) 42.dp else chartLabelWidth
                val cellWidthDp = if (responsivePhoneChart) ((maxWidth - labelWidthDp) / 13).coerceAtLeast(22.dp) else fretCellWidth
                val rowHeightDp = when {
                    compactLandscape -> tablatureStringGap ?: 20.dp
                    compactPortrait -> 42.dp
                    tablatureStringGap != null -> maxOf(tablatureStringGap, 48.dp)
                    responsivePhoneChart -> 42.dp
                    else -> 48.dp
                }
                val stringTopDp = if (tablatureStringGap != null) 24.dp else 0.dp
                val chartHeight = if (tablatureStringGap != null) stringTopDp + rowHeightDp * (tuning.size - 1).toFloat() + 20.dp else rowHeightDp * tuning.size.toFloat() + 38.dp
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Canvas(Modifier.width(labelWidthDp + cellWidthDp * 13f).height(chartHeight).pointerInput(tuning, selectedFrets, cellWidthDp, rowHeightDp, stringTopDp) {
                    detectTapGestures { tap ->
                        val rowGap = rowHeightDp.toPx()
                        val string = ((tap.y - stringTopDp.toPx()) / rowGap).roundToInt().coerceIn(0, tuning.lastIndex)
                        val labelWidthPx = labelWidthDp.toPx()
                        val fret = if (tap.x < labelWidthPx) null else ((tap.x - labelWidthPx) / cellWidthDp.toPx()).toInt().coerceIn(0, 12)
                        val updated = selectedFrets.toMutableList()
                        updated[string] = if (fret == null || updated[string] == fret) null else fret
                        onFretsChanged(updated)
                    }
                }) {
                    val labelWidth = labelWidthDp.toPx()
                    val cellWidth = cellWidthDp.toPx()
                    val rowGap = rowHeightDp.toPx()
                    val gridRight = labelWidth + cellWidth * 13
                    for (fret in 0..12) {
                        val x = labelWidth + (fret + 0.5f) * cellWidth
                        drawText(textMeasurer, fret.toString(), Offset(x - 4.dp.toPx(), 3.dp.toPx()), style = TextStyle(color = muted, fontSize = 10.sp))
                    }
                    for (string in tuning.indices) {
                        val y = if (tablatureStringGap != null) stringTopDp.toPx() + rowGap * string else rowGap * (string + 1)
                        drawLine(stringLine, Offset(labelWidth, y), Offset(gridRight, y), 1.7f)
                        drawText(textMeasurer, stringNames.getOrElse(string) { "S${string + 1}" }, Offset(34.dp.toPx(), y - 8.dp.toPx()), style = TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        val activeFret = selectedFrets[string]
                        val stringMarker = activeFret?.let { fret -> noteName(tuning[string] + fret, naming) } ?: "×"
                        drawText(textMeasurer, stringMarker, Offset(8.dp.toPx(), y - 9.dp.toPx()), style = TextStyle(color = if (activeFret == null) error else green, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        for (fret in 0..12) {
                            val x = labelWidth + (fret + 1f) * cellWidth
                            drawLine(if (fret == 0) ink else line, Offset(x, y - rowGap * 0.42f), Offset(x, y + rowGap * 0.42f), if (fret == 0) 2.4f else 1f)
                        }
                        micPitchGuesses.forEach { midi ->
                            val fret = midi - tuning[string]
                            if (fret in 0..12) {
                                val x = labelWidth + (fret + 0.5f) * cellWidth
                                drawCircle(Color(0xFFE6A34C), 11.dp.toPx(), Offset(x, y))
                                drawText(textMeasurer, noteName(midi, naming), Offset(x - 8.dp.toPx(), y - 6.dp.toPx()), style = TextStyle(color = paper, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                            }
                        }
                        selectedFrets[string]?.let { fret ->
                            val x = labelWidth + (fret + 0.5f) * cellWidth
                            drawCircle(green, 13.dp.toPx(), Offset(x, y))
                            drawText(textMeasurer, fret.toString(), Offset(x - 4.dp.toPx(), y - 7.dp.toPx()), style = TextStyle(color = paper, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
                }
            }
            Spacer(Modifier.height(if (compactPortrait) 4.dp else 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(chord?.name(naming) ?: if (pitchClasses.isEmpty()) "Choose notes above" else "No common chord match yet", color = if (chord != null) green else ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (pitchClasses.isNotEmpty()) Text(pitchClasses.sorted().joinToString(" · ") { noteName(it, naming) }, color = muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClear) { Text("Clear") }
            }
            if (possibilities.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Text("Also recognized:", fontSize = 12.sp, color = muted)
                    possibilities.drop(1).forEach { possibility ->
                        TextButton(onClick = { onChoosePossibility(possibility) }, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) {
                            Text(possibility.name(naming), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoicingStrip(title: String, voicings: List<ChordVoicing>, onSelect: ((List<Int?>) -> Unit)? = null, naming: ChordNamingSystem = ChordNamingSystem.US) {
    Column {
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 11.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            voicings.forEach { voicing ->
                val onClick = onSelect?.let { select -> { select(voicing.frets) } }
                VoicingCard(voicing, onClick, naming)
            }
        }
    }
}

@Composable
private fun VoicingCard(voicing: ChordVoicing, onClick: (() -> Unit)? = null, naming: ChordNamingSystem = ChordNamingSystem.US) {
    val textMeasurer = rememberTextMeasurer()
    Card(Modifier.width(310.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 3.dp), colors = CardDefaults.cardColors(containerColor = surfaceRaised), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.width(132.dp).height(142.dp)) {
                val left = 19.dp.toPx(); val right = size.width - 6.dp.toPx()
                val top = 23.dp.toPx(); val bottom = size.height - 15.dp.toPx()
                val dx = (right - left) / 5f; val dy = (bottom - top) / 4f
                for (i in 0..5) drawLine(line, Offset(left + dx * i, top), Offset(left + dx * i, bottom), 1.2f)
                for (i in 0..4) drawLine(if (voicing.baseFret == 1 && i == 0) ink else line, Offset(left, top + dy * i), Offset(right, top + dy * i), if (voicing.baseFret == 1 && i == 0) 2.5f else 1.2f)
                if (voicing.baseFret > 1) drawText(textMeasurer, voicing.baseFret.toString(), Offset(0f, top + dy * 0.65f), style = TextStyle(color = ink, fontSize = 10.sp))
                voicing.barreFret?.let { barreFret ->
                    if (barreFret in voicing.baseFret until voicing.baseFret + 4) {
                        val stringColumns = voicing.frets.asReversed().mapIndexedNotNull { column, fret -> if (fret == barreFret) column else null }
                        if (stringColumns.size > 1) {
                            val y = top + (barreFret - voicing.baseFret + 0.5f) * dy
                            drawLine(green.copy(alpha = 0.65f), Offset(left + dx * stringColumns.first(), y), Offset(left + dx * stringColumns.last(), y), strokeWidth = 7.dp.toPx())
                        }
                    }
                }
                voicing.frets.asReversed().forEachIndexed { column, fret ->
                    val x = left + dx * column
                    when {
                        fret == null -> drawText(textMeasurer, "×", Offset(x - 4.dp.toPx(), 3.dp.toPx()), style = TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        fret == 0 -> drawText(textMeasurer, "○", Offset(x - 5.dp.toPx(), 3.dp.toPx()), style = TextStyle(color = ink, fontSize = 12.sp))
                        fret >= voicing.baseFret && fret < voicing.baseFret + 4 -> {
                            val y = top + (fret - voicing.baseFret + 0.5f) * dy
                            drawCircle(green, 7.dp.toPx(), Offset(x, y))
                            val finger = voicing.fingers.getOrElse(voicing.fingers.lastIndex - column) { 0 }
                            if (finger > 0) drawText(textMeasurer, finger.toString(), Offset(x - 3.dp.toPx(), y - 5.dp.toPx()), style = TextStyle(color = paper, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
                listOf("E", "A", "D", "G", noteName(11, naming), "e").forEachIndexed { column, label ->
                    drawText(textMeasurer, label, Offset(left + dx * column - 3.dp.toPx(), bottom + 2.dp.toPx()), style = TextStyle(color = muted, fontSize = 8.sp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(voicing.label, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("Fingers e B G D A E", color = muted, fontSize = 9.sp)
                Text(voicing.fingers.joinToString(" ") { if (it == 0) "·" else it.toString() }, color = green, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Frets e B G D A E", color = muted, fontSize = 9.sp)
                Text(voicing.frets.joinToString(" ") { it?.toString() ?: "×" }, color = green, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ScalePage(
    tuning: List<Int>,
    database: ChordDatabase,
    databaseLoaded: Boolean,
    naming: ChordNamingSystem,
    tablatureStringGap: Dp? = null,
    compactLayout: Boolean = false,
) {
    val textMeasurer = rememberTextMeasurer()
    var key by remember { mutableIntStateOf(0) }
    var scaleIndex by remember { mutableIntStateOf(0) }
    val scale = scales[scaleIndex]
    val scaleChords = remember(key, scale) { chordsInScale(key, scale) }
    var selectedScaleChord by remember(key, scale) { mutableStateOf<ChordSymbol?>(null) }
    val scaleChordVoicings = remember(tuning, database, selectedScaleChord) {
        selectedScaleChord?.let { database.find(tuning, it) }.orEmpty()
    }
    val mainOctaveRoot = remember(tuning, key) {
        var lowest: Triple<Int, Int, Int>? = null
        for (string in tuning.indices) {
            val openPitch = tuning[string]
            for (fretWithinOctave in 0 until SEMITONES_PER_OCTAVE) {
                val pitch = openPitch + fretWithinOctave
                if (pitchClassOf(pitch) == key) {
                    val current = lowest
                    if (
                        current == null || pitch < current.first ||
                        (pitch == current.first && fretWithinOctave < current.third) ||
                        (pitch == current.first && fretWithinOctave == current.third && string < current.second)
                    ) {
                        lowest = Triple(pitch, string, fretWithinOctave)
                    }
                }
            }
        }
        lowest
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val stackedScaleSummary = compactLayout || maxWidth < 900.dp
        val scaleStringGap = if (compactLayout || tablatureStringGap == null) {
            tablatureStringGap
        } else {
            val availableGap = ((maxHeight - 650.dp).coerceAtLeast(0.dp) / (tuning.size - 1).toFloat()).coerceIn(32.dp, 56.dp)
            maxOf(tablatureStringGap, availableGap)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    var keyExpanded by remember { mutableStateOf(false) }
                    var scaleExpanded by remember { mutableStateOf(false) }
                    if (compactLayout) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("SCALE EXPLORER", fontSize = 11.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1)
                                Text("Find the shape", fontSize = 18.sp, color = ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) {
                                    OutlinedButton(onClick = { keyExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Key: ${noteName(key, naming)}  ▾", maxLines = 1) }
                                    DropdownMenu(keyExpanded, { keyExpanded = false }) { noteNames.indices.forEach { i -> DropdownMenuItem(text = { Text(noteName(i, naming)) }, onClick = { key = i; keyExpanded = false }) } }
                                }
                                Box(Modifier.weight(1f)) {
                                    OutlinedButton(
                                        onClick = { scaleExpanded = true },
                                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Scale: ${scale.name}; choose scale" }
                                    ) {
                                        Text(scale.name, maxLines = 2, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
                                    }
                                    DropdownMenu(scaleExpanded, { scaleExpanded = false }) { scales.forEachIndexed { i, sc -> DropdownMenuItem(text = { Text(sc.name) }, onClick = { scaleIndex = i; scaleExpanded = false }) } }
                                }
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("SCALE EXPLORER", fontSize = 11.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1)
                            Text("Find the shape across your fretboard", fontSize = 18.sp, color = ink, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Spacer(Modifier.weight(1f))
                            Box {
                                OutlinedButton(onClick = { keyExpanded = true }) { Text("${noteName(key, naming)}  ▾") }
                                DropdownMenu(keyExpanded, { keyExpanded = false }) { noteNames.indices.forEach { i -> DropdownMenuItem(text = { Text(noteName(i, naming)) }, onClick = { key = i; keyExpanded = false }) } }
                            }
                            Box {
                                OutlinedButton(onClick = { scaleExpanded = true }) { Text("${scale.name}  ▾") }
                                DropdownMenu(scaleExpanded, { scaleExpanded = false }) { scales.forEachIndexed { i, sc -> DropdownMenuItem(text = { Text(sc.name) }, onClick = { scaleIndex = i; scaleExpanded = false }) } }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val noteSet = scale.steps.map { (it + key) % 12 }.toSet()
                    val scaleBoardHeight = if (scaleStringGap == null) (tuning.size * 54 + 26).dp else 50.dp + scaleStringGap * (tuning.size - 1).toFloat()
                    Canvas(Modifier.fillMaxWidth().height(scaleBoardHeight)) {
                        val gapY = scaleStringGap?.toPx() ?: size.height / (tuning.size + 1)
                        val firstStringY = if (scaleStringGap != null) 24.dp.toPx() else gapY
                        val gapX = size.width / 14f
                        val nodeRadius = minOf(18.dp.toPx(), gapX * 0.4f, gapY * 0.4f)
                        val noteTextStyle = TextStyle(color = paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        for (s in tuning.indices) {
                            val y = if (tablatureStringGap != null) firstStringY + gapY * s else gapY * (s + 1)
                            drawLine(stringLine, Offset(0f, y), Offset(size.width, y), 1.7f)
                            for (fret in 0..12) {
                                val pitch = tuning[s] + fret
                                val pitchClass = ((pitch % 12) + 12) % 12
                                if (pitchClass in noteSet) {
                                    val x = gapX * (fret + 1)
                                    val mainOctave = mainOctaveRoot?.let { pitch >= it.first && pitch < it.first + 12 } == true
                                    val noteColor = if (mainOctave) highlight else if (fret == 0) surfaceRaised else green
                                    drawCircle(noteColor, nodeRadius, Offset(x, y))
                                    val noteText = noteName(pitchClass, naming)
                                    val noteLayout = textMeasurer.measure(
                                        text = noteText,
                                        style = noteTextStyle.copy(color = if (fret == 0 && !mainOctave) ink else paper),
                                    )
                                    drawText(
                                        noteLayout,
                                        topLeft = Offset(x - noteLayout.size.width / 2f, y - noteLayout.size.height / 2f),
                                    )
                                }
                            }
                        }
                        for (fret in 0..12) {
                            val x = gapX * (fret + 1)
                            drawText(textMeasurer, fret.toString(), Offset(x - 4.dp.toPx(), size.height - 18.dp.toPx()), style = TextStyle(color = muted, fontSize = 10.sp, fontWeight = FontWeight.Medium))
                        }
                    }
                    Text("Frets 0–12  ·  tuning follows the loaded tab", fontSize = 12.sp, color = muted)
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(10.dp).background(highlight, RoundedCornerShape(50)))
                        val rootDescription = mainOctaveRoot?.let { root ->
                            val stringName = listOf("e", "B", "G", "D", "A", "E").getOrElse(root.second) { "S${root.second + 1}" }
                            "$stringName string, fret ${root.third}"
                        } ?: "root position not found"
                        Text("Highlighted octave: ${noteName(key, naming)} through ${noteName((key + 11) % 12, naming)} · starts at $rootDescription", Modifier.weight(1f), fontSize = 12.sp, color = ink)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    val scaleNotesContent: @Composable () -> Unit = {
                        Column(Modifier.fillMaxWidth().background(surfaceRaised, RoundedCornerShape(12.dp)).padding(12.dp)) {
                            Text("SCALE NOTES", fontSize = 11.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("${noteName(key, naming)} ${scale.name}: " + scale.steps.joinToString(" · ") { noteName((key + it) % 12, naming) }, fontSize = 13.sp, color = ink)
                        }
                    }
                    val scaleChordContent: @Composable () -> Unit = {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("CHORDS IN THIS SCALE", fontSize = 11.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("Select a chord to see playable shapes", fontSize = 14.sp, color = ink, fontWeight = FontWeight.SemiBold)
                            if (scaleChords.isEmpty()) {
                                Text("No common triads found for this scale.", fontSize = 13.sp, color = muted)
                            } else if (stackedScaleSummary) {
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    scaleChords.forEach { chord ->
                                        FilterChip(selected = selectedScaleChord == chord, onClick = { selectedScaleChord = chord }, label = { Text(chord.name(naming)) })
                                    }
                                }
                            } else {
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    scaleChords.forEach { chord ->
                                        FilterChip(selected = selectedScaleChord == chord, onClick = { selectedScaleChord = chord }, label = { Text(chord.name(naming)) })
                                    }
                                }
                            }
                        }
                    }
                    if (stackedScaleSummary) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            scaleNotesContent()
                            scaleChordContent()
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { scaleNotesContent() }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(2.5f)) { scaleChordContent() }
                        }
                    }
                    selectedScaleChord?.let { chord ->
                        Spacer(Modifier.height(10.dp))
                        Text("${chord.name(naming)} · ${chord.pitchClasses.sorted().joinToString(" · ") { noteName(it, naming) }}", fontSize = 14.sp, color = ink)
                        if (!databaseLoaded) Text("Loading chord shapes…", fontSize = 12.sp, color = muted)
                        else if (scaleChordVoicings.isEmpty()) Text("No built-in fingering for this chord.", fontSize = 12.sp, color = muted)
                        else {
                            listOf(VoicingKind.OPEN to "OPEN", VoicingKind.BARRE to "BARRE", VoicingKind.OTHER to "FRETTED").forEach { (kind, title) ->
                                val group = scaleChordVoicings.filter { it.kind == kind }
                                if (group.isNotEmpty()) VoicingStrip(title, group.take(4), naming = naming)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = surfaceRaised), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontSize = 10.sp, color = green, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(4.dp)); Text(body, fontSize = 13.sp, color = ink)
        }
    }
}

