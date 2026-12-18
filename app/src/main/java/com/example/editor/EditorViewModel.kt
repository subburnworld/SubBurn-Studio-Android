package com.example.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectFileStorage
import com.example.data.local.ProjectRepository
import com.example.fonts.FontManager
import com.example.media.VideoInspector
import com.example.media.WaveformExtractor
import com.example.model.ExportSettings
import com.example.model.ImageOverlayItem
import com.example.model.ProjectDocument
import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TextOverlayItem
import com.example.subtitle.SubtitleValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class SaveStatus {
    SAVED,
    UNSAVED,
    SAVING
}

enum class SelectionType {
    NONE,
    SUBTITLE,
    TEXT_OVERLAY,
    IMAGE_OVERLAY
}

data class EditorUiState(
    val isLoading: Boolean = true,
    val project: ProjectDocument? = null,
    val recoveryCandidate: ProjectDocument? = null,
    val sourceAccessible: Boolean = true,
    val playheadMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val selectedSubtitleIds: Set<String> = emptySet(),
    val selectedTextOverlayId: String? = null,
    val selectedImageOverlayId: String? = null,
    val editingGlobalStyle: Boolean = false,
    val copiedStyle: SubtitleStyle? = null,
    val copiedSubtitle: SubtitleEntry? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val waveformExtracting: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val activeSelectionType: SelectionType
        get() = when {
            selectedSubtitleIds.isNotEmpty() -> SelectionType.SUBTITLE
            selectedTextOverlayId != null -> SelectionType.TEXT_OVERLAY
            selectedImageOverlayId != null -> SelectionType.IMAGE_OVERLAY
            else -> SelectionType.NONE
        }

    val primarySelectedSubtitle: SubtitleEntry?
        get() {
            val id = selectedSubtitleIds.firstOrNull() ?: return null
            return project?.subtitles?.firstOrNull { it.id == id }
        }

    val selectedTextOverlay: TextOverlayItem?
        get() = project?.textOverlays?.firstOrNull { it.id == selectedTextOverlayId }

    val selectedImageOverlay: ImageOverlayItem?
        get() = project?.imageOverlays?.firstOrNull { it.id == selectedImageOverlayId }
}

