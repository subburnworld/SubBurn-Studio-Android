package com.example.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.fonts.FontManager
import com.example.model.AnimationType
import com.example.model.ImageOverlayItem
import com.example.model.OverlayAnimation
import com.example.model.ProjectDocument
import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TextAlignMode
import com.example.model.TextOverlayItem
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Shared compositor used identically by BOTH real-time Compose Preview and
 * Media3 Transformer BitmapOverlay Export.
 *
 * All positioning is normalized (0f..1f) relative to the rotated video frame,
 * and font/stroke/shadow sizes scale linearly from a 720p reference height so
 * preview and final burned-in MP4 export match visually.
 */
class BurnInCompositor(private val fontManager: FontManager) {

    private val imageBitmapCache = ConcurrentHashMap<String, Bitmap>()

    fun renderFrameOverlays(
        canvas: Canvas,
        width: Int,
        height: Int,
        project: ProjectDocument,
        timeMs: Long,
        includeSafeAreaGuides: Boolean,
    ) {
        if (width <= 0 || height <= 0) return

        // 1. Subtitles
        if (!project.trackStates.subtitlesHidden) {
            val activeSubs = project.subtitles.filter { timeMs in it.startMs..it.endMs }
            for (entry in activeSubs) {
                drawSubtitleEntry(canvas, width, height, entry, project.globalSubtitleStyle, timeMs)
            }
        }

        // 2. Text & Image overlays sorted by zIndex
        val overlays = buildList<Any> {
            if (!project.trackStates.textOverlaysHidden) {
                addAll(project.textOverlays.filter { it.isVisible && isInRange(timeMs, it.entireVideo, it.startMs, it.endMs) })
            }
            if (!project.trackStates.imageOverlaysHidden) {
                addAll(project.imageOverlays.filter { it.isVisible && isInRange(timeMs, it.entireVideo, it.startMs, it.endMs) })
            }
        }.sortedBy { item ->
            when (item) {
                is TextOverlayItem -> item.zIndex
                is ImageOverlayItem -> item.zIndex
                else -> 0
            }
        }

        val totalDurationMs = project.sourceVideo.durationMs.coerceAtLeast(1000L)
        for (item in overlays) {
            when (item) {
                is TextOverlayItem -> {
                    val start = if (item.entireVideo) 0L else item.startMs
                    val end = if (item.entireVideo) totalDurationMs else item.endMs
                    drawTextOverlay(canvas, width, height, item, timeMs, start, end)
                }
                is ImageOverlayItem -> {
                    val start = if (item.entireVideo) 0L else item.startMs
                    val end = if (item.entireVideo) totalDurationMs else item.endMs
                    drawImageOverlay(canvas, width, height, item, timeMs, start, end)
                }
            }
        }

        // 3. Safe area guides (preview only)
        if (includeSafeAreaGuides) {
            drawSafeAreaGuides(canvas, width, height)
        }
    }

    private fun drawSubtitleEntry(
        canvas: Canvas,
        width: Int,
        height: Int,
        entry: SubtitleEntry,
        globalStyle: SubtitleStyle,
        timeMs: Long,
    ) {
        if (entry.text.isBlank()) return
        val style = (entry.styleOverride ?: globalStyle).let { s ->
            s.copy(
                horizontalPosNorm = entry.positionOverrideX ?: s.horizontalPosNorm,
                verticalPosNorm = entry.positionOverrideY ?: s.verticalPosNorm,
            )
        }
        drawStyledText(
            canvas = canvas,
            width = width,
            height = height,
            text = entry.text,
            style = style,
            rotationDegrees = 0f,
            timeMs = timeMs,
            startMs = entry.startMs,
            endMs = entry.endMs,
        )
    }

