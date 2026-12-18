package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ImageOverlayItem
import com.example.model.ProjectDocument
import com.example.model.SubtitleEntry
import com.example.model.TextOverlayItem
import com.example.model.TimecodeFormatter
import com.example.ui.theme.AmberBurn
import com.example.ui.theme.TrackImageOverlayColor
import com.example.ui.theme.TrackSubtitleColor
import com.example.ui.theme.TrackTextOverlayColor
import com.example.ui.theme.TrackVideoColor
import com.example.ui.theme.TrackWaveformColor
import kotlin.math.abs
import kotlin.math.roundToLong

private enum class DragTargetKind {
    NONE,
    SCRUB_PLAYHEAD,
    PAN_TIMELINE,
    SUBTITLE_MOVE,
    SUBTITLE_TRIM_START,
    SUBTITLE_TRIM_END,
    TEXT_OVERLAY_MOVE,
    IMAGE_OVERLAY_MOVE
}

@Composable
fun MultiTrackTimeline(
    project: ProjectDocument,
    playheadMs: Long,
    selectedSubtitleIds: Set<String>,
    selectedTextOverlayId: String?,
    selectedImageOverlayId: String?,
    onSeekMs: (Long) -> Unit,
    onSelectSubtitle: (String, Boolean) -> Unit,
    onSelectTextOverlay: (String) -> Unit,
    onSelectImageOverlay: (String) -> Unit,
    onBeginTimingDrag: () -> Unit,
    onSubtitleTimingChanged: (String, Long, Long) -> Unit,
    onTextOverlayTimingChanged: (String, Long, Long) -> Unit,
    onImageOverlayTimingChanged: (String, Long, Long) -> Unit,
    onToggleSubtitlesLock: () -> Unit,
    onToggleSubtitlesHide: () -> Unit,
    onToggleTextLock: () -> Unit,
    onToggleTextHide: () -> Unit,
    onToggleImageLock: () -> Unit,
    onToggleImageHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val durationMs = project.sourceVideo.durationMs.coerceAtLeast(5_000L)
    val basePxPerSec = with(density) { 48.dp.toPx() }
    val pxPerMs = (basePxPerSec * project.trackStates.zoomLevel) / 1000f

    var scrollOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragKind by remember { mutableStateOf(DragTargetKind.NONE) }
    var dragItemId by remember { mutableStateOf<String?>(null) }
    var dragOrigStart by remember { mutableStateOf(0L) }
    var dragOrigEnd by remember { mutableStateOf(0L) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }

    val currentProject by rememberUpdatedState(project)
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentPxPerMs by rememberUpdatedState(pxPerMs)

    val rulerH = with(density) { 26.dp.toPx() }
    val trackH = with(density) { 36.dp.toPx() }
    val trackGap = with(density) { 4.dp.toPx() }

    val videoTop = rulerH + trackGap
    val subTop = videoTop + trackH + trackGap
    val textTop = subTop + trackH + trackGap
    val imgTop = textTop + trackH + trackGap
    val waveTop = imgTop + trackH + trackGap
    val totalHeightDp = with(density) { (waveTop + trackH + 8f).toDp() }

    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val trackBg = MaterialTheme.colorScheme.surfaceContainer
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    val textPaint = remember(labelColor) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = labelColor.toArgb()
            textSize = 26f
            typeface = Typeface.MONOSPACE
        }
    }
    val blockTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeightDp)
            .background(surfaceBg)
    ) {
        // Sticky left track header column
        Column(
            modifier = Modifier
                .width(108.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 6.dp)
        ) {
            Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    TimecodeFormatter.formatMillis(playheadMs, includeMillis = false),
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberBurn
                )
            }
            TrackHeaderRow("Video", locked = false, hidden = false, showControls = false, onLock = {}, onHide = {})
            TrackHeaderRow(
                "Subtitles",
                locked = project.trackStates.subtitlesLocked,
                hidden = project.trackStates.subtitlesHidden,
                showControls = true,
                onLock = onToggleSubtitlesLock,
                onHide = onToggleSubtitlesHide,
            )
            TrackHeaderRow(
                "Text",
                locked = project.trackStates.textOverlaysLocked,
                hidden = project.trackStates.textOverlaysHidden,
                showControls = true,
                onLock = onToggleTextLock,
                onHide = onToggleTextHide,
            )
            TrackHeaderRow(
                "Logos",
                locked = project.trackStates.imageOverlaysLocked,
                hidden = project.trackStates.imageOverlaysHidden,
                showControls = true,
                onLock = onToggleImageLock,
                onHide = onToggleImageHide,
            )
            TrackHeaderRow("Audio", locked = false, hidden = false, showControls = false, onLock = {}, onHide = {})
        }

        // Interactive Canvas Timeline
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("multi_track_timeline_canvas")
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val xTimeMs = ((offset.x + scrollOffsetPx) / currentPxPerMs).roundToLong().coerceIn(0L, durationMs)
                        when {
                            offset.y < rulerH -> onSeekMs(xTimeMs)
                            offset.y in subTop..(subTop + trackH) -> {
                                val hit = currentProject.subtitles.firstOrNull { xTimeMs in it.startMs..it.endMs }
                                if (hit != null) onSelectSubtitle(hit.id, false) else onSeekMs(xTimeMs)
                            }
                            offset.y in textTop..(textTop + trackH) -> {
                                val hit = currentProject.textOverlays.firstOrNull {
                                    it.entireVideo || xTimeMs in it.startMs..it.endMs
                                }
                                if (hit != null) onSelectTextOverlay(hit.id) else onSeekMs(xTimeMs)
                            }
                            offset.y in imgTop..(imgTop + trackH) -> {
                                val hit = currentProject.imageOverlays.firstOrNull {
                                    it.entireVideo || xTimeMs in it.startMs..it.endMs
                                }
                                if (hit != null) onSelectImageOverlay(hit.id) else onSeekMs(xTimeMs)
                            }
                            else -> onSeekMs(xTimeMs)
                        }
                    }
                }
                .pointerInput(durationMs) {
                    val edgeHandlePx = 28f
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            dragAccumX = 0f
                            val pMs = currentPxPerMs
                            val xTimeMs = ((startOffset.x + scrollOffsetPx) / pMs).roundToLong()

                            when {
                                startOffset.y <= rulerH -> {
                                    dragKind = DragTargetKind.SCRUB_PLAYHEAD
                                    onSeekMs(xTimeMs.coerceIn(0L, durationMs))
                                }
                                startOffset.y in subTop..(subTop + trackH) && !currentProject.trackStates.subtitlesLocked -> {
                                    val hit = currentProject.subtitles.firstOrNull { xTimeMs in (it.startMs - 250)..(it.endMs + 250) }
                                    if (hit != null) {
                                        onSelectSubtitle(hit.id, false)
                                        onBeginTimingDrag()
                                        val leftX = hit.startMs * pMs - scrollOffsetPx
                                        val rightX = hit.endMs * pMs - scrollOffsetPx
                                        dragItemId = hit.id
                                        dragOrigStart = hit.startMs
                                        dragOrigEnd = hit.endMs
                                        dragKind = when {
                                            abs(startOffset.x - leftX) <= edgeHandlePx -> DragTargetKind.SUBTITLE_TRIM_START
                                            abs(startOffset.x - rightX) <= edgeHandlePx -> DragTargetKind.SUBTITLE_TRIM_END
                                            else -> DragTargetKind.SUBTITLE_MOVE
                                        }
                                    } else {
                                        dragKind = DragTargetKind.PAN_TIMELINE
                                    }
                                }
                                startOffset.y in textTop..(textTop + trackH) && !currentProject.trackStates.textOverlaysLocked -> {
                                    val hit = currentProject.textOverlays.firstOrNull { !it.entireVideo && xTimeMs in it.startMs..it.endMs }
                                    if (hit != null) {
                                        onSelectTextOverlay(hit.id)
                                        onBeginTimingDrag()
                                        dragItemId = hit.id
                                        dragOrigStart = hit.startMs
                                        dragOrigEnd = hit.endMs
                                        dragKind = DragTargetKind.TEXT_OVERLAY_MOVE
                                    } else {
                                        dragKind = DragTargetKind.PAN_TIMELINE
                                    }
                                }
                                startOffset.y in imgTop..(imgTop + trackH) && !currentProject.trackStates.imageOverlaysLocked -> {
                                    val hit = currentProject.imageOverlays.firstOrNull { !it.entireVideo && xTimeMs in it.startMs..it.endMs }
                                    if (hit != null) {
                                        onSelectImageOverlay(hit.id)
                                        onBeginTimingDrag()
                                        dragItemId = hit.id
                                        dragOrigStart = hit.startMs
                                        dragOrigEnd = hit.endMs
                                        dragKind = DragTargetKind.IMAGE_OVERLAY_MOVE
                                    } else {
                                        dragKind = DragTargetKind.PAN_TIMELINE
                                    }
                                }
                                else -> dragKind = DragTargetKind.PAN_TIMELINE
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val pMs = currentPxPerMs
                            val maxScroll = (durationMs * pMs - size.width * 0.4f).coerceAtLeast(0f)
                            dragAccumX += dragAmount.x
                            val deltaMs = (dragAccumX / pMs).roundToLong()

                            when (dragKind) {
                                DragTargetKind.SCRUB_PLAYHEAD -> {
                                    val t = ((change.position.x + scrollOffsetPx) / pMs).roundToLong().coerceIn(0L, durationMs)
                                    onSeekMs(t)
                                }
                                DragTargetKind.PAN_TIMELINE -> {
                                    scrollOffsetPx = (scrollOffsetPx - dragAmount.x).coerceIn(0f, maxScroll)
                                }
                                DragTargetKind.SUBTITLE_MOVE -> {
                                    val id = dragItemId ?: return@detectDragGestures
                                    val dur = (dragOrigEnd - dragOrigStart).coerceAtLeast(150L)
                                    var newStart = (dragOrigStart + deltaMs).coerceIn(0L, (durationMs - dur).coerceAtLeast(0L))
                                    if (currentProject.trackStates.snapEnabled) {
                                        newStart = snapMs(newStart, currentPlayhead, currentProject.subtitles, id)
                                    }
                                    onSubtitleTimingChanged(id, newStart, (newStart + dur).coerceAtMost(durationMs))
                                }
                                DragTargetKind.SUBTITLE_TRIM_START -> {
                                    val id = dragItemId ?: return@detectDragGestures
                                    var newStart = (dragOrigStart + deltaMs).coerceIn(0L, dragOrigEnd - 150L)
                                    if (currentProject.trackStates.snapEnabled) {
                                        newStart = snapMs(newStart, currentPlayhead, currentProject.subtitles, id)
                                            .coerceAtMost(dragOrigEnd - 150L)
                                    }
                                    onSubtitleTimingChanged(id, newStart, dragOrigEnd)
                                }
                                DragTargetKind.SUBTITLE_TRIM_END -> {
                                    val id = dragItemId ?: return@detectDragGestures
                                    var newEnd = (dragOrigEnd + deltaMs).coerceIn(dragOrigStart + 150L, durationMs)
                                    if (currentProject.trackStates.snapEnabled) {
                                        newEnd = snapMs(newEnd, currentPlayhead, currentProject.subtitles, id)
                                            .coerceAtLeast(dragOrigStart + 150L)
                                    }
                                    onSubtitleTimingChanged(id, dragOrigStart, newEnd)
                                }
                                DragTargetKind.TEXT_OVERLAY_MOVE -> {
                                    val id = dragItemId ?: return@detectDragGestures
                                    val dur = (dragOrigEnd - dragOrigStart).coerceAtLeast(200L)
                                    val newStart = (dragOrigStart + deltaMs).coerceIn(0L, (durationMs - dur).coerceAtLeast(0L))
                                    onTextOverlayTimingChanged(id, newStart, (newStart + dur).coerceAtMost(durationMs))
                                }
                                DragTargetKind.IMAGE_OVERLAY_MOVE -> {
                                    val id = dragItemId ?: return@detectDragGestures
                                    val dur = (dragOrigEnd - dragOrigStart).coerceAtLeast(200L)
                                    val newStart = (dragOrigStart + deltaMs).coerceIn(0L, (durationMs - dur).coerceAtLeast(0L))
                                    onImageOverlayTimingChanged(id, newStart, (newStart + dur).coerceAtMost(durationMs))
                                }
                                DragTargetKind.NONE -> {}
                            }
                        },
                        onDragEnd = {
                            dragKind = DragTargetKind.NONE
                            dragItemId = null
                        },
                        onDragCancel = {
                            dragKind = DragTargetKind.NONE
                            dragItemId = null
                        }
                    )
                }
        ) {
            val viewStartMs = (scrollOffsetPx / pxPerMs).toLong().coerceAtLeast(0L)
            val viewEndMs = ((scrollOffsetPx + size.width) / pxPerMs).toLong() + 1000L

            // Track backgrounds
            listOf(videoTop, subTop, textTop, imgTop, waveTop).forEach { top ->
                drawRect(trackBg, topLeft = Offset(0f, top), size = Size(size.width, trackH))
            }

            // 1. Time Ruler Ticks
            val stepMs = when {
                pxPerMs > 0.12f -> 1_000L
                pxPerMs > 0.04f -> 5_000L
                pxPerMs > 0.015f -> 15_000L
                else -> 60_000L
            }
            val firstTick = (viewStartMs / stepMs) * stepMs
            var tick = firstTick
            while (tick <= minOf(viewEndMs, durationMs)) {
                val x = tick * pxPerMs - scrollOffsetPx
                if (x in -20f..(size.width + 20f)) {
                    drawLine(borderColor, Offset(x, rulerH - 10f), Offset(x, rulerH), strokeWidth = 2f)
                    drawContext.canvas.nativeCanvas.drawText(
                        TimecodeFormatter.formatMillis(tick, includeMillis = false).removePrefix("00:"),
                        x + 4f,
                        rulerH - 12f,
                        textPaint
                    )
                }
                tick += stepMs
            }

            // 2. Video Track Bar
            val vidW = (durationMs * pxPerMs - scrollOffsetPx).coerceIn(0f, size.width)
            val vidStartX = (-scrollOffsetPx).coerceAtLeast(0f)
            if (vidW > vidStartX) {
                drawRoundRect(
                    color = TrackVideoColor,
                    topLeft = Offset(vidStartX, videoTop + 3f),
                    size = Size(vidW - vidStartX, trackH - 6f),
                    cornerRadius = CornerRadius(8f, 8f)
                )
            }

            // 3. Subtitle Track Blocks (only visible blocks rendered for responsiveness)
            val subAlpha = if (project.trackStates.subtitlesHidden) 0.35f else 1f
            for (sub in project.subtitles) {
                if (sub.endMs < viewStartMs || sub.startMs > viewEndMs) continue
                drawTimelineBlock(
                    startMs = sub.startMs,
                    endMs = sub.endMs,
                    topY = subTop + 3f,
                    height = trackH - 6f,
                    scrollOffsetPx = scrollOffsetPx,
                    pxPerMs = pxPerMs,
                    color = TrackSubtitleColor.copy(alpha = subAlpha),
                    selected = sub.id in selectedSubtitleIds,
                    label = sub.text.replace('\n', ' '),
                    textPaint = blockTextPaint,
                )
            }

            // 4. Text Overlay Track
            val txtAlpha = if (project.trackStates.textOverlaysHidden) 0.35f else 1f
            for (item in project.textOverlays) {
                val s = if (item.entireVideo) 0L else item.startMs
                val e = if (item.entireVideo) durationMs else item.endMs
                if (e < viewStartMs || s > viewEndMs) continue
                drawTimelineBlock(
                    startMs = s,
                    endMs = e,
                    topY = textTop + 3f,
                    height = trackH - 6f,
                    scrollOffsetPx = scrollOffsetPx,
                    pxPerMs = pxPerMs,
                    color = TrackTextOverlayColor.copy(alpha = txtAlpha),
                    selected = item.id == selectedTextOverlayId,
                    label = item.text,
                    textPaint = blockTextPaint,
                )
            }

            // 5. Image Overlay Track
            val imgAlpha = if (project.trackStates.imageOverlaysHidden) 0.35f else 1f
            for (item in project.imageOverlays) {
                val s = if (item.entireVideo) 0L else item.startMs
                val e = if (item.entireVideo) durationMs else item.endMs
                if (e < viewStartMs || s > viewEndMs) continue
                drawTimelineBlock(
                    startMs = s,
                    endMs = e,
                    topY = imgTop + 3f,
                    height = trackH - 6f,
                    scrollOffsetPx = scrollOffsetPx,
                    pxPerMs = pxPerMs,
                    color = TrackImageOverlayColor.copy(alpha = imgAlpha),
                    selected = item.id == selectedImageOverlayId,
                    label = item.name,
                    textPaint = blockTextPaint,
                )
            }

            // 6. Audio Waveform Track (real extracted PCM peaks)
            val peaks = project.waveformPeaks
            if (peaks.isNotEmpty()) {
                val midY = waveTop + trackH / 2f
                val maxBarH = (trackH - 8f) / 2f
                val msPerBucket = durationMs.toFloat() / peaks.size
                val firstBucket = (viewStartMs / msPerBucket).toInt().coerceIn(0, peaks.lastIndex)
                val lastBucket = (viewEndMs / msPerBucket).toInt().coerceIn(0, peaks.lastIndex)
                for (b in firstBucket..lastBucket) {
                    val x = (b * msPerBucket) * pxPerMs - scrollOffsetPx
                    if (x < -4f || x > size.width + 4f) continue
                    val amp = peaks[b] * maxBarH
                    drawLine(
                        color = TrackWaveformColor,
                        start = Offset(x, midY - amp),
                        end = Offset(x, midY + amp),
                        strokeWidth = maxOf(2f, (msPerBucket * pxPerMs) * 0.72f)
                    )
                }
            }

            // Playhead vertical line
            val playheadX = playheadMs * pxPerMs - scrollOffsetPx
            if (playheadX in 0f..size.width) {
                drawLine(
                    color = AmberBurn,
                    start = Offset(playheadX, 0f),
                    end = Offset(playheadX, size.height),
                    strokeWidth = 3f
                )
                drawCircle(
                    color = AmberBurn,
                    radius = 7f,
                    center = Offset(playheadX, 8f)
                )
            }
        }
    }
}