class EditorViewModel(
    private val projectRepository: ProjectRepository,
    private val preferencesRepository: PreferencesRepository,
    private val fileStorage: ProjectFileStorage,
    private val videoInspector: VideoInspector,
    private val waveformExtractor: WaveformExtractor,
    val fontManager: FontManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val undoRedo = UndoRedoManager<ProjectDocument>()
    private var autosaveJob: Job? = null
    private var waveformJob: Job? = null
    private var loadedProjectId: String? = null

    fun loadProject(projectId: String) {
        if (loadedProjectId == projectId && _uiState.value.project != null) return
        loadedProjectId = projectId
        undoRedo.clear()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            fontManager.ensureLoaded()
            val loaded = projectRepository.loadProject(projectId)
            if (loaded == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Project file could not be loaded."
                    )
                }
                return@launch
            }
            val doc = loaded.document
            val uri = Uri.parse(doc.sourceVideo.uriString)
            val accessible = videoInspector.canOpenUri(uri)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    project = doc,
                    recoveryCandidate = loaded.newerRecovery,
                    sourceAccessible = accessible,
                    playheadMs = doc.lastPlayheadMs.coerceIn(0L, doc.sourceVideo.durationMs.coerceAtLeast(0L)),
                    canUndo = false,
                    canRedo = false,
                    saveStatus = SaveStatus.SAVED,
                )
            }
            if (accessible && doc.waveformPeaks.isEmpty() && doc.sourceVideo.audioStreamCount > 0) {
                extractWaveformInBackground(doc.id, uri, doc.sourceVideo.durationMs)
            }
        }
    }

    fun acceptRecoverySnapshot() {
        val recovery = _uiState.value.recoveryCandidate ?: return
        _uiState.update {
            it.copy(
                project = recovery,
                recoveryCandidate = null,
                saveStatus = SaveStatus.UNSAVED,
                statusMessage = "Recovered unsaved backup."
            )
        }
        scheduleAutosave()
    }

    fun dismissRecoverySnapshot() {
        _uiState.update { it.copy(recoveryCandidate = null) }
    }

    private fun extractWaveformInBackground(projectId: String, uri: Uri, durationMs: Long) {
        waveformJob?.cancel()
        waveformJob = viewModelScope.launch {
            _uiState.update { it.copy(waveformExtracting = true) }
            val peaks = waveformExtractor.extractPeaks(uri, durationMs, bucketCount = 400)
            _uiState.update { state ->
                val proj = state.project
                if (proj != null && proj.id == projectId && peaks.isNotEmpty()) {
                    val updated = proj.copy(waveformPeaks = peaks)
                    viewModelScope.launch { projectRepository.saveProject(updated, writeRecoveryBackup = false) }
                    state.copy(project = updated, waveformExtracting = false)
                } else {
                    state.copy(waveformExtracting = false)
                }
            }
        }
    }

    fun relinkVideo(newUri: Uri) {
        val current = _uiState.value.project ?: return
        viewModelScope.launch {
            val info = videoInspector.inspect(newUri)
            if (!info.isSupported) {
                _uiState.update { it.copy(errorMessage = info.compatibilityIssue ?: "Selected video is unsupported.") }
                return@launch
            }
            mutateProject(recordHistory = true) { doc ->
                doc.copy(sourceVideo = info)
            }
            _uiState.update { it.copy(sourceAccessible = true, statusMessage = "Source video relinked.") }
            if (info.audioStreamCount > 0) {
                extractWaveformInBackground(current.id, newUri, info.durationMs)
            }
        }
    }

    fun updatePlayhead(ms: Long) {
        val maxMs = _uiState.value.project?.sourceVideo?.durationMs?.coerceAtLeast(0L) ?: Long.MAX_VALUE
        _uiState.update { it.copy(playheadMs = ms.coerceIn(0L, maxMs)) }
    }

    fun setPlaying(playing: Boolean) {
        _uiState.update { it.copy(isPlaying = playing) }
    }

    fun toggleMute() {
        _uiState.update { it.copy(isMuted = !it.isMuted) }
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed.coerceIn(0.25f, 2.0f)) }
    }

    fun selectSubtitle(id: String, multiSelect: Boolean = false) {
        _uiState.update { state ->
            val nextSet = if (multiSelect) {
                if (id in state.selectedSubtitleIds) state.selectedSubtitleIds - id else state.selectedSubtitleIds + id
            } else {
                setOf(id)
            }
            state.copy(
                selectedSubtitleIds = nextSet,
                selectedTextOverlayId = null,
                selectedImageOverlayId = null,
                editingGlobalStyle = false,
            )
        }
    }

    fun selectAllSubtitles() {
        val allIds = _uiState.value.project?.subtitles?.map { it.id }?.toSet() ?: emptySet()
        _uiState.update {
            it.copy(
                selectedSubtitleIds = allIds,
                selectedTextOverlayId = null,
                selectedImageOverlayId = null,
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedSubtitleIds = emptySet(),
                selectedTextOverlayId = null,
                selectedImageOverlayId = null,
            )
        }
    }

    fun selectTextOverlay(id: String) {
        _uiState.update {
            it.copy(
                selectedSubtitleIds = emptySet(),
                selectedTextOverlayId = id,
                selectedImageOverlayId = null,
                editingGlobalStyle = false,
            )
        }
    }

    fun selectImageOverlay(id: String) {
        _uiState.update {
            it.copy(
                selectedSubtitleIds = emptySet(),
                selectedTextOverlayId = null,
                selectedImageOverlayId = id,
                editingGlobalStyle = false,
            )
        }
    }

    fun setEditingGlobalStyle(global: Boolean) {
        _uiState.update { it.copy(editingGlobalStyle = global) }
    }

    fun addSubtitleAtPlayhead(initialText: String = "New subtitle") {
        val state = _uiState.value
        val doc = state.project ?: return
        if (doc.trackStates.subtitlesLocked) {
            _uiState.update { it.copy(statusMessage = "Subtitle track is locked.") }
            return
        }
        val dur = doc.sourceVideo.durationMs.coerceAtLeast(3000L)
        val start = state.playheadMs.coerceIn(0L, (dur - 500L).coerceAtLeast(0L))
        val end = (start + 2500L).coerceAtMost(dur)
        val newEntry = SubtitleEntry(
            id = UUID.randomUUID().toString(),
            startMs = start,
            endMs = end.coerceAtLeast(start + 300L),
            text = initialText,
        )
        mutateProject { d ->
            d.copy(subtitles = (d.subtitles + newEntry).sortedBy { it.startMs })
        }
        selectSubtitle(newEntry.id)
    }

    fun updateSubtitleText(id: String, text: String) {
        mutateProject { doc ->
            doc.copy(subtitles = doc.subtitles.map { if (it.id == id) it.copy(text = text) else it })
        }
    }

    fun updateSubtitleTiming(id: String, startMs: Long, endMs: Long, recordHistory: Boolean = true) {
        val doc = _uiState.value.project ?: return
        val maxMs = doc.sourceVideo.durationMs.coerceAtLeast(startMs + 200L)
        val safeStart = startMs.coerceIn(0L, (maxMs - 100L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn(safeStart + 100L, maxMs.coerceAtLeast(safeStart + 100L))
        mutateProject(recordHistory = recordHistory) { d ->
            d.copy(
                subtitles = d.subtitles.map {
                    if (it.id == id) it.copy(startMs = safeStart, endMs = safeEnd) else it
                }.sortedBy { it.startMs }
            )
        }
    }

    fun recordUndoCheckpoint() {
        val doc = _uiState.value.project ?: return
        undoRedo.recordBeforeMutation(doc)
        _uiState.update { it.copy(canUndo = undoRedo.canUndo, canRedo = undoRedo.canRedo) }
    }

    fun deleteSelectedSubtitles() {
        val ids = _uiState.value.selectedSubtitleIds
        if (ids.isEmpty()) return
        mutateProject { doc ->
            doc.copy(subtitles = doc.subtitles.filterNot { it.id in ids })
        }
        _uiState.update { it.copy(selectedSubtitleIds = emptySet()) }
    }

    fun duplicateSubtitle(id: String) {
        val doc = _uiState.value.project ?: return
        val target = doc.subtitles.firstOrNull { it.id == id } ?: return
        val dur = target.durationMs.coerceAtLeast(500L)
        val maxMs = doc.sourceVideo.durationMs.coerceAtLeast(target.endMs + dur)
        val newStart = target.endMs.coerceAtMost((maxMs - dur).coerceAtLeast(0L))
        val copy = target.copy(
            id = UUID.randomUUID().toString(),
            startMs = newStart,
            endMs = (newStart + dur).coerceAtMost(maxMs),
        )
        mutateProject { d ->
            d.copy(subtitles = (d.subtitles + copy).sortedBy { it.startMs })
        }
        selectSubtitle(copy.id)
    }

    fun splitSubtitle(id: String) {
        val doc = _uiState.value.project ?: return
        val target = doc.subtitles.firstOrNull { it.id == id } ?: return
        if (target.durationMs < 300L) {
            _uiState.update { it.copy(statusMessage = "Subtitle is too short to split.") }
            return
        }
        val playhead = _uiState.value.playheadMs
        val splitPoint = if (playhead in (target.startMs + 100L)..(target.endMs - 100L)) playhead else null
        val (first, second) = SubtitleValidator.splitEntry(target, splitPoint)
        mutateProject { d ->
            d.copy(
                subtitles = (d.subtitles.filterNot { it.id == id } + first + second).sortedBy { it.startMs }
            )
        }
        selectSubtitle(second.id)
    }

    fun mergeSubtitleWithNext(id: String) {
        val doc = _uiState.value.project ?: return
        val sorted = doc.subtitles.sortedBy { it.startMs }
        val idx = sorted.indexOfFirst { it.id == id }
        if (idx == -1 || idx >= sorted.lastIndex) return
        val merged = SubtitleValidator.mergeEntries(sorted[idx], sorted[idx + 1])
        val removedIds = setOf(sorted[idx].id, sorted[idx + 1].id)
        mutateProject { d ->
            d.copy(
                subtitles = (d.subtitles.filterNot { it.id in removedIds } + merged).sortedBy { it.startMs }
            )
        }
        selectSubtitle(merged.id)
    }

    fun copySelectedSubtitle() {
        val sub = _uiState.value.primarySelectedSubtitle ?: return
        _uiState.update { it.copy(copiedSubtitle = sub, statusMessage = "Subtitle copied.") }
    }

    fun pasteSubtitleAtPlayhead() {
        val copied = _uiState.value.copiedSubtitle ?: return
        val doc = _uiState.value.project ?: return
        val dur = copied.durationMs.coerceAtLeast(500L)
        val maxMs = doc.sourceVideo.durationMs.coerceAtLeast(_uiState.value.playheadMs + dur)
        val start = _uiState.value.playheadMs.coerceIn(0L, (maxMs - 100L).coerceAtLeast(0L))
        val pasted = copied.copy(
            id = UUID.randomUUID().toString(),
            startMs = start,
            endMs = (start + dur).coerceAtMost(maxMs),
        )
        mutateProject { d -> d.copy(subtitles = (d.subtitles + pasted).sortedBy { it.startMs }) }
        selectSubtitle(pasted.id)
    }

    fun bulkShiftSubtitles(deltaMs: Long, selectedOnly: Boolean = false) {
        val selected = _uiState.value.selectedSubtitleIds
        mutateProject { doc ->
            val maxMs = doc.sourceVideo.durationMs.takeIf { it > 0L }
            val updated = if (selectedOnly && selected.isNotEmpty()) {
                doc.subtitles.map { entry ->
                    if (entry.id in selected) {
                        SubtitleValidator.shiftAll(listOf(entry), deltaMs, maxMs).first()
                    } else entry
                }
            } else {
                SubtitleValidator.shiftAll(doc.subtitles, deltaMs, maxMs)
            }
            doc.copy(subtitles = updated.sortedBy { it.startMs })
        }
    }

    fun replaceSubtitleText(query: String, replacement: String, selectedOnly: Boolean) {
        if (query.isEmpty()) return
        val targets = if (selectedOnly && _uiState.value.selectedSubtitleIds.isNotEmpty()) {
            _uiState.value.selectedSubtitleIds
        } else null
        mutateProject { doc ->
            doc.copy(subtitles = SubtitleValidator.replaceText(doc.subtitles, query, replacement, true, targets))
        }
    }

    fun resolveSubtitleOverlaps() {
        mutateProject { doc ->
            doc.copy(subtitles = SubtitleValidator.resolveOverlaps(doc.subtitles))
        }
    }

    fun importSubtitles(entries: List<SubtitleEntry>, replaceExisting: Boolean) {
        mutateProject { doc ->
            val next = if (replaceExisting) entries else doc.subtitles + entries
            doc.copy(subtitles = next.sortedBy { it.startMs })
        }
        _uiState.update { it.copy(statusMessage = "Imported ${entries.size} subtitle entries.") }
    }

    // Styling (Global default + individual override preservation!)
    fun updateGlobalSubtitleStyle(transform: (SubtitleStyle) -> SubtitleStyle) {
        mutateProject { doc ->
            doc.copy(globalSubtitleStyle = transform(doc.globalSubtitleStyle))
        }
    }

    fun updateSelectedSubtitleStyleOverride(transform: (SubtitleStyle) -> SubtitleStyle) {
        val selected = _uiState.value.selectedSubtitleIds
        if (selected.isEmpty()) {
            updateGlobalSubtitleStyle(transform)
            return
        }
        mutateProject { doc ->
            doc.copy(
                subtitles = doc.subtitles.map { entry ->
                    if (entry.id in selected) {
                        val base = entry.styleOverride ?: doc.globalSubtitleStyle
                        entry.copy(styleOverride = transform(base))
                    } else entry
                }
            )
        }
    }

    fun resetSelectedSubtitleToGlobal() {
        val selected = _uiState.value.selectedSubtitleIds
        if (selected.isEmpty()) return
        mutateProject { doc ->
            doc.copy(
                subtitles = doc.subtitles.map { entry ->
                    if (entry.id in selected) entry.copy(styleOverride = null, positionOverrideX = null, positionOverrideY = null)
                    else entry
                }
            )
        }
    }

    fun copyActiveStyle() {
        val state = _uiState.value
        val doc = state.project ?: return
        val style = when {
            state.selectedTextOverlay != null -> state.selectedTextOverlay!!.style
            state.primarySelectedSubtitle != null -> state.primarySelectedSubtitle!!.styleOverride ?: doc.globalSubtitleStyle
            else -> doc.globalSubtitleStyle
        }
        _uiState.update { it.copy(copiedStyle = style, statusMessage = "Style copied.") }
    }

    fun pasteStyle() {
        val copied = _uiState.value.copiedStyle ?: return
        val state = _uiState.value
        when {
            state.selectedTextOverlayId != null -> {
                updateTextOverlay(state.selectedTextOverlayId) { it.copy(style = copied) }
            }
            state.selectedSubtitleIds.isNotEmpty() && !state.editingGlobalStyle -> {
                updateSelectedSubtitleStyleOverride { copied }
            }
            else -> updateGlobalSubtitleStyle { copied }
        }
    }

    fun saveStyleAsPreset(name: String, style: SubtitleStyle) {
        viewModelScope.launch {
            projectRepository.saveSubtitlePreset(name, style)
            _uiState.update { it.copy(statusMessage = "Saved preset '$name'.") }
        }
    }

    fun applyStylePreset(style: SubtitleStyle, applyToGlobal: Boolean) {
        if (applyToGlobal || _uiState.value.selectedSubtitleIds.isEmpty()) {
            updateGlobalSubtitleStyle { style }
        } else {
            updateSelectedSubtitleStyleOverride { style }
        }
    }

    fun pushRecentColor(argb: Long) {
        viewModelScope.launch { preferencesRepository.pushRecentColor(argb) }
    }

    // Text Overlays
    fun addTextOverlay(template: TextOverlayItem? = null) {
        val doc = _uiState.value.project ?: return
        val dur = doc.sourceVideo.durationMs.coerceAtLeast(5000L)
        val item = (template ?: TextOverlayItem(
            name = "Watermark ${doc.textOverlays.size + 1}",
            text = "SubBurn Studio",
            startMs = 0L,
            endMs = dur,
            entireVideo = true,
        )).copy(
            id = UUID.randomUUID().toString(),
            zIndex = (doc.textOverlays.maxOfOrNull { it.zIndex } ?: 0) + 1,
        )
        mutateProject { d -> d.copy(textOverlays = d.textOverlays + item) }
        selectTextOverlay(item.id)
    }

    fun updateTextOverlay(id: String, recordHistory: Boolean = true, transform: (TextOverlayItem) -> TextOverlayItem) {
        mutateProject(recordHistory = recordHistory) { doc ->
            doc.copy(textOverlays = doc.textOverlays.map { if (it.id == id) transform(it) else it })
        }
    }

    fun duplicateTextOverlay(id: String) {
        val doc = _uiState.value.project ?: return
        val target = doc.textOverlays.firstOrNull { it.id == id } ?: return
        val copy = target.copy(
            id = UUID.randomUUID().toString(),
            name = "${target.name} Copy",
            style = target.style.copy(
                horizontalPosNorm = (target.style.horizontalPosNorm - 0.05f).coerceIn(0.1f, 0.9f),
                verticalPosNorm = (target.style.verticalPosNorm + 0.05f).coerceIn(0.1f, 0.9f),
            ),
            zIndex = (doc.textOverlays.maxOfOrNull { it.zIndex } ?: 0) + 1,
        )
        mutateProject { d -> d.copy(textOverlays = d.textOverlays + copy) }
        selectTextOverlay(copy.id)
    }

    fun deleteTextOverlay(id: String) {
        mutateProject { doc -> doc.copy(textOverlays = doc.textOverlays.filterNot { it.id == id }) }
        _uiState.update { if (it.selectedTextOverlayId == id) it.copy(selectedTextOverlayId = null) else it }
    }

    fun saveTextOverlayToLibrary(item: TextOverlayItem) {
        viewModelScope.launch {
            projectRepository.saveTextWatermarkToLibrary(item)
            _uiState.update { it.copy(statusMessage = "Saved text watermark to library.") }
        }
    }

    // Image Overlays
    fun importImageOverlay(uri: Uri) {
        val doc = _uiState.value.project ?: return
        viewModelScope.launch {
            runCatching {
                val localPath = fileStorage.copyWatermarkImage(uri)
                val dur = doc.sourceVideo.durationMs.coerceAtLeast(5000L)
                val item = ImageOverlayItem(
                    id = UUID.randomUUID().toString(),
                    name = "Logo ${doc.imageOverlays.size + 1}",
                    localAssetPath = localPath,
                    originalUriString = uri.toString(),
                    startMs = 0L,
                    endMs = dur,
                    entireVideo = true,
                    zIndex = (doc.imageOverlays.maxOfOrNull { it.zIndex } ?: 0) + 1,
                )
                mutateProject { d -> d.copy(imageOverlays = d.imageOverlays + item) }
                selectImageOverlay(item.id)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to import logo image.") }
            }
        }
    }

    fun addImageOverlayFromLibrary(template: ImageOverlayItem) {
        val doc = _uiState.value.project ?: return
        val item = template.copy(
            id = UUID.randomUUID().toString(),
            startMs = 0L,
            endMs = doc.sourceVideo.durationMs.coerceAtLeast(5000L),
        )
        mutateProject { d -> d.copy(imageOverlays = d.imageOverlays + item) }
        selectImageOverlay(item.id)
    }

    fun updateImageOverlay(id: String, recordHistory: Boolean = true, transform: (ImageOverlayItem) -> ImageOverlayItem) {
        mutateProject(recordHistory = recordHistory) { doc ->
            doc.copy(imageOverlays = doc.imageOverlays.map { if (it.id == id) transform(it) else it })
        }
    }

    fun duplicateImageOverlay(id: String) {
        val doc = _uiState.value.project ?: return
        val target = doc.imageOverlays.firstOrNull { it.id == id } ?: return
        val copy = target.copy(
            id = UUID.randomUUID().toString(),
            name = "${target.name} Copy",
            centerXNorm = (target.centerXNorm - 0.06f).coerceIn(0.1f, 0.9f),
            centerYNorm = (target.centerYNorm + 0.06f).coerceIn(0.1f, 0.9f),
        )
        mutateProject { d -> d.copy(imageOverlays = d.imageOverlays + copy) }
        selectImageOverlay(copy.id)
    }

    fun deleteImageOverlay(id: String) {
        mutateProject { doc -> doc.copy(imageOverlays = doc.imageOverlays.filterNot { it.id == id }) }
        _uiState.update { if (it.selectedImageOverlayId == id) it.copy(selectedImageOverlayId = null) else it }
    }

    fun saveImageOverlayToLibrary(item: ImageOverlayItem) {
        viewModelScope.launch {
            projectRepository.saveImageWatermarkToLibrary(item)
            _uiState.update { it.copy(statusMessage = "Saved logo watermark to library.") }
        }
    }

    // Track controls
    fun toggleSubtitlesLock() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(subtitlesLocked = !d.trackStates.subtitlesLocked))
    }

    fun toggleSubtitlesVisibility() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(subtitlesHidden = !d.trackStates.subtitlesHidden))
    }

    fun toggleTextOverlaysLock() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(textOverlaysLocked = !d.trackStates.textOverlaysLocked))
    }

    fun toggleTextOverlaysVisibility() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(textOverlaysHidden = !d.trackStates.textOverlaysHidden))
    }

    fun toggleImageOverlaysLock() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(imageOverlaysLocked = !d.trackStates.imageOverlaysLocked))
    }

    fun toggleImageOverlaysVisibility() = mutateProject { d ->
        d.copy(trackStates = d.trackStates.copy(imageOverlaysHidden = !d.trackStates.imageOverlaysHidden))
    }

    fun setZoomLevel(zoom: Float) {
        val current = _uiState.value.project ?: return
        _uiState.update {
            it.copy(project = current.copy(trackStates = current.trackStates.copy(zoomLevel = zoom.coerceIn(0.4f, 6.0f))))
        }
    }

    fun toggleSnap() = mutateProject(recordHistory = false) { d ->
        d.copy(trackStates = d.trackStates.copy(snapEnabled = !d.trackStates.snapEnabled))
    }

    fun toggleSafeGuides() = mutateProject(recordHistory = false) { d ->
        d.copy(trackStates = d.trackStates.copy(safeGuidesVisible = !d.trackStates.safeGuidesVisible))
    }

    fun updateExportSettings(settings: ExportSettings) {
        mutateProject(recordHistory = false) { d -> d.copy(exportSettings = settings) }
    }

    fun undo() {
        val current = _uiState.value.project ?: return
        val prev = undoRedo.undo(current) ?: return
        _uiState.update {
            it.copy(
                project = prev,
                canUndo = undoRedo.canUndo,
                canRedo = undoRedo.canRedo,
                saveStatus = SaveStatus.UNSAVED,
            )
        }
        scheduleAutosave()
    }

    fun redo() {
        val current = _uiState.value.project ?: return
        val next = undoRedo.redo(current) ?: return
        _uiState.update {
            it.copy(
                project = next,
                canUndo = undoRedo.canUndo,
                canRedo = undoRedo.canRedo,
                saveStatus = SaveStatus.UNSAVED,
            )
        }
        scheduleAutosave()
    }

    fun saveNow() {
        val doc = _uiState.value.project ?: return
        autosaveJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
            val withPlayhead = doc.copy(lastPlayheadMs = _uiState.value.playheadMs)
            projectRepository.saveProject(withPlayhead, writeRecoveryBackup = true)
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVED, statusMessage = "Project saved.") }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    private fun mutateProject(recordHistory: Boolean = true, transform: (ProjectDocument) -> ProjectDocument) {
        val current = _uiState.value.project ?: return
        if (recordHistory) {
            undoRedo.recordBeforeMutation(current)
        }
        val updated = transform(current).copy(updatedAtMs = System.currentTimeMillis())
        _uiState.update {
            it.copy(
                project = updated,
                canUndo = undoRedo.canUndo,
                canRedo = undoRedo.canRedo,
                saveStatus = SaveStatus.UNSAVED,
            )
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(1500L)
            val doc = _uiState.value.project ?: return@launch
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
            val withPlayhead = doc.copy(lastPlayheadMs = _uiState.value.playheadMs)
            projectRepository.saveProject(withPlayhead, writeRecoveryBackup = true)
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        waveformJob?.cancel()
        autosaveJob?.cancel()
    }
}
