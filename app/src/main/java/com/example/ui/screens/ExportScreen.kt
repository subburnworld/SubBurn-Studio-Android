package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ExportHistoryEntity
import com.example.data.local.ProjectRepository
import com.example.editor.EditorViewModel
import com.example.export.BitrateEstimator
import com.example.export.ExportCoordinator
import com.example.export.ExportRunState
import com.example.media.VideoInspector
import com.example.model.ExportMode
import com.example.model.ExportSettings
import com.example.model.FrameRateOption
import com.example.model.QualityPreset
import com.example.model.ResolutionPreset
import com.example.model.TimecodeFormatter
import com.example.model.VideoCodecOption
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    viewModel: EditorViewModel?,
    projectRepository: ProjectRepository,
    exportCoordinator: ExportCoordinator,
    videoInspector: VideoInspector,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportState by exportCoordinator.state.collectAsStateWithLifecycle()
    val history by projectRepository.allExportHistory.collectAsStateWithLifecycle(initialValue = emptyList())

    val editorState = viewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val project = editorState?.project

    var settings by remember(project?.id, project?.exportSettings) {
        mutableStateOf(project?.exportSettings ?: ExportSettings())
    }
    var customFileName by remember(project?.id) {
        mutableStateOf(
            project?.exportSettings?.customFileName?.ifBlank {
                "${project.title.replace(' ', '_')}_subburn"
            } ?: "subburn_export"
        )
    }
    var customDestUri by remember { mutableStateOf<Uri?>(null) }
    var customBitrateDraft by remember(settings.customVideoBitrateKbps) {
        mutableStateOf(settings.customVideoBitrateKbps?.toString() ?: "")
    }
    var audioBitrateDraft by remember(settings.audioBitrateKbps) {
        mutableStateOf(settings.audioBitrateKbps.toString())
    }

    val hevcSupported = remember { videoInspector.isEncoderSupported("video/hevc") }
    val freeStorageBytes = remember { videoInspector.getAvailableStorageBytes() }

    val customDestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) customDestUri = uri
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Proceed with export even if notification permission was denied; FGS still executes
        if (project != null) {
            val plan = BitrateEstimator.buildExportPlan(project.sourceVideo, settings, hevcSupported)
            exportCoordinator.startBackgroundExport(project, plan, customFileName, customDestUri)
        }
    }

    val plan = remember(project, settings, hevcSupported) {
        project?.let { BitrateEstimator.buildExportPlan(it.sourceVideo, settings, hevcSupported) }
    }

    val launchExport: (ExportSettings) -> Unit = { chosenSettings ->
        if (project != null) {
            viewModel?.updateExportSettings(chosenSettings)
            val finalPlan = BitrateEstimator.buildExportPlan(project.sourceVideo, chosenSettings, hevcSupported)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                exportCoordinator.startBackgroundExport(project, finalPlan, customFileName, customDestUri)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = { Text(stringResource(R.string.nav_export)) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Background Export Card
            when (val run = exportState) {
                is ExportRunState.Running -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Exporting: ${run.projectTitle}", style = MaterialTheme.typography.titleMedium)
                                Text(run.statusText, style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(
                                    progress = { (run.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${run.progressPercent}%", style = MaterialTheme.typography.labelLarge)
                                    OutlinedButton(onClick = exportCoordinator::cancelExport) {
                                        Icon(Icons.Default.Cancel, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.export_cancel_button))
                                    }
                                }
                            }
                        }
                    }
                }
                is ExportRunState.Completed -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.export_status_completed), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${run.result.outputFileName} • ${TimecodeFormatter.formatBytes(run.result.fileSizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
                is ExportRunState.Failed -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Error, null, tint = MaterialTheme.colorScheme.error)
                                Text(run.errorMessage, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                else -> {}
            }

            // Export Configuration (when opened from an active project)
            if (project != null && plan != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Source: ${project.sourceVideo.displayName}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${project.sourceVideo.displayWidth}×${project.sourceVideo.displayHeight} • " +
                                    "${project.sourceVideo.frameRate.toInt()} FPS • " +
                                    "${TimecodeFormatter.formatBytes(project.sourceVideo.fileSizeBytes)} • " +
                                    "${project.sourceVideo.videoCodec}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = {
                                    val quick = settings.copy(mode = ExportMode.ORIGINAL_LIKE)
                                    settings = quick
                                    launchExport(quick)
                                },
                                enabled = exportState !is ExportRunState.Running,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quick_export_button")
                            ) {
                                Icon(Icons.Default.RocketLaunch, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.export_quick_button))
                            }

                            Text("Export Mode", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportMode.entries.forEach { mode ->
                                    val label = when (mode) {
                                        ExportMode.ORIGINAL_LIKE -> stringResource(R.string.export_mode_original)
                                        ExportMode.SIZE_CONSCIOUS -> stringResource(R.string.export_mode_compact)
                                        ExportMode.ADVANCED -> stringResource(R.string.export_mode_advanced)
                                    }
                                    FilterChip(
                                        selected = settings.mode == mode,
                                        onClick = { settings = settings.copy(mode = mode) },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            Text(
                                when (settings.mode) {
                                    ExportMode.ORIGINAL_LIKE -> stringResource(R.string.export_mode_original_desc)
                                    ExportMode.SIZE_CONSCIOUS -> stringResource(R.string.export_mode_compact_desc)
                                    ExportMode.ADVANCED -> stringResource(R.string.export_mode_advanced_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (settings.mode == ExportMode.ADVANCED) {
                                Text(stringResource(R.string.export_resolution), style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ResolutionPreset.entries.forEach { res ->
                                        FilterChip(
                                            selected = settings.resolutionPreset == res,
                                            onClick = { settings = settings.copy(resolutionPreset = res) },
                                            label = { Text(res.label) }
                                        )
                                    }
                                }

                                Text(stringResource(R.string.export_codec), style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VideoCodecOption.entries.forEach { codec ->
                                        val enabled = codec != VideoCodecOption.H265 || hevcSupported
                                        FilterChip(
                                            selected = settings.codec == codec,
                                            enabled = enabled,
                                            onClick = { settings = settings.copy(codec = codec) },
                                            label = { Text(codec.label) }
                                        )
                                    }
                                }

                                Text(stringResource(R.string.export_fps), style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FrameRateOption.entries.forEach { fps ->
                                        FilterChip(
                                            selected = settings.frameRateOption == fps,
                                            onClick = { settings = settings.copy(frameRateOption = fps) },
                                            label = { Text(fps.label) }
                                        )
                                    }
                                }

                                Text(stringResource(R.string.export_quality), style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    QualityPreset.entries.forEach { q ->
                                        FilterChip(
                                            selected = settings.qualityPreset == q,
                                            onClick = { settings = settings.copy(qualityPreset = q) },
                                            label = { Text(q.label) }
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = customBitrateDraft,
                                        onValueChange = { v ->
                                            customBitrateDraft = v
                                            settings = settings.copy(customVideoBitrateKbps = v.toIntOrNull())
                                        },
                                        label = { Text(stringResource(R.string.export_bitrate_kbps)) },
                                        placeholder = { Text("${plan.targetVideoBitrateBps / 1000}") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = audioBitrateDraft,
                                        onValueChange = { v ->
                                            audioBitrateDraft = v
                                            v.toIntOrNull()?.let { kbps ->
                                                settings = settings.copy(audioBitrateKbps = kbps.coerceIn(64, 320))
                                            }
                                        },
                                        label = { Text("Audio kbps") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.7f)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(stringResource(R.string.export_include_audio))
                                    Switch(
                                        checked = settings.includeAudio,
                                        onCheckedChange = { settings = settings.copy(includeAudio = it) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = customFileName,
                                onValueChange = { customFileName = it },
                                label = { Text(stringResource(R.string.export_filename)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (customDestUri == null) "Save to Movies/SubBurn Studio"
                                    else "Save to custom destination",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedButton(onClick = { customDestLauncher.launch("$customFileName.mp4") }) {
                                    Icon(Icons.Default.Folder, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Choose Folder")
                                }
                            }

                            // Estimated Output Size & Warnings
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        stringResource(
                                            R.string.export_estimated_size,
                                            TimecodeFormatter.formatBytes(plan.estimatedOutputBytes)
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Target: ${plan.targetWidth}×${plan.targetHeight} • ${plan.targetFps.toInt()} FPS • " +
                                            "${plan.targetVideoBitrateBps / 1000} kbps • Free storage: ${TimecodeFormatter.formatBytes(freeStorageBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (plan.sizeWarning != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.tertiary)
                                        Text(plan.sizeWarning, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }

                            val insufficientStorage = plan.estimatedOutputBytes > freeStorageBytes - 20_000_000L
                            if (insufficientStorage) {
                                Text(
                                    stringResource(R.string.error_insufficient_storage),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Button(
                                onClick = { launchExport(settings) },
                                enabled = exportState !is ExportRunState.Running && !insufficientStorage,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("start_export_button")
                            ) {
                                Text(stringResource(R.string.export_start_button))
                            }
                        }
                    }
                }
            }

            // Export History
            item {
                Text(stringResource(R.string.home_export_history), style = MaterialTheme.typography.titleMedium)
            }

            if (history.isEmpty()) {
                item {
                    Text(
                        "No exported videos yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(history, key = { it.id }) { item ->
                    ExportHistoryCard(
                        entry = item,
                        onOpen = {
                            if (item.outputUriString.isNotBlank()) {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(item.outputUriString), "video/mp4")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onShare = {
                            if (item.outputUriString.isNotBlank()) {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, Uri.parse(item.outputUriString))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(share, "Share Exported Video")) }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                // Only deletes the exported output if user deletes it, NEVER touches original source video!
                                if (item.outputUriString.isNotBlank()) {
                                    runCatching { context.contentResolver.delete(Uri.parse(item.outputUriString), null, null) }
                                }
                                projectRepository.deleteExportHistoryEntry(item.id)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportHistoryCard(
    entry: ExportHistoryEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateLabel = remember(entry.createdAtMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.createdAtMs))
    }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(entry.outputFileName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    entry.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (entry.status) {
                        "COMPLETED" -> MaterialTheme.colorScheme.primary
                        "FAILED" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Text(
                "${entry.width}×${entry.height} • ${entry.codecLabel} • ${TimecodeFormatter.formatBytes(entry.fileSizeBytes)} • ${TimecodeFormatter.formatMillis(entry.durationMs, false)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${entry.outputLocationLabel} • $dateLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (entry.errorMessage != null) {
                Text(entry.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entry.status == "COMPLETED" && entry.outputUriString.isNotBlank()) {
                    OutlinedButton(onClick = onOpen) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_open))
                    }
                    OutlinedButton(onClick = onShare) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_share))
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
        }
    }
}