private fun DrawScope.drawTimelineBlock(
    startMs: Long,
    endMs: Long,
    topY: Float,
    height: Float,
    scrollOffsetPx: Float,
    pxPerMs: Float,
    color: Color,
    selected: Boolean,
    label: String,
    textPaint: Paint,
) {
    val rawLeft = startMs * pxPerMs - scrollOffsetPx
    val rawRight = endMs * pxPerMs - scrollOffsetPx
    val left = rawLeft.coerceAtLeast(0f)
    val right = rawRight.coerceAtMost(size.width)
    val width = (right - left).coerceAtLeast(6f)
    if (right < 0f || left > size.width) return

    drawRoundRect(
        color = color,
        topLeft = Offset(left, topY),
        size = Size(width, height),
        cornerRadius = CornerRadius(7f, 7f)
    )
    if (selected) {
        drawRoundRect(
            color = AmberBurn,
            topLeft = Offset(left, topY),
            size = Size(width, height),
            cornerRadius = CornerRadius(7f, 7f),
            style = Stroke(width = 3f)
        )
        // Left & right trim handles
        drawRect(AmberBurn, topLeft = Offset(left, topY + 4f), size = Size(6f, height - 8f))
        drawRect(AmberBurn, topLeft = Offset((left + width - 6f).coerceAtLeast(left), topY + 4f), size = Size(6f, height - 8f))
    }
    if (width > 36f && label.isNotBlank()) {
        val clipped = label.take((width / 16f).toInt().coerceAtLeast(1))
        drawContext.canvas.nativeCanvas.drawText(
            clipped,
            left + 10f,
            topY + height * 0.66f,
            textPaint
        )
    }
}

private fun snapMs(
    candidateMs: Long,
    playheadMs: Long,
    subtitles: List<SubtitleEntry>,
    ignoreId: String,
): Long {
    val threshold = 180L
    if (abs(candidateMs - playheadMs) <= threshold) return playheadMs
    for (s in subtitles) {
        if (s.id == ignoreId) continue
        if (abs(candidateMs - s.startMs) <= threshold) return s.startMs
        if (abs(candidateMs - s.endMs) <= threshold) return s.endMs
    }
    return candidateMs
}

@Composable
private fun TrackHeaderRow(
    title: String,
    locked: Boolean,
    hidden: Boolean,
    showControls: Boolean,
    onLock: () -> Unit,
    onHide: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (showControls) {
            IconButton(onClick = onLock) {
                Icon(
                    if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Lock $title",
                    tint = if (locked) AmberBurn else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(onClick = onHide) {
                Icon(
                    if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = "Hide $title",
                    tint = if (hidden) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