    private fun drawTextOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        item: TextOverlayItem,
        timeMs: Long,
        startMs: Long,
        endMs: Long,
    ) {
        if (item.text.isBlank()) return
        drawStyledText(
            canvas = canvas,
            width = width,
            height = height,
            text = item.text,
            style = item.style,
            rotationDegrees = item.rotationDegrees,
            timeMs = timeMs,
            startMs = startMs,
            endMs = endMs,
        )
    }

    private fun drawStyledText(
        canvas: Canvas,
        width: Int,
        height: Int,
        text: String,
        style: SubtitleStyle,
        rotationDegrees: Float,
        timeMs: Long,
        startMs: Long,
        endMs: Long,
    ) {
        val scaleFactor = height / 720f
        val anim = computeAnimationTransform(style.animation, timeMs, startMs, endMs, width.toFloat(), height.toFloat())
        if (anim.alpha <= 0.01f) return

        val typeface = fontManager.getTypeface(style.fontId, style.isBold, style.isItalic, text)
        val textSizePx = (style.fontSizeSp * 1.45f * scaleFactor).coerceAtLeast(10f)
        val maxTextWidth = (width * style.maxWidthFraction.coerceIn(0.2f, 0.96f)).roundToInt().coerceAtLeast(40)

        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.color = applyOpacity(style.textColorArgb, style.textOpacity * anim.alpha)
            this.letterSpacing = style.letterSpacingEm
            if (style.shadowDistancePx > 0f || style.shadowBlurPx > 0f) {
                setShadowLayer(
                    (style.shadowBlurPx * scaleFactor).coerceAtLeast(0.5f),
                    style.shadowDistancePx * scaleFactor,
                    style.shadowDistancePx * scaleFactor,
                    applyOpacity(style.shadowColorArgb, style.textOpacity * anim.alpha)
                )
            }
        }

        val layoutAlignment = when (style.alignment) {
            TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val layout = StaticLayout.Builder.obtain(text, 0, text.length, fillPaint, maxTextWidth)
            .setAlignment(layoutAlignment)
            .setLineSpacing(0f, style.lineSpacingMultiplier.coerceIn(0.8f, 2.5f))
            .setIncludePad(false)
            .build()

        // Compute tight bounding box of rendered lines
        var maxLineWidth = 0f
        for (i in 0 until layout.lineCount) {
            maxLineWidth = maxOf(maxLineWidth, layout.getLineWidth(i))
        }
        val boxWidth = maxLineWidth.coerceAtLeast(24f)
        val boxHeight = layout.height.toFloat().coerceAtLeast(12f)

        val anchorX = width * style.horizontalPosNorm.coerceIn(0.04f, 0.96f)
        val anchorY = height * style.verticalPosNorm.coerceIn(0.04f, 0.96f)

        val layoutOriginX = anchorX - (maxTextWidth / 2f)
        val layoutOriginY = anchorY - (boxHeight / 2f)

        val contentCenterX = anchorX
        val contentCenterY = anchorY

        canvas.save()
        canvas.translate(anim.offsetX, anim.offsetY)
        if (rotationDegrees != 0f || anim.scale != 1f) {
            canvas.translate(contentCenterX, contentCenterY)
            if (rotationDegrees != 0f) canvas.rotate(rotationDegrees)
            if (anim.scale != 1f) canvas.scale(anim.scale, anim.scale)
            canvas.translate(-contentCenterX, -contentCenterY)
        }

        // Background box
        if (style.backgroundOpacity > 0.01f) {
            val padX = 16f * scaleFactor
            val padY = 8f * scaleFactor
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.FILL
                this.color = applyOpacity(style.backgroundColorArgb, style.backgroundOpacity * anim.alpha)
            }
            val bgLeft = when (style.alignment) {
                TextAlignMode.LEFT -> layoutOriginX - padX
                TextAlignMode.CENTER -> anchorX - (boxWidth / 2f) - padX
                TextAlignMode.RIGHT -> layoutOriginX + maxTextWidth - boxWidth - padX
            }
            val rect = RectF(
                bgLeft,
                layoutOriginY - padY,
                bgLeft + boxWidth + padX * 2f,
                layoutOriginY + boxHeight + padY
            )
            val corner = 8f * scaleFactor
            canvas.drawRoundRect(rect, corner, corner, bgPaint)
        }

        canvas.translate(layoutOriginX, layoutOriginY)

        // Outline stroke pass
        if (style.outlineThicknessPx > 0.1f) {
            val strokePaint = TextPaint(fillPaint).apply {
                clearShadowLayer()
                this.style = Paint.Style.STROKE
                this.strokeJoin = Paint.Join.ROUND
                this.strokeCap = Paint.Cap.ROUND
                this.strokeWidth = style.outlineThicknessPx * 1.4f * scaleFactor
                this.color = applyOpacity(style.outlineColorArgb, style.textOpacity * anim.alpha)
            }
            val strokeLayout = StaticLayout.Builder.obtain(text, 0, text.length, strokePaint, maxTextWidth)
                .setAlignment(layoutAlignment)
                .setLineSpacing(0f, style.lineSpacingMultiplier.coerceIn(0.8f, 2.5f))
                .setIncludePad(false)
                .build()
            strokeLayout.draw(canvas)
        }

        // Fill pass
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawImageOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        item: ImageOverlayItem,
        timeMs: Long,
        startMs: Long,
        endMs: Long,
    ) {
        val bitmap = loadCachedImage(item.localAssetPath) ?: return
        val anim = computeAnimationTransform(item.animation, timeMs, startMs, endMs, width.toFloat(), height.toFloat())
        val finalAlpha = (item.opacity * anim.alpha).coerceIn(0f, 1f)
        if (finalAlpha <= 0.01f) return

        val drawW = (width * item.widthNorm.coerceIn(0.03f, 0.9f)).coerceAtLeast(16f)
        val bmpAspect = if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height.toFloat() else item.aspectRatio
        val drawH = drawW / bmpAspect.coerceAtLeast(0.1f)

        val cx = width * item.centerXNorm.coerceIn(0.02f, 0.98f)
        val cy = height * item.centerYNorm.coerceIn(0.02f, 0.98f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (finalAlpha * 255f).roundToInt().coerceIn(0, 255)
        }

        canvas.save()
        canvas.translate(cx + anim.offsetX, cy + anim.offsetY)
        if (item.rotationDegrees != 0f) canvas.rotate(item.rotationDegrees)
        if (anim.scale != 1f) canvas.scale(anim.scale, anim.scale)
        val destRect = RectF(-drawW / 2f, -drawH / 2f, drawW / 2f, drawH / 2f)
        canvas.drawBitmap(bitmap, null, destRect, paint)
        canvas.restore()
    }

    private fun drawSafeAreaGuides(canvas: Canvas, width: Int, height: Int) {
        val actionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(110, 76, 141, 255)
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(120, 255, 176, 32)
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
        }
        // 5% Action Safe
        canvas.drawRect(width * 0.05f, height * 0.05f, width * 0.95f, height * 0.95f, actionPaint)
        // 10% Title / Subtitle Safe
        canvas.drawRect(width * 0.10f, height * 0.10f, width * 0.90f, height * 0.90f, titlePaint)
    }

    private fun loadCachedImage(path: String): Bitmap? {
        if (path.isBlank()) return null
        val existing = imageBitmapCache[path]
        if (existing != null && !existing.isRecycled) return existing
        val file = File(path)
        if (!file.exists()) return null
        // Downsample very large logo images to max 1024px to keep memory bounded
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > 1024 || opts.outHeight / sample > 1024) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, decodeOpts)?.also { bmp ->
            imageBitmapCache[path] = bmp
        }
    }

    fun clearImageCache() {
        imageBitmapCache.clear()
    }

    private fun isInRange(timeMs: Long, entireVideo: Boolean, startMs: Long, endMs: Long): Boolean {
        return entireVideo || timeMs in startMs..endMs
    }

    private fun applyOpacity(argb: Long, opacity: Float): Int {
        val baseColor = argb.toInt()
        val origAlpha = Color.alpha(baseColor)
        val newAlpha = (origAlpha * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(newAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
    }

    internal data class AnimTransform(
        val alpha: Float = 1f,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
        val scale: Float = 1f,
    )

    internal fun computeAnimationTransform(
        animation: OverlayAnimation,
        timeMs: Long,
        startMs: Long,
        endMs: Long,
        canvasW: Float,
        canvasH: Float,
    ): AnimTransform {
        if (animation.type == AnimationType.NONE) return AnimTransform()
        val dur = animation.durationMs.coerceIn(50L, 5000L).toFloat()
        val elapsedIn = (timeMs - startMs - animation.delayMs).coerceAtLeast(0L).toFloat()
        val inProgress = (elapsedIn / dur).coerceIn(0f, 1f)
        val remainingOut = (endMs - timeMs).coerceAtLeast(0L).toFloat()
        val outProgress = (1f - (remainingOut / dur).coerceIn(0f, 1f))
        val intensity = animation.intensity.coerceIn(0.2f, 2.0f)
        val slideDistY = canvasH * 0.06f * intensity
        val slideDistX = canvasW * 0.06f * intensity
        val easeIn = easeOutCubic(inProgress)

        return when (animation.type) {
            AnimationType.NONE -> AnimTransform()
            AnimationType.FADE_IN -> AnimTransform(alpha = inProgress)
            AnimationType.FADE_OUT -> AnimTransform(alpha = 1f - outProgress)
            AnimationType.FADE_IN_OUT -> AnimTransform(alpha = minOf(inProgress, 1f - outProgress))
            AnimationType.SLIDE_UP -> AnimTransform(alpha = inProgress, offsetY = (1f - easeIn) * slideDistY)
            AnimationType.SLIDE_DOWN -> AnimTransform(alpha = inProgress, offsetY = -(1f - easeIn) * slideDistY)
            AnimationType.SLIDE_LEFT -> AnimTransform(alpha = inProgress, offsetX = (1f - easeIn) * slideDistX)
            AnimationType.SLIDE_RIGHT -> AnimTransform(alpha = inProgress, offsetX = -(1f - easeIn) * slideDistX)
            AnimationType.ZOOM_IN -> AnimTransform(
                alpha = inProgress,
                scale = (1f - 0.25f * intensity) + (0.25f * intensity * easeIn)
            )
            AnimationType.ZOOM_OUT -> AnimTransform(
                alpha = 1f - outProgress,
                scale = 1f - (0.25f * intensity * outProgress)
            )
        }
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - (inv * inv * inv)
    }
}
