package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.fonts.StudioFont
import com.example.model.AnimationType
import com.example.model.SubtitleStyle
import com.example.model.TextAlignMode
import kotlin.math.roundToInt

private enum class ColorTarget {
    TEXT, OUTLINE, SHADOW, BACKGROUND
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleControlsPanel(
    style: SubtitleStyle,
    fonts: List<StudioFont>,
    recentColors: List<Long>,
    canPasteStyle: Boolean,
    showResetToGlobal: Boolean,
    onStyleChange: ((SubtitleStyle) -> SubtitleStyle) -> Unit,
    onCopyStyle: () -> Unit,
    onPasteStyle: () -> Unit,
    onResetToGlobal: () -> Unit,
    onSavePreset: (String) -> Unit,
    onColorUsed: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeColorTarget by remember { mutableStateOf<ColorTarget?>(null) }
    var fontDropdownExpanded by remember { mutableStateOf(false) }
    var animDropdownExpanded by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    val activeFont = fonts.firstOrNull { it.id == style.fontId } ?: fonts.firstOrNull()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Style Actions Bar
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(onClick = onCopyStyle, modifier = Modifier.testTag("copy_style_btn")) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy Style")
            }
            OutlinedButton(
                onClick = onPasteStyle,
                enabled = canPasteStyle,
                modifier = Modifier.testTag("paste_style_btn")
            ) {
                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Paste")
            }
            if (showResetToGlobal) {
                OutlinedButton(onClick = onResetToGlobal, modifier = Modifier.testTag("reset_style_btn")) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset Global")
                }
            }
            OutlinedButton(onClick = { showSavePresetDialog = true }, modifier = Modifier.testTag("save_preset_btn")) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Preset")
            }
        }

        // Font Family & Bold/Italic/Align
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { fontDropdownExpanded = true }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text("Font", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(activeFont?.displayName ?: "Inter", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                }
                DropdownMenu(
                    expanded = fontDropdownExpanded,
                    onDismissRequest = { fontDropdownExpanded = false }
                ) {
                    fonts.forEach { font ->
                        DropdownMenuItem(
                            text = { Text("${font.displayName} (${font.scriptHint})") },
                            onClick = {
                                onStyleChange { it.copy(fontId = font.id) }
                                fontDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            IconButton(onClick = { onStyleChange { it.copy(isBold = !it.isBold) } }) {
                Icon(
                    Icons.Default.FormatBold,
                    contentDescription = "Bold",
                    tint = if (style.isBold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onStyleChange { it.copy(isItalic = !it.isItalic) } }) {
                Icon(
                    Icons.Default.FormatItalic,
                    contentDescription = "Italic",
                    tint = if (style.isItalic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Alignment & Font Size
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = { onStyleChange { it.copy(alignment = TextAlignMode.LEFT) } }) {
                Icon(
                    Icons.AutoMirrored.Filled.FormatAlignLeft,
                    contentDescription = "Align Left",
                    tint = if (style.alignment == TextAlignMode.LEFT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onStyleChange { it.copy(alignment = TextAlignMode.CENTER) } }) {
                Icon(
                    Icons.Default.FormatAlignCenter,
                    contentDescription = "Align Center",
                    tint = if (style.alignment == TextAlignMode.CENTER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onStyleChange { it.copy(alignment = TextAlignMode.RIGHT) } }) {
                Icon(
                    Icons.AutoMirrored.Filled.FormatAlignRight,
                    contentDescription = "Align Right",
                    tint = if (style.alignment == TextAlignMode.RIGHT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("Size ${style.fontSizeSp.roundToInt()}", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = style.fontSizeSp,
                onValueChange = { sz -> onStyleChange { it.copy(fontSizeSp = sz) } },
                valueRange = 12f..64f,
                modifier = Modifier.weight(1f)
            )
        }

        // Color Chips Row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ColorChipButton("Text", style.textColorArgb, style.textOpacity) { activeColorTarget = ColorTarget.TEXT }
            ColorChipButton("Outline", style.outlineColorArgb, null) { activeColorTarget = ColorTarget.OUTLINE }
            ColorChipButton("Shadow", style.shadowColorArgb, null) { activeColorTarget = ColorTarget.SHADOW }
            ColorChipButton("Bg Box", style.backgroundColorArgb, style.backgroundOpacity) { activeColorTarget = ColorTarget.BACKGROUND }
        }

        // Outline, Shadow, Background & Spacing Sliders
        LabeledSlider("Outline", style.outlineThicknessPx, 0f..14f, "${style.outlineThicknessPx.roundToInt()}px") { v ->
            onStyleChange { it.copy(outlineThicknessPx = v) }
        }
        LabeledSlider("Shadow Blur", style.shadowBlurPx, 0f..16f, "${style.shadowBlurPx.roundToInt()}px") { v ->
            onStyleChange { it.copy(shadowBlurPx = v) }
        }
        LabeledSlider("Shadow Dist", style.shadowDistancePx, 0f..12f, "${style.shadowDistancePx.roundToInt()}px") { v ->
            onStyleChange { it.copy(shadowDistancePx = v) }
        }
        LabeledSlider("Pos X", style.horizontalPosNorm, 0.08f..0.92f, "${(style.horizontalPosNorm * 100).roundToInt()}%") { v ->
            onStyleChange { it.copy(horizontalPosNorm = v) }
        }
        LabeledSlider("Pos Y", style.verticalPosNorm, 0.08f..0.94f, "${(style.verticalPosNorm * 100).roundToInt()}%") { v ->
            onStyleChange { it.copy(verticalPosNorm = v) }
        }
        LabeledSlider("Line Space", style.lineSpacingMultiplier, 0.9f..2.0f, String.format("%.2fx", style.lineSpacingMultiplier)) { v ->
            onStyleChange { it.copy(lineSpacingMultiplier = v) }
        }
        LabeledSlider("Char Space", style.letterSpacingEm, -0.05f..0.35f, String.format("%.2f", style.letterSpacingEm)) { v ->
            onStyleChange { it.copy(letterSpacingEm = v) }
        }

        // Animation selector
        Box {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { animDropdownExpanded = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Animation", style = MaterialTheme.typography.labelLarge)
                    Text(
                        style.animation.type.name.replace('_', ' '),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            DropdownMenu(expanded = animDropdownExpanded, onDismissRequest = { animDropdownExpanded = false }) {
                AnimationType.entries.forEach { animType ->
                    DropdownMenuItem(
                        text = { Text(animType.name.replace('_', ' ')) },
                        onClick = {
                            onStyleChange { it.copy(animation = it.animation.copy(type = animType)) }
                            animDropdownExpanded = false
                        }
                    )
                }
            }
        }

        if (style.animation.type != AnimationType.NONE) {
            LabeledSlider(
                "Anim Dur",
                style.animation.durationMs.toFloat(),
                100f..1500f,
                "${style.animation.durationMs}ms"
            ) { v ->
                onStyleChange { it.copy(animation = it.animation.copy(durationMs = v.toLong())) }
            }
            LabeledSlider(
                "Anim Delay",
                style.animation.delayMs.toFloat(),
                0f..1000f,
                "${style.animation.delayMs}ms"
            ) { v ->
                onStyleChange { it.copy(animation = it.animation.copy(delayMs = v.toLong())) }
            }
            LabeledSlider(
                "Intensity",
                style.animation.intensity,
                0.3f..2.0f,
                String.format("%.1fx", style.animation.intensity)
            ) { v ->
                onStyleChange { it.copy(animation = it.animation.copy(intensity = v)) }
            }
        }
    }

    activeColorTarget?.let { target ->
        val (title, initArgb, initAlpha) = when (target) {
            ColorTarget.TEXT -> Triple("Text Color", style.textColorArgb, style.textOpacity)
            ColorTarget.OUTLINE -> Triple("Outline Color", style.outlineColorArgb, null)
            ColorTarget.SHADOW -> Triple("Shadow Color", style.shadowColorArgb, null)
            ColorTarget.BACKGROUND -> Triple("Background Box Color", style.backgroundColorArgb, style.backgroundOpacity)
        }
        ColorPickerSheet(
            title = title,
            initialColorArgb = initArgb,
            initialOpacity = initAlpha,
            recentColorsArgb = recentColors,
            onConfirm = { newArgb, newOpacity ->
                onColorUsed(newArgb)
                onStyleChange { s ->
                    when (target) {
                        ColorTarget.TEXT -> s.copy(textColorArgb = newArgb, textOpacity = newOpacity ?: s.textOpacity)
                        ColorTarget.OUTLINE -> s.copy(outlineColorArgb = newArgb)
                        ColorTarget.SHADOW -> s.copy(shadowColorArgb = newArgb)
                        ColorTarget.BACKGROUND -> s.copy(backgroundColorArgb = newArgb, backgroundOpacity = newOpacity ?: s.backgroundOpacity)
                    }
                }
                activeColorTarget = null
            },
            onDismiss = { activeColorTarget = null }
        )
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save Subtitle Style Preset") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSavePreset(presetName.ifBlank { "Custom Style" })
                    presetName = ""
                    showSavePresetDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ColorChipButton(
    label: String,
    argb: Long,
    opacity: Float?,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = false,
        onClick = onClick,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()).copy(alpha = opacity ?: 1f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
    )
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            valueLabel,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(52.dp)
        )
    }
}
