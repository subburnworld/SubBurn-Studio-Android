package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ProjectRepository
import com.example.data.local.WatermarkAssetEntity
import com.example.editor.EditorViewModel
import com.example.model.TimecodeFormatter
import com.example.ui.components.LabeledSlider
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverlayManagerScreen(
    viewModel: EditorViewModel,
    projectRepository: ProjectRepository,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryAssets by projectRepository.allWatermarks.collectAsStateWithLifecycle(initialValue = emptyList())
    val project = state.project

    var selectedTab by remember { mutableIntStateOf(0) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.importImageOverlay(uri)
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
                title = { Text(stringResource(R.string.nav_overlays)) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(stringResource(R.string.overlays_text_tab)) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(stringResource(R.string.overlays_image_tab)) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text(stringResource(R.string.overlays_library_tab)) })
            }

            if (project == null) return@Column

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Button(onClick = { viewModel.addTextOverlay() }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.editor_add_text_overlay))
                            }
                        }
                        items(project.textOverlays, key = { it.id }) { item ->
                            var draft by remember(item.id, item.text) { mutableStateOf(item.text) }
                            var startDraft by remember(item.id, item.startMs) { mutableStateOf(TimecodeFormatter.formatMillis(item.startMs)) }
                            var endDraft by remember(item.id, item.endMs) { mutableStateOf(TimecodeFormatter.formatMillis(item.endMs)) }

                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                                        Row {
                                            IconButton(onClick = {
                                                viewModel.updateTextOverlay(item.id) { it.copy(isVisible = !it.isVisible) }
                                            }) {
                                                Icon(if (item.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Toggle visibility")
                                            }
                                            IconButton(onClick = {
                                                viewModel.updateTextOverlay(item.id) { it.copy(isLocked = !it.isLocked) }
                                            }) {
                                                Icon(if (item.isLocked) Icons.Default.Lock else Icons.Default.LockOpen, "Toggle lock")
                                            }
                                            IconButton(onClick = { viewModel.duplicateTextOverlay(item.id) }) {
                                                Icon(Icons.Default.ContentCopy, "Duplicate")
                                            }
                                            IconButton(onClick = { viewModel.saveTextOverlayToLibrary(item) }) {
                                                Icon(Icons.Default.BookmarkAdd, "Save to Library")
                                            }
                                            IconButton(onClick = { viewModel.deleteTextOverlay(item.id) }) {
                                                Icon(Icons.Default.Delete, "Delete")
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = draft,
                                        onValueChange = {
                                            draft = it
                                            viewModel.updateTextOverlay(item.id) { o -> o.copy(text = it) }
                                        },
                                        label = { Text("Text") },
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

                                    if (!item.entireVideo) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = startDraft,
                                                onValueChange = {
                                                    startDraft = it
                                                    TimecodeFormatter.parseTimecode(it)?.let { s ->
                                                        viewModel.updateTextOverlay(item.id) { o -> o.copy(startMs = s) }
                                                    }
                                                },
                                                label = { Text(stringResource(R.string.subtitles_start_time)) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = endDraft,
                                                onValueChange = {
                                                    endDraft = it
                                                    TimecodeFormatter.parseTimecode(it)?.let { e ->
                                                        viewModel.updateTextOverlay(item.id) { o -> o.copy(endMs = e) }
                                                    }
                                                },
                                                label = { Text(stringResource(R.string.subtitles_end_time)) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    LabeledSlider(
                                        "Opacity",
                                        item.style.textOpacity,
                                        0.1f..1f,
                                        "${(item.style.textOpacity * 100).roundToInt()}%"
                                    ) { op ->
                                        viewModel.updateTextOverlay(item.id, recordHistory = false) {
                                            it.copy(style = it.style.copy(textOpacity = op))
                                        }
                                    }
                                    LabeledSlider(
                                        "Rotation",
                                        item.rotationDegrees,
                                        -180f..180f,
                                        "${item.rotationDegrees.roundToInt()}°"
                                    ) { deg ->
                                        viewModel.updateTextOverlay(item.id, recordHistory = false) {
                                            it.copy(rotationDegrees = deg)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Button(
                                onClick = {
                                    logoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import Logo (PNG / JPG / WebP)")
                            }
                        }
                        items(project.imageOverlays, key = { it.id }) { item ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AsyncImage(
                                            model = File(item.localAssetPath),
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Text(item.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        IconButton(onClick = { viewModel.duplicateImageOverlay(item.id) }) {
                                            Icon(Icons.Default.ContentCopy, "Duplicate")
                                        }
                                        IconButton(onClick = { viewModel.saveImageOverlayToLibrary(item) }) {
                                            Icon(Icons.Default.BookmarkAdd, "Save to Library")
                                        }
                                        IconButton(onClick = { viewModel.deleteImageOverlay(item.id) }) {
                                            Icon(Icons.Default.Delete, "Delete")
                                        }
                                    }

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
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (libraryAssets.isEmpty()) {
                            item {
                                Text(
                                    "Your reusable watermark library is empty. Tap the bookmark icon on any text or logo overlay to save it here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(libraryAssets, key = { it.id }) { asset: WatermarkAssetEntity ->
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(asset.name, style = MaterialTheme.typography.titleSmall)
                                            Text(asset.type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        OutlinedButton(onClick = {
                                            if (asset.type == "TEXT") {
                                                projectRepository.decodeTextWatermark(asset)?.let { viewModel.addTextOverlay(it) }
                                            } else {
                                                projectRepository.decodeImageWatermark(asset)?.let { viewModel.addImageOverlayFromLibrary(it) }
                                            }
                                        }) {
                                            Text("Add to Project")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
