package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.editor.EditorViewModel
import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TimecodeFormatter
import com.example.subtitle.CsvColumnMapping
import com.example.subtitle.SubtitleFormat
import com.example.subtitle.SubtitleImportResult
import com.example.subtitle.SubtitleParser
import com.example.subtitle.SubtitleValidator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleManagerScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val project = state.project

    var searchQuery by remember { mutableStateOf("") }
    var replaceWith by remember { mutableStateOf("") }
    var showSearchReplace by remember { mutableStateOf(false) }

    // Import Preview state
    var pendingRawContent by remember { mutableStateOf<String?>(null) }
    var pendingFileName by remember { mutableStateOf<String?>(null) }
    var pendingFormat by remember { mutableStateOf(SubtitleFormat.SRT) }
    var txtAutoDistribute by remember { mutableStateOf(false) }
    var txtDurationSec by remember { mutableStateOf("60") }
    var csvMapping by remember { mutableStateOf(CsvColumnMapping()) }
    var replaceExistingOnImport by remember { mutableStateOf(true) }
    var importError by remember { mutableStateOf<String?>(null) }

    val subtitleImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } ?: uri.lastPathSegment
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read file")
                val fmt = SubtitleParser.detectFormat(name, text)
                pendingFileName = name
                pendingRawContent = text
                pendingFormat = fmt
                txtDurationSec = ((project?.sourceVideo?.durationMs ?: 60_000L) / 1000L).coerceAtLeast(5L).toString()
            }.onFailure { err ->
                importError = err.localizedMessage ?: "Failed to read subtitle file."
            }
        }
    }

    val srtExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri: Uri? ->
        if (uri != null && project != null) {
            runCatching {
                val srtText = SubtitleParser.exportToSrt(project.subtitles)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(srtText) }
            }
        }
    }

    val previewImportResult: SubtitleImportResult? = remember(
        pendingRawContent,
        pendingFormat,
        txtAutoDistribute,
        txtDurationSec,
        csvMapping
    ) {
        val raw = pendingRawContent ?: return@remember null
        SubtitleParser.parse(
            content = raw,
            format = pendingFormat,
            baseStyle = project?.globalSubtitleStyle ?: SubtitleStyle(),
            txtDurationMs = (txtDurationSec.toLongOrNull() ?: 60L) * 1000L,
            txtAutoDistribute = txtAutoDistribute,
            csvMapping = csvMapping,
        )
    }

    val issues = remember(project?.subtitles) {
        SubtitleValidator.validate(project?.subtitles ?: emptyList())
    }

    val filteredEntries = remember(project?.subtitles, searchQuery) {
        val all = project?.subtitles?.sortedBy { it.startMs } ?: emptyList()
        if (searchQuery.isBlank()) all
        else all.filter { it.text.contains(searchQuery, ignoreCase = true) }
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
                title = { Text(stringResource(R.string.nav_subtitles)) },
                actions = {
                    IconButton(onClick = { showSearchReplace = !showSearchReplace }) {
                        Icon(Icons.Default.FindReplace, contentDescription = "Search & Replace")
                    }
                    IconButton(onClick = viewModel::selectAllSubtitles) {
                        Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                    }
                    IconButton(
                        onClick = { srtExporter.launch("${project?.title ?: "subtitles"}.srt") },
                        modifier = Modifier.testTag("export_srt_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = stringResource(R.string.subtitles_export_srt))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { subtitleImporter.launch(arrayOf("text/*", "application/x-subrip", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_subtitle_file_btn")
                ) {
                    Icon(Icons.Default.FileOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.subtitles_import_file))
                }
                OutlinedButton(
                    onClick = { viewModel.addSubtitleAtPlayhead() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mgr_add_subtitle_btn")
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.editor_add_subtitle))
                }
            }

            // Bulk Action Bar when multi-selected
            if (state.selectedSubtitleIds.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${state.selectedSubtitleIds.size} selected", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { viewModel.bulkShiftSubtitles(-250L, selectedOnly = true) }) { Text("-250ms") }
                            TextButton(onClick = { viewModel.bulkShiftSubtitles(250L, selectedOnly = true) }) { Text("+250ms") }
                            TextButton(onClick = viewModel::deleteSelectedSubtitles) { Text(stringResource(R.string.action_delete)) }
                            TextButton(onClick = viewModel::clearSelection) { Text(stringResource(R.string.action_clear_selection)) }
                        }
                    }
                }
            }

            // Search & Replace Panel
            if (showSearchReplace) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text(stringResource(R.string.subtitles_search_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = replaceWith,
                                onValueChange = { replaceWith = it },
                                label = { Text(stringResource(R.string.subtitles_replace_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    viewModel.replaceSubtitleText(searchQuery, replaceWith, selectedOnly = false)
                                },
                                enabled = searchQuery.isNotEmpty()
                            ) {
                                Text(stringResource(R.string.subtitles_replace_all))
                            }
                        }
                    }
                }
            }

            // Validation Summary Banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (issues.isEmpty()) MaterialTheme.colorScheme.surfaceContainer
                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (issues.isEmpty()) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (issues.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Text(
                            if (issues.isEmpty()) stringResource(R.string.subtitles_validation_ok, project?.subtitles?.size ?: 0)
                            else issues.first().message,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (issues.any { it.type == com.example.subtitle.ValidationIssueType.OVERLAPPING_ENTRY }) {
                        TextButton(onClick = viewModel::resolveSubtitleOverlaps) {
                            Icon(Icons.Default.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Fix Overlaps")
                        }
                    }
                }
            }

            // Subtitle List
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(filteredEntries, key = { _, item -> item.id }) { idx, entry ->
                    SubtitleEntryCard(
                        index = idx + 1,
                        entry = entry,
                        selected = entry.id in state.selectedSubtitleIds,
                        hasIssue = issues.any { it.entryId == entry.id },
                        onToggleSelect = { viewModel.selectSubtitle(entry.id, multiSelect = true) },
                        onTextChange = { viewModel.updateSubtitleText(entry.id, it) },
                        onTimingChange = { s, e -> viewModel.updateSubtitleTiming(entry.id, s, e) },
                        onDelete = {
                            viewModel.selectSubtitle(entry.id, multiSelect = false)
                            viewModel.deleteSelectedSubtitles()
                        },
                    )
                }
            }
        }
    }

    // Import Preview Dialog
    if (previewImportResult != null) {
        AlertDialog(
            onDismissRequest = { pendingRawContent = null },
            title = { Text("${stringResource(R.string.subtitles_import_preview_title)} (${previewImportResult.format.name})") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "File: ${pendingFileName ?: "subtitle"} • ${previewImportResult.entries.size} entries detected",
                        style = MaterialTheme.typography.labelLarge
                    )

                    if (previewImportResult.format == SubtitleFormat.TXT) {
                        Text(
                            stringResource(R.string.subtitles_txt_timing_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Approximate even distribution", style = MaterialTheme.typography.bodySmall)
                            Switch(checked = txtAutoDistribute, onCheckedChange = { txtAutoDistribute = it })
                        }
                        if (txtAutoDistribute) {
                            OutlinedTextField(
                                value = txtDurationSec,
                                onValueChange = { txtDurationSec = it },
                                label = { Text(stringResource(R.string.subtitles_txt_total_duration_sec)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (previewImportResult.format == SubtitleFormat.CSV) {
                        Text(stringResource(R.string.subtitles_csv_mapping_title), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = csvMapping.startColumn.toString(),
                                onValueChange = { v -> v.toIntOrNull()?.let { csvMapping = csvMapping.copy(startColumn = it) } },
                                label = { Text("Start Col") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = csvMapping.endColumn.toString(),
                                onValueChange = { v -> v.toIntOrNull()?.let { csvMapping = csvMapping.copy(endColumn = it) } },
                                label = { Text("End Col") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = csvMapping.textColumn.toString(),
                                onValueChange = { v -> v.toIntOrNull()?.let { csvMapping = csvMapping.copy(textColumn = it) } },
                                label = { Text("Text Col") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = csvMapping.hasHeaderRow,
                                onCheckedChange = { csvMapping = csvMapping.copy(hasHeaderRow = it) }
                            )
                            Text("First row is header", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    (previewImportResult.unsupportedFeatures + previewImportResult.warnings).take(4).forEach { warn ->
                        Text("• $warn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = replaceExistingOnImport,
                            onCheckedChange = { replaceExistingOnImport = it }
                        )
                        Text("Replace existing subtitles", style = MaterialTheme.typography.bodySmall)
                    }

                    previewImportResult.entries.take(5).forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    "${TimecodeFormatter.formatMillis(item.startMs)} → ${TimecodeFormatter.formatMillis(item.endMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(item.text, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importSubtitles(previewImportResult.entries, replaceExistingOnImport)
                        pendingRawContent = null
                    },
                    enabled = previewImportResult.entries.isNotEmpty()
                ) {
                    Text(stringResource(R.string.action_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRawContent = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (importError != null) {
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text(stringResource(R.string.error_subtitle_parse)) },
            text = { Text(importError ?: "") },
            confirmButton = { Button(onClick = { importError = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun SubtitleEntryCard(
    index: Int,
    entry: SubtitleEntry,
    selected: Boolean,
    hasIssue: Boolean,
    onToggleSelect: () -> Unit,
    onTextChange: (String) -> Unit,
    onTimingChange: (Long, Long) -> Unit,
    onDelete: () -> Unit,
) {
    var textDraft by remember(entry.id, entry.text) { mutableStateOf(entry.text) }
    var startDraft by remember(entry.id, entry.startMs) { mutableStateOf(TimecodeFormatter.formatMillis(entry.startMs)) }
    var endDraft by remember(entry.id, entry.endMs) { mutableStateOf(TimecodeFormatter.formatMillis(entry.endMs)) }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSelect)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
                    Text("#$index", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "(${entry.durationMs}ms)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasIssue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = startDraft,
                    onValueChange = {
                        startDraft = it
                        TimecodeFormatter.parseTimecode(it)?.let { s -> onTimingChange(s, entry.endMs) }
                    },
                    label = { Text(stringResource(R.string.subtitles_start_time)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endDraft,
                    onValueChange = {
                        endDraft = it
                        TimecodeFormatter.parseTimecode(it)?.let { e -> onTimingChange(entry.startMs, e) }
                    },
                    label = { Text(stringResource(R.string.subtitles_end_time)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = textDraft,
                onValueChange = {
                    textDraft = it
                    onTextChange(it)
                },
                label = { Text(stringResource(R.string.subtitles_text_label)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
