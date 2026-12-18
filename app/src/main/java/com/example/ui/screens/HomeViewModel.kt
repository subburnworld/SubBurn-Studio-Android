package com.example.ui.screens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExportHistoryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectRepository
import com.example.data.local.StudioPreferences
import com.example.data.local.SubtitlePresetEntity
import com.example.data.local.WatermarkAssetEntity
import com.example.media.VideoInspector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val projectRepository: ProjectRepository,
    private val preferencesRepository: PreferencesRepository,
    private val videoInspector: VideoInspector,
) : ViewModel() {

    val projects: StateFlow<List<ProjectEntity>> = projectRepository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val presets: StateFlow<List<SubtitlePresetEntity>> = projectRepository.allPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watermarks: StateFlow<List<WatermarkAssetEntity>> = projectRepository.allWatermarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportHistory: StateFlow<List<ExportHistoryEntity>> = projectRepository.allExportHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<StudioPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioPreferences())

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importError = MutableStateFlow<String?>(null)
    val importError: StateFlow<String?> = _importError.asStateFlow()

    fun importVideoAndCreateProject(
        uri: Uri,
        onCreated: (projectId: String) -> Unit,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            _importError.value = null
            val info = videoInspector.inspect(uri)
            if (!info.isSupported) {
                _isImporting.value = false
                _importError.value = info.compatibilityIssue ?: "This video cannot be processed on this device."
                return@launch
            }
            val thumb = videoInspector.extractThumbnail(uri, 1_000_000L)
            val prefs = preferencesRepository.preferencesFlow.first()
            val doc = projectRepository.createProject(
                title = info.displayName.substringBeforeLast('.'),
                sourceVideo = info,
                defaultStyle = prefs.defaultSubtitleStyle,
                thumbnail = thumb,
            )
            _isImporting.value = false
            onCreated(doc.id)
        }
    }

    fun relinkProjectVideo(projectId: String, newUri: Uri, onRelinked: (String) -> Unit) {
        viewModelScope.launch {
            _isImporting.value = true
            val loaded = projectRepository.loadProject(projectId)?.document
            val info = videoInspector.inspect(newUri)
            if (!info.isSupported || loaded == null) {
                _isImporting.value = false
                _importError.value = info.compatibilityIssue ?: "Selected video is incompatible."
                return@launch
            }
            val thumb = videoInspector.extractThumbnail(newUri, 1_000_000L)
            val thumbPath = if (thumb != null) null else null
            projectRepository.saveProject(loaded.copy(sourceVideo = info))
            _isImporting.value = false
            onRelinked(projectId)
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch { projectRepository.duplicateProject(projectId) }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch { projectRepository.renameProject(projectId, newName) }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch { projectRepository.deleteProject(projectId) }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch { projectRepository.deleteSubtitlePreset(id) }
    }

    fun deleteWatermark(id: String) {
        viewModelScope.launch { projectRepository.deleteWatermarkAsset(id) }
    }

    fun clearImportError() {
        _importError.value = null
    }
}
