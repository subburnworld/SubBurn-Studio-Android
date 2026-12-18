package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.example.R
import com.example.data.local.StudioPreferences
import com.example.editor.EditorUiState
import com.example.editor.EditorViewModel
import com.example.editor.SaveStatus
import com.example.editor.SelectionType
import com.example.fonts.StudioFont
import com.example.model.ProjectDocument
import com.example.model.TimecodeFormatter
import com.example.render.BurnInCompositor
import com.example.ui.components.LabeledSlider
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.StyleControlsPanel
import com.example.ui.theme.AmberBurn
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun EditorScreen(
    projectId: String,
    viewModel: EditorViewModel,
    compositor: BurnInCompositor,
    preferences: StudioPreferences,
    onBack: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenOverlays: () -> Unit,
    onOpenExport: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val fonts by viewModel.fontManager.fonts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(projectId) {
        viewModel.loadProject(projectId)
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val relinkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.relinkVideo(uri)
        }
    }

    val logoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importImageOverlay(uri)
    }

    var showSyncDialog by remember { mutableStateOf(false) }

    val project = state.project

    // Media3 ExoPlayer lifecycle
    val exoPlayer = remember(project?.id, project?.sourceVideo?.uriString, state.sourceAccessible) {
        if (project != null && state.sourceAccessible) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(project.sourceVideo.uriString)))
                prepare()
                seekTo(state.playheadMs)
                volume = if (state.isMuted) 0f else 1f
                playbackParameters = PlaybackParameters(state.playbackSpeed)
                playWhenReady = state.isPlaying
            }
        } else null
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer?.release()
        }
    }

    // Sync player -> playheadMs while playing
    LaunchedEffect(exoPlayer, state.isPlaying) {
        if (exoPlayer != null) {
            exoPlayer.playWhenReady = state.isPlaying
            while (state.isPlaying) {
                viewModel.updatePlayhead(exoPlayer.currentPosition)
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    viewModel.setPlaying(false)
                }
                delay(33L)
            }
        }
    }

    LaunchedEffect(exoPlayer, state.isMuted, state.playbackSpeed) {
        exoPlayer?.let { p ->
            p.volume = if (state.isMuted) 0f else 1f
            p.playbackParameters = PlaybackParameters(state.playbackSpeed)
        }
    }

    val seekToMs: (Long) -> Unit = { targetMs ->
        viewModel.updatePlayhead(targetMs)
        exoPlayer?.seekTo(targetMs)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.saveNow()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            project?.title ?: "Workspace",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val saveText = when (state.saveStatus) {
                            SaveStatus.SAVED -> stringResource(R.string.action_saved)
                            SaveStatus.SAVING -> stringResource(R.string.action_saving)
                            SaveStatus.UNSAVED -> "Edited"
                        }
                        Text(saveText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::undo,
                        enabled = state.canUndo,
                        modifier = Modifier.testTag("editor_undo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.action_undo))
                    }
                    IconButton(
                        onClick = viewModel::redo,
                        enabled = state.canRedo,
                        modifier = Modifier.testTag("editor_redo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.action_redo))
                    }
                    IconButton(
                        onClick = viewModel::saveNow,
                        modifier = Modifier.testTag("editor_save_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = stringResource(R.string.action_save))
                    }
                    IconButton(
                        onClick = onOpenSubtitles,
                        modifier = Modifier.testTag("editor_subtitles_mgr_btn")
                    ) {
                        Icon(Icons.Default.Subtitles, contentDescription = stringResource(R.string.nav_subtitles))
                    }
                    IconButton(
                        onClick = onOpenOverlays,
                        modifier = Modifier.testTag("editor_overlays_mgr_btn")
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = stringResource(R.string.nav_overlays))
                    }
                    Button(
                        onClick = {
                            viewModel.saveNow()
                            onOpenExport()
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("editor_export_btn")
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.nav_export))
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading || project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val isLandscape = maxWidth > maxHeight && maxWidth >= 680.dp
            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                    ) {
                        PreviewViewport(
                            project = project,
                            state = state,
                            exoPlayer = exoPlayer,
                            compositor = compositor,
                            onRelink = { relinkLauncher.launch(arrayOf("video/*")) },
                            onBeginDrag = viewModel::recordUndoCheckpoint,
                            onDragPosition = { dxNorm, dyNorm ->
                                applyPreviewDrag(state, viewModel, dxNorm, dyNorm)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                        )
                        TransportToolbar(
                            project = project,
                            state = state,
                            onTogglePlay = { viewModel.setPlaying(!state.isPlaying) },
                            onSeekDelta = { delta -> seekToMs(state.playheadMs + delta) },
                            onToggleMute = viewModel::toggleMute,
                            onSpeedSelected = viewModel::setPlaybackSpeed,
                            onToggleSafeGuides = viewModel::toggleSafeGuides,
                            onToggleSnap = viewModel::toggleSnap,
                            onZoomDelta = { d -> viewModel.setZoomLevel(project.trackStates.zoomLevel + d) },
                            onAddSubtitle = { viewModel.addSubtitleAtPlayhead() },
                            onAddTextOverlay = { viewModel.addTextOverlay() },
                            onAddImageOverlay = {
                                logoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onOpenSyncShift = { showSyncDialog = true },
                        )
                        MultiTrackTimeline(
                            project = project,
                            playheadMs = state.playheadMs,
                            selectedSubtitleIds = state.selectedSubtitleIds,
                            selectedTextOverlayId = state.selectedTextOverlayId,
                            selectedImageOverlayId = state.selectedImageOverlayId,
                            onSeekMs = seekToMs,
                            onSelectSubtitle = viewModel::selectSubtitle,
                            onSelectTextOverlay = viewModel::selectTextOverlay,
                            onSelectImageOverlay = viewModel::selectImageOverlay,
                            onBeginTimingDrag = viewModel::recordUndoCheckpoint,
                            onSubtitleTimingChanged = { id, s, e -> viewModel.updateSubtitleTiming(id, s, e, recordHistory = false) },
                            onTextOverlayTimingChanged = { id, s, e ->
                                viewModel.updateTextOverlay(id, recordHistory = false) { it.copy(startMs = s, endMs = e) }
                            },
                            onImageOverlayTimingChanged = { id, s, e ->
                                viewModel.updateImageOverlay(id, recordHistory = false) { it.copy(startMs = s, endMs = e) }
                            },
                            onToggleSubtitlesLock = viewModel::toggleSubtitlesLock,
                            onToggleSubtitlesHide = viewModel::toggleSubtitlesVisibility,
                            onToggleTextLock = viewModel::toggleTextOverlaysLock,
                            onToggleTextHide = viewModel::toggleTextOverlaysVisibility,
                            onToggleImageLock = viewModel::toggleImageOverlaysLock,
                            onToggleImageHide = viewModel::toggleImageOverlaysVisibility,
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                    ) {
                        InspectorPanel(
                            project = project,
                            state = state,
                            fonts = fonts,
                            recentColors = preferences.recentColorsArgb,
                            viewModel = viewModel,
                            onSeekMs = seekToMs,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    PreviewViewport(
                        project = project,
                        state = state,
                        exoPlayer = exoPlayer,
                        compositor = compositor,
                        onRelink = { relinkLauncher.launch(arrayOf("video/*")) },
                        onBeginDrag = viewModel::recordUndoCheckpoint,
                        onDragPosition = { dxNorm, dyNorm ->
                            applyPreviewDrag(state, viewModel, dxNorm, dyNorm)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                            .padding(horizontal = 8.dp)
                    )
                    TransportToolbar(
                        project = project,
                        state = state,
                        onTogglePlay = { viewModel.setPlaying(!state.isPlaying) },
                        onSeekDelta = { delta -> seekToMs(state.playheadMs + delta) },
                        onToggleMute = viewModel::toggleMute,
                        onSpeedSelected = viewModel::setPlaybackSpeed,
                        onToggleSafeGuides = viewModel::toggleSafeGuides,
                        onToggleSnap = viewModel::toggleSnap,
                        onZoomDelta = { d -> viewModel.setZoomLevel(project.trackStates.zoomLevel + d) },
                        onAddSubtitle = { viewModel.addSubtitleAtPlayhead() },
                        onAddTextOverlay = { viewModel.addTextOverlay() },
                        onAddImageOverlay = {
                            logoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onOpenSyncShift = { showSyncDialog = true },
                    )
                    MultiTrackTimeline(
                        project = project,
                        playheadMs = state.playheadMs,
                        selectedSubtitleIds = state.selectedSubtitleIds,
                        selectedTextOverlayId = state.selectedTextOverlayId,
                        selectedImageOverlayId = state.selectedImageOverlayId,
                        onSeekMs = seekToMs,
                        onSelectSubtitle = viewModel::selectSubtitle,
                        onSelectTextOverlay = viewModel::selectTextOverlay,
                        onSelectImageOverlay = viewModel::selectImageOverlay,
                        onBeginTimingDrag = viewModel::recordUndoCheckpoint,
                        onSubtitleTimingChanged = { id, s, e -> viewModel.updateSubtitleTiming(id, s, e, recordHistory = false) },
                        onTextOverlayTimingChanged = { id, s, e ->
                            viewModel.updateTextOverlay(id, recordHistory = false) { it.copy(startMs = s, endMs = e) }
                        },
                        onImageOverlayTimingChanged = { id, s, e ->
                            viewModel.updateImageOverlay(id, recordHistory = false) { it.copy(startMs = s, endMs = e) }
                        },
                        onToggleSubtitlesLock = viewModel::toggleSubtitlesLock,
                        onToggleSubtitlesHide = viewModel::toggleSubtitlesVisibility,
                        onToggleTextLock = viewModel::toggleTextOverlaysLock,
                        onToggleTextHide = viewModel::toggleTextOverlaysVisibility,
                        onToggleImageLock = viewModel::toggleImageOverlaysLock,
                        onToggleImageHide = viewModel::toggleImageOverlaysVisibility,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        InspectorPanel(
                            project = project,
                            state = state,
                            fonts = fonts,
                            recentColors = preferences.recentColorsArgb,
                            viewModel = viewModel,
                            onSeekMs = seekToMs,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }
            }
        }
    }

    state.recoveryCandidate?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissRecoverySnapshot,
            title = { Text("Recover Unsaved Backup?") },
            text = { Text("A newer recovery backup was found for this project. Restore it?") },
            confirmButton = {
                Button(onClick = viewModel::acceptRecoverySnapshot) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRecoverySnapshot) { Text("Discard") }
            }
        )
    }

    if (showSyncDialog) {
        var shiftMsText by remember { mutableStateOf("500") }
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text(stringResource(R.string.editor_sync_shift)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Shift all subtitles forward (+) or backward (-) in milliseconds.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = shiftMsText,
                        onValueChange = { shiftMsText = it },
                        label = { Text("Shift (ms), e.g. 500 or -250") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.bulkShiftSubtitles(-250L) }) { Text("-250ms") }
                        OutlinedButton(onClick = { viewModel.bulkShiftSubtitles(250L) }) { Text("+250ms") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    shiftMsText.toLongOrNull()?.let { viewModel.bulkShiftSubtitles(it) }
                    showSyncDialog = false
                }) { Text(stringResource(R.string.action_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showSyncDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

private fun applyPreviewDrag(
    state: EditorUiState,
    viewModel: EditorViewModel,
    dxNorm: Float,
    dyNorm: Float,
) {
    when {
        state.selectedImageOverlay != null -> {
            val item = state.selectedImageOverlay!!
            viewModel.updateImageOverlay(item.id, recordHistory = false) {
                it.copy(
                    centerXNorm = (it.centerXNorm + dxNorm).coerceIn(0.05f, 0.95f),
                    centerYNorm = (it.centerYNorm + dyNorm).coerceIn(0.05f, 0.95f),
                )
            }
        }
        state.selectedTextOverlay != null -> {
            val item = state.selectedTextOverlay!!
            viewModel.updateTextOverlay(item.id, recordHistory = false) {
                it.copy(
                    style = it.style.copy(
                        horizontalPosNorm = (it.style.horizontalPosNorm + dxNorm).coerceIn(0.05f, 0.95f),
                        verticalPosNorm = (it.style.verticalPosNorm + dyNorm).coerceIn(0.05f, 0.95f),
                    )
                )
            }
        }
        state.primarySelectedSubtitle != null -> {
            val sub = state.primarySelectedSubtitle!!
            viewModel.updateSelectedSubtitleStyleOverride { s ->
                s.copy(
                    horizontalPosNorm = (s.horizontalPosNorm + dxNorm).coerceIn(0.08f, 0.92f),
                    verticalPosNorm = (s.verticalPosNorm + dyNorm).coerceIn(0.08f, 0.94f),
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PreviewViewport(
    project: ProjectDocument,
    state: EditorUiState,
    exoPlayer: ExoPlayer?,
    compositor: BurnInCompositor,
    onRelink: () -> Unit,
    onBeginDrag: () -> Unit,
    onDragPosition: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val aspect = project.sourceVideo.displayAspectRatio.coerceIn(0.4f, 2.5f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (!state.sourceAccessible || exoPlayer == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    stringResource(R.string.project_relink_needed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
                Button(onClick = onRelink) {
                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.project_relink_action))
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(aspect, matchHeightConstraintsFirst = true)
            ) {
                PlayerSurface(
                    player = exoPlayer,
                    surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(state.activeSelectionType) {
                            detectDragGestures(
                                onDragStart = { onBeginDrag() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (size.width > 0 && size.height > 0) {
                                        onDragPosition(dragAmount.x / size.width, dragAmount.y / size.height)
                                    }
                                }
                            )
                        }
                ) {
                    compositor.renderFrameOverlays(
                        canvas = drawContext.canvas.nativeCanvas,
                        width = size.width.roundToInt(),
                        height = size.height.roundToInt(),
                        project = project,
                        timeMs = state.playheadMs,
                        includeSafeAreaGuides = project.trackStates.safeGuidesVisible,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportToolbar(
    project: ProjectDocument,
    state: EditorUiState,
    onTogglePlay: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onToggleSafeGuides: () -> Unit,
    onToggleSnap: () -> Unit,
    onZoomDelta: (Float) -> Unit,
    onAddSubtitle: () -> Unit,
    onAddTextOverlay: () -> Unit,
    onAddImageOverlay: () -> Unit,
    onOpenSyncShift: () -> Unit,
) {
    var speedMenuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "${TimecodeFormatter.formatMillis(state.playheadMs)} / ${TimecodeFormatter.formatMillis(project.sourceVideo.durationMs, false)}",
                style = MaterialTheme.typography.labelMedium,
                color = AmberBurn,
                modifier = Modifier.testTag("editor_timecode_label")
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onSeekDelta(-500L) }) {
                    Icon(Icons.Default.FastRewind, contentDescription = "-500ms")
                }
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.testTag("editor_play_pause_btn")
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (state.isPlaying) R.string.editor_pause else R.string.editor_play),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { onSeekDelta(500L) }) {
                    Icon(Icons.Default.FastForward, contentDescription = "+500ms")
                }
                IconButton(onClick = onToggleMute) {
                    Icon(
                        if (state.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(if (state.isMuted) R.string.editor_unmute else R.string.editor_mute)
                    )
                }
                Box {
                    TextButton(onClick = { speedMenuOpen = true }) {
                        Text("${state.playbackSpeed}x", style = MaterialTheme.typography.labelMedium)
                    }
                    DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                        listOf(0.5f, 0.75f, 1.0f, 1.5f).forEach { spd ->
                            DropdownMenuItem(
                                text = { Text("${spd}x") },
                                onClick = {
                                    onSpeedSelected(spd)
                                    speedMenuOpen = false
                                }
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = false,
                onClick = onAddSubtitle,
                label = { Text(stringResource(R.string.editor_add_subtitle)) },
                leadingIcon = { Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("quick_add_subtitle_btn")
            )
            FilterChip(
                selected = false,
                onClick = onAddTextOverlay,
                label = { Text(stringResource(R.string.editor_add_text_overlay)) },
                leadingIcon = { Icon(Icons.Default.TextFields, null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("quick_add_text_btn")
            )
            FilterChip(
                selected = false,
                onClick = onAddImageOverlay,
                label = { Text(stringResource(R.string.editor_add_image_overlay)) },
                leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("quick_add_logo_btn")
            )
            FilterChip(
                selected = false,
                onClick = onOpenSyncShift,
                label = { Text(stringResource(R.string.editor_sync_shift)) },
                leadingIcon = { Icon(Icons.Default.Sync, null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = project.trackStates.safeGuidesVisible,
                onClick = onToggleSafeGuides,
                label = { Text(stringResource(R.string.editor_safe_guides)) },
                leadingIcon = { Icon(Icons.Default.BorderOuter, null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = project.trackStates.snapEnabled,
                onClick = onToggleSnap,
                label = { Text(stringResource(R.string.editor_snap_toggle)) },
                leadingIcon = { Icon(Icons.Default.Straighten, null, modifier = Modifier.size(16.dp)) }
            )
            IconButton(onClick = { onZoomDelta(-0.4f) }) {
                Icon(Icons.Default.ZoomOut, contentDescription = stringResource(R.string.editor_zoom_out))
            }
            IconButton(onClick = { onZoomDelta(0.4f) }) {
                Icon(Icons.Default.ZoomIn, contentDescription = stringResource(R.string.editor_zoom_in))
            }
        }
    }
}

@Composable
private fun InspectorPanel(
    project: ProjectDocument,
    state: EditorUiState,
    fonts: List<StudioFont>,
    recentColors: List<Long>,
    viewModel: EditorViewModel,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Toggle between Selected Override and Global Default Style
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = state.editingGlobalStyle || state.activeSelectionType == SelectionType.NONE,
                onClick = { viewModel.setEditingGlobalStyle(true) },
                label = { Text(stringResource(R.string.editor_global_style)) },
                leadingIcon = { Icon(Icons.Default.Tune, null, modifier = Modifier.size(16.dp)) }
            )
            if (state.primarySelectedSubtitle != null) {
                FilterChip(
                    selected = !state.editingGlobalStyle,
                    onClick = { viewModel.setEditingGlobalStyle(false) },
                    label = { Text(stringResource(R.string.editor_entry_override)) }
                )
            }
        }

        when {
            state.editingGlobalStyle || state.activeSelectionType == SelectionType.NONE -> {
                Text(
                    stringResource(R.string.editor_global_style),
                    style = MaterialTheme.typography.titleSmall
                )
                if (state.activeSelectionType == SelectionType.NONE) {
                    Text(
                        stringResource(R.string.editor_no_selection),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StyleControlsPanel(
                    style = project.globalSubtitleStyle,
                    fonts = fonts,
                    recentColors = recentColors,
                    canPasteStyle = state.copiedStyle != null,
                    showResetToGlobal = false,
                    onStyleChange = viewModel::updateGlobalSubtitleStyle,
                    onCopyStyle = viewModel::copyActiveStyle,
                    onPasteStyle = viewModel::pasteStyle,
                    onResetToGlobal = {},
                    onSavePreset = { name -> viewModel.saveStyleAsPreset(name, project.globalSubtitleStyle) },
                    onColorUsed = viewModel::pushRecentColor,
                )
            }

            state.primarySelectedSubtitle != null -> {
                val entry = state.primarySelectedSubtitle!!
                var textDraft by remember(entry.id, entry.text) { mutableStateOf(entry.text) }
                var startText by remember(entry.id, entry.startMs) { mutableStateOf(TimecodeFormatter.formatMillis(entry.startMs)) }
                var endText by remember(entry.id, entry.endMs) { mutableStateOf(TimecodeFormatter.formatMillis(entry.endMs)) }

                OutlinedTextField(
                    value = textDraft,
                    onValueChange = {
                        textDraft = it
                        viewModel.updateSubtitleText(entry.id, it)
                    },
                    label = { Text(stringResource(R.string.subtitles_text_label)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inspector_subtitle_text_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = {
                            startText = it
                            TimecodeFormatter.parseTimecode(it)?.let { s ->
                                viewModel.updateSubtitleTiming(entry.id, s, entry.endMs)
                                onSeekMs(s)
                            }
                        },
                        label = { Text(stringResource(R.string.subtitles_start_time)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = {
                            endText = it
                            TimecodeFormatter.parseTimecode(it)?.let { e ->
                                viewModel.updateSubtitleTiming(entry.id, entry.startMs, e)
                            }
                        },
                        label = { Text(stringResource(R.string.subtitles_end_time)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Subtitle item action row
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { viewModel.splitSubtitle(entry.id) }) {
                        Icon(Icons.AutoMirrored.Filled.CallSplit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.editor_split_subtitle))
                    }
                    OutlinedButton(onClick = { viewModel.mergeSubtitleWithNext(entry.id) }) {
                        Icon(Icons.Default.MergeType, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.editor_merge_next))
                    }
                    OutlinedButton(onClick = { viewModel.duplicateSubtitle(entry.id) }) {
                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_duplicate))
                    }
                    OutlinedButton(onClick = viewModel::deleteSelectedSubtitles) {
                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_delete))
                    }
                }

                val activeStyle = entry.styleOverride ?: project.globalSubtitleStyle
                StyleControlsPanel(
                    style = activeStyle,
                    fonts = fonts,
                    recentColors = recentColors,
                    canPasteStyle = state.copiedStyle != null,
                    showResetToGlobal = entry.styleOverride != null,
                    onStyleChange = viewModel::updateSelectedSubtitleStyleOverride,
                    onCopyStyle = viewModel::copyActiveStyle,
                    onPasteStyle = viewModel::pasteStyle,
                    onResetToGlobal = viewModel::resetSelectedSubtitleToGlobal,
                    onSavePreset = { name -> viewModel.saveStyleAsPreset(name, activeStyle) },
                    onColorUsed = viewModel::pushRecentColor,
                )
            }

            state.selectedTextOverlay != null -> {
                val item = state.selectedTextOverlay!!
                var draft by remember(item.id, item.text) { mutableStateOf(item.text) }
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        viewModel.updateTextOverlay(item.id) { o -> o.copy(text = it) }
                    },
                    label = { Text("Watermark Text") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.overlays_full_video))
                    Switch(
                        checked = item.entireVideo,
                        onCheckedChange = { full ->
                            viewModel.updateTextOverlay(item.id) { it.copy(entireVideo = full) }
                        }
                    )
                }
                LabeledSlider("Rotation", item.rotationDegrees, -180f..180f, "${item.rotationDegrees.roundToInt()}°") { deg ->
                    viewModel.updateTextOverlay(item.id, recordHistory = false) { it.copy(rotationDegrees = deg) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.duplicateTextOverlay(item.id) }) {
                        Text(stringResource(R.string.action_duplicate))
                    }
                    OutlinedButton(onClick = { viewModel.saveTextOverlayToLibrary(item) }) {
                        Text(stringResource(R.string.overlays_save_to_library))
                    }
                    OutlinedButton(onClick = { viewModel.deleteTextOverlay(item.id) }) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
                StyleControlsPanel(
                    style = item.style,
                    fonts = fonts,
                    recentColors = recentColors,
                    canPasteStyle = state.copiedStyle != null,
                    showResetToGlobal = false,
                    onStyleChange = { transform ->
                        viewModel.updateTextOverlay(item.id) { o -> o.copy(style = transform(o.style)) }
                    },
                    onCopyStyle = viewModel::copyActiveStyle,
                    onPasteStyle = viewModel::pasteStyle,
                    onResetToGlobal = {},
                    onSavePreset = { name -> viewModel.saveStyleAsPreset(name, item.style) },
                    onColorUsed = viewModel::pushRecentColor,
                )
            }

            state.selectedImageOverlay != null -> {
                val item = state.selectedImageOverlay!!
                Text(item.name, style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.overlays_full_video))
                    Switch(
                        checked = item.entireVideo,
                        onCheckedChange = { full ->
                            viewModel.updateImageOverlay(item.id) { it.copy(entireVideo = full) }
                        }
                    )
                }
                LabeledSlider("Size", item.widthNorm, 0.04f..0.75f, "${(item.widthNorm * 100).roundToInt()}%") { w ->
                    viewModel.updateImageOverlay(item.id, recordHistory = false) { it.copy(widthNorm = w) }
                }
                LabeledSlider("Opacity", item.opacity, 0.05f..1.0f, "${(item.opacity * 100).roundToInt()}%") { op ->
                    viewModel.updateImageOverlay(item.id, recordHistory = false) { it.copy(opacity = op) }
                }
                LabeledSlider("Rotation", item.rotationDegrees, -180f..180f, "${item.rotationDegrees.roundToInt()}°") { deg ->
                    viewModel.updateImageOverlay(item.id, recordHistory = false) { it.copy(rotationDegrees = deg) }
                }
                LabeledSlider("Pos X", item.centerXNorm, 0.05f..0.95f, "${(item.centerXNorm * 100).roundToInt()}%") { x ->
                    viewModel.updateImageOverlay(item.id, recordHistory = false) { it.copy(centerXNorm = x) }
                }
                LabeledSlider("Pos Y", item.centerYNorm, 0.05f..0.95f, "${(item.centerYNorm * 100).roundToInt()}%") { y ->
                    viewModel.updateImageOverlay(item.id, recordHistory = false) { it.copy(centerYNorm = y) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.duplicateImageOverlay(item.id) }) {
                        Text(stringResource(R.string.action_duplicate))
                    }
                    OutlinedButton(onClick = { viewModel.saveImageOverlayToLibrary(item) }) {
                        Text(stringResource(R.string.overlays_save_to_library))
                    }
                    OutlinedButton(onClick = { viewModel.deleteImageOverlay(item.id) }) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        }
    }
}
