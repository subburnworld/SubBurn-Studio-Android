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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

private val CuratedStudioSwatches = listOf(
    0xFFFFFFFFL, 0xFFF1F5F9L, 0xFFFFD54FL, 0xFFFFB020L,
    0xFF4C8DFFL, 0xFF38BDF8L, 0xFF34D399L, 0xFFF87171L,
    0xFFE879F9L, 0xFF94A3B8L, 0xFF1E293BL, 0xFF000000L,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ColorPickerSheet(
    title: String,
    initialColorArgb: Long,
    initialOpacity: Float?,
    recentColorsArgb: List<Long>,
    onConfirm: (argb: Long, opacity: Float?) -> Unit,
    onDismiss: () -> Unit,
) {
    var r by remember { mutableFloatStateOf(((initialColorArgb shr 16) and 0xFF).toFloat()) }
    var g by remember { mutableFloatStateOf(((initialColorArgb shr 8) and 0xFF).toFloat()) }
    var b by remember { mutableFloatStateOf((initialColorArgb and 0xFF).toFloat()) }
    var opacity by remember { mutableFloatStateOf(initialOpacity ?: 1f) }

    val currentRgb = ((0xFFL shl 24) or
        (r.roundToInt().toLong() shl 16) or
        (g.roundToInt().toLong() shl 8) or
        b.roundToInt().toLong()) and 0xFFFFFFFFL

    var hexText by remember(currentRgb) {
        mutableStateOf(String.format(Locale.US, "#%06X", currentRgb and 0xFFFFFFL))
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(currentRgb.toInt()).copy(alpha = opacity))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "RGB(${r.roundToInt()}, ${g.roundToInt()}, ${b.roundToInt()})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Recent Colors
            if (recentColorsArgb.isNotEmpty()) {
                Text("Recent Colors", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recentColorsArgb.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable {
                                    r = ((argb shr 16) and 0xFF).toFloat()
                                    g = ((argb shr 8) and 0xFF).toFloat()
                                    b = (argb and 0xFF).toFloat()
                                }
                        )
                    }
                }
            }

            // Curated Swatches
            Text("Studio Swatches", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CuratedStudioSwatches.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable {
                                r = ((argb shr 16) and 0xFF).toFloat()
                                g = ((argb shr 8) and 0xFF).toFloat()
                                b = (argb and 0xFF).toFloat()
                            }
                    )
                }
            }

            // HEX input
            OutlinedTextField(
                value = hexText,
                onValueChange = { input ->
                    hexText = input
                    val clean = input.trim().removePrefix("#")
                    if (clean.length == 6) {
                        clean.toLongOrNull(16)?.let { rgbVal ->
                            r = ((rgbVal shr 16) and 0xFF).toFloat()
                            g = ((rgbVal shr 8) and 0xFF).toFloat()
                            b = (rgbVal and 0xFF).toFloat()
                        }
                    }
                },
                label = { Text("HEX (#RRGGBB)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("color_hex_input")
            )

            // RGB Sliders
            RgbSliderRow("R", r, Color(0xFFF87171)) { r = it }
            RgbSliderRow("G", g, Color(0xFF34D399)) { g = it }
            RgbSliderRow("B", b, Color(0xFF4C8DFF)) { b = it }

            if (initialOpacity != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Opacity ${(opacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(120.dp)
                    )
                    Slider(
                        value = opacity,
                        onValueChange = { opacity = it },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(currentRgb, if (initialOpacity != null) opacity else null) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_picker_apply")
                ) {
                    Text("Apply Color")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun RgbSliderRow(
    label: String,
    value: Float,
    tint: Color,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$label ${value.roundToInt()}",
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            modifier = Modifier.width(56.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f)
        )
    }
}
