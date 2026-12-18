package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.AppLanguage
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectFileStorage
import com.example.data.local.ProjectRepository
import com.example.data.local.StudioPreferences
import com.example.data.local.ThemeMode
import com.example.fonts.FontManager
import com.example.model.ExportMode
import com.example.model.TimecodeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferencesRepository: PreferencesRepository,
    fontManager: FontManager,
    fileStorage: ProjectFileStorage,
    projectRepository: ProjectRepository,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val prefs by preferencesRepository.preferencesFlow.collectAsStateWithLifecycle(initialValue = StudioPreferences())
    val fonts by fontManager.fonts.collectAsStateWithLifecycle()

    var storage by remember { mutableStateOf(fileStorage.getStorageBreakdown()) }
    var fontError by remember { mutableStateOf<String?>(null) }
    val fontUsageCounts = remember { mutableStateMapOf<String, Int>() }

    LaunchedEffect(fonts) {
        fontManager.ensureLoaded()
        fonts.forEach { f ->
            fontUsageCounts[f.id] = projectRepository.countProjectsUsingFont(f.id)
        }
    }

    val fontPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = fontManager.importFont(uri)
                if (res.isFailure) {
                    fontError = res.exceptionOrNull()?.localizedMessage ?: "Failed to import font."
                } else {
                    storage = fileStorage.getStorageBreakdown()
                }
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
                title = { Text(stringResource(R.string.nav_settings)) }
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
            // Language Selector
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = prefs.appLanguage == lang,
                                    onClick = { scope.launch { preferencesRepository.setAppLanguage(lang) } },
                                    label = { Text(lang.displayName) }
                                )
                            }
                        }
                    }
                }
            }

            // Appearance
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_appearance), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                                ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                                ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = prefs.themeMode == mode,
                                    onClick = { scope.launch { preferencesRepository.setThemeMode(mode) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            // Default Export Mode
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.settings_default_export), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = prefs.defaultExportSettings.mode == mode,
                                    onClick = {
                                        scope.launch {
                                            preferencesRepository.setDefaultExportSettings(
                                                prefs.defaultExportSettings.copy(mode = mode)
                                            )
                                        }
                                    },
                                    label = { Text(mode.name.replace('_', ' ')) }
                                )
                            }
                        }
                    }
                }
            }

            // Storage Breakdown
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.settings_storage), style = MaterialTheme.typography.titleSmall)
                        Text("Projects & Recovery: ${TimecodeFormatter.formatBytes(storage.projectsBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text("Watermarks: ${TimecodeFormatter.formatBytes(storage.watermarksBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text("Imported Fonts: ${TimecodeFormatter.formatBytes(storage.fontsBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text("Temp Export Cache: ${TimecodeFormatter.formatBytes(storage.tempCacheBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text("Free Device Storage: ${TimecodeFormatter.formatBytes(storage.freeSpaceBytes)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        OutlinedButton(onClick = {
                            scope.launch {
                                fileStorage.clearTempCache()
                                storage = fileStorage.getStorageBreakdown()
                            }
                        }) {
                            Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                    }
                }
            }

            // Font Management
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.settings_fonts), style = MaterialTheme.typography.titleSmall)
                            Button(onClick = { fontPickerLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")) }) {
                                Icon(Icons.Default.FontDownload, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_import_font))
                            }
                        }

                        Text(
                            "Unicode fallback verified for: English • বাংলা • 中文 • 日本語 • 한국어",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        fonts.forEach { font ->
                            val isFav = font.id in prefs.favoriteFontIds
                            val usedCount = fontUsageCounts[font.id] ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(font.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "${font.scriptHint} • ${if (font.isBuiltIn) "Built-in" else "Imported"} • Used in $usedCount projects",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    IconButton(onClick = { scope.launch { preferencesRepository.toggleFavoriteFont(font.id) } }) {
                                        Icon(
                                            if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = "Favorite font",
                                            tint = if (isFav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!font.isBuiltIn) {
                                        IconButton(onClick = {
                                            scope.launch {
                                                fontManager.deleteImportedFont(font.id)
                                                storage = fileStorage.getStorageBreakdown()
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete imported font")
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

    if (fontError != null) {
        AlertDialog(
            onDismissRequest = { fontError = null },
            title = { Text(stringResource(R.string.error_font_import)) },
            text = { Text(fontError ?: "") },
            confirmButton = { Button(onClick = { fontError = null }) { Text("OK") } }
        )
    }
}
