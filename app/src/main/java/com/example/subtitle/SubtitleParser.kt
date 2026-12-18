package com.example.subtitle

import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TextAlignMode
import com.example.model.TimecodeFormatter
import java.util.Locale
import java.util.UUID

enum class SubtitleFormat(val label: String, val extensions: List<String>) {
    SRT("SubRip (SRT)", listOf("srt")),
    VTT("WebVTT (VTT)", listOf("vtt")),
    ASS("Advanced SubStation Alpha (ASS)", listOf("ass")),
    SSA("SubStation Alpha (SSA)", listOf("ssa")),
    TXT("Plain Text (TXT)", listOf("txt")),
    CSV("Comma-Separated Values (CSV)", listOf("csv")),
}

data class CsvColumnMapping(
    val startColumn: Int = 0,
    val endColumn: Int = 1,
    val textColumn: Int = 2,
    val hasHeaderRow: Boolean = true,
    val delimiter: Char = ',',
)

data class SubtitleImportResult(
    val format: SubtitleFormat,
    val entries: List<SubtitleEntry>,
    val warnings: List<String> = emptyList(),
    val unsupportedFeatures: List<String> = emptyList(),
    val rawLines: List<String> = emptyList(),
    val csvPreviewRows: List<List<String>> = emptyList(),
    val requiresManualTiming: Boolean = false,
)

object SubtitleParser {

    fun detectFormat(fileName: String?, content: String): SubtitleFormat {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: ""
        return when (ext) {
            "srt" -> SubtitleFormat.SRT
            "vtt" -> SubtitleFormat.VTT
            "ass" -> SubtitleFormat.ASS
            "ssa" -> SubtitleFormat.SSA
            "csv" -> SubtitleFormat.CSV
            "txt" -> SubtitleFormat.TXT
            else -> {
                val trimmed = content.trimStart('\uFEFF').trimStart()
                when {
                    trimmed.startsWith("WEBVTT") -> SubtitleFormat.VTT
                    trimmed.contains("[Script Info]", ignoreCase = true) -> {
                        if (trimmed.contains("[V4+ Styles]", ignoreCase = true)) SubtitleFormat.ASS
                        else SubtitleFormat.SSA
                    }
                    trimmed.contains("-->") -> SubtitleFormat.SRT
                    else -> SubtitleFormat.TXT
                }
            }
        }
    }

    fun parse(
        content: String,
        format: SubtitleFormat,
        baseStyle: SubtitleStyle = SubtitleStyle(),
        txtDurationMs: Long = 60_000L,
        txtAutoDistribute: Boolean = false,
        csvMapping: CsvColumnMapping = CsvColumnMapping(),
    ): SubtitleImportResult {
        val cleanContent = content.removePrefix("\uFEFF")
        return when (format) {
            SubtitleFormat.SRT -> parseSrt(cleanContent, baseStyle)
            SubtitleFormat.VTT -> parseVtt(cleanContent, baseStyle)
            SubtitleFormat.ASS, SubtitleFormat.SSA -> parseAssOrSsa(cleanContent, format, baseStyle)
            SubtitleFormat.TXT -> parseTxt(cleanContent, txtDurationMs, txtAutoDistribute)
            SubtitleFormat.CSV -> parseCsv(cleanContent, csvMapping)
        }
    }

    private fun parseSrt(content: String, baseStyle: SubtitleStyle): SubtitleImportResult {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n")
        val blocks = normalized.split(Regex("\n\\s*\n")).filter { it.isNotBlank() }
        val entries = mutableListOf<SubtitleEntry>()
        val warnings = mutableListOf<String>()

        for ((index, block) in blocks.withIndex()) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeLineIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx == -1) {
                warnings += "Skipped block #${index + 1}: missing '-->' timestamp line."
                continue
            }
            val timeParts = lines[timeLineIdx].split("-->")
            if (timeParts.size < 2) {
                warnings += "Skipped block #${index + 1}: invalid timestamp range."
                continue
            }
            val startMs = TimecodeFormatter.parseTimecode(timeParts[0].trim())
            val endRaw = timeParts[1].trim().split(Regex("\\s+")).firstOrNull() ?: ""
            val endMs = TimecodeFormatter.parseTimecode(endRaw)
            if (startMs == null || endMs == null) {
                warnings += "Skipped block #${index + 1}: unparseable timestamps '${lines[timeLineIdx]}'."
                continue
            }
            val rawText = lines.drop(timeLineIdx + 1).joinToString("\n")
            val hasBold = rawText.contains("<b>", ignoreCase = true)
            val hasItalic = rawText.contains("<i>", ignoreCase = true)
            val cleanedText = rawText
                .replace(Regex("</?(b|i|u|font[^>]*)>", RegexOption.IGNORE_CASE), "")
                .trim()

            val styleOverride = if (hasBold || hasItalic) {
                baseStyle.copy(
                    isBold = hasBold || baseStyle.isBold,
                    isItalic = hasItalic || baseStyle.isItalic,
                )
            } else null

            entries += SubtitleEntry(
                id = UUID.randomUUID().toString(),
                startMs = startMs,
                endMs = endMs,
                text = cleanedText,
                styleOverride = styleOverride,
            )
        }
        return SubtitleImportResult(
            format = SubtitleFormat.SRT,
            entries = entries,
            warnings = warnings,
        )
    }

    private fun parseVtt(content: String, baseStyle: SubtitleStyle): SubtitleImportResult {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n")
        val blocks = normalized.split(Regex("\n\\s*\n"))
        val entries = mutableListOf<SubtitleEntry>()
        val warnings = mutableListOf<String>()
        val unsupported = mutableSetOf<String>()

        for ((index, block) in blocks.withIndex()) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val first = lines.first().trim()
            if (first.startsWith("WEBVTT") || first.startsWith("NOTE") || first.startsWith("STYLE") || first.startsWith("REGION")) {
                if (first.startsWith("STYLE") || first.startsWith("REGION")) {
                    unsupported += "WebVTT STYLE/REGION CSS blocks are ignored; use SubBurn global/override styles instead."
                }
                continue
            }
            val timeLineIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx == -1) continue
            val timeParts = lines[timeLineIdx].split("-->")
            val startMs = TimecodeFormatter.parseTimecode(timeParts[0].trim())
            val endTokens = timeParts.getOrNull(1)?.trim()?.split(Regex("\\s+")) ?: emptyList()
            val endMs = endTokens.firstOrNull()?.let { TimecodeFormatter.parseTimecode(it) }
            if (startMs == null || endMs == null) {
                warnings += "Skipped VTT cue #${index + 1}: invalid timestamps."
                continue
            }
            val rawText = lines.drop(timeLineIdx + 1).joinToString("\n")
            val hasBold = rawText.contains("<b>", ignoreCase = true)
            val hasItalic = rawText.contains("<i>", ignoreCase = true)
            val cleanedText = rawText
                .replace(Regex("</?(b|i|u|c[^>]*)>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("<[0-9:.]+>"), "")
                .trim()

            entries += SubtitleEntry(
                id = UUID.randomUUID().toString(),
                startMs = startMs,
                endMs = endMs,
                text = cleanedText,
                styleOverride = if (hasBold || hasItalic) {
                    baseStyle.copy(isBold = hasBold || baseStyle.isBold, isItalic = hasItalic || baseStyle.isItalic)
                } else null,
            )
        }

        return SubtitleImportResult(
            format = SubtitleFormat.VTT,
            entries = entries,
            warnings = warnings,
            unsupportedFeatures = unsupported.toList(),
        )
    }

    private fun parseAssOrSsa(
        content: String,
        format: SubtitleFormat,
        baseStyle: SubtitleStyle,
    ): SubtitleImportResult {
        val lines = content.replace("\r\n", "\n").replace("\r", "\n").lines()
        var currentSection = ""
        var playResX = 1280f
        var playResY = 720f

        var styleFormatCols = emptyList<String>()
        val parsedAssStyles = mutableMapOf<String, SubtitleStyle>()
        var eventFormatCols = listOf(
            "Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text"
        )

        val entries = mutableListOf<SubtitleEntry>()
        val warnings = mutableListOf<String>()
        val unsupported = mutableSetOf<String>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.lowercase(Locale.ROOT)
                continue
            }

            when {
                currentSection == "[script info]" -> {
                    if (line.startsWith("PlayResX:", ignoreCase = true)) {
                        line.substringAfter(":").trim().toFloatOrNull()?.takeIf { it > 0f }?.let { playResX = it }
                    } else if (line.startsWith("PlayResY:", ignoreCase = true)) {
                        line.substringAfter(":").trim().toFloatOrNull()?.takeIf { it > 0f }?.let { playResY = it }
                    }
                }

                currentSection == "[v4+ styles]" || currentSection == "[v4 styles]" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        styleFormatCols = line.substringAfter(":").split(",").map { it.trim().lowercase(Locale.ROOT) }
                    } else if (line.startsWith("Style:", ignoreCase = true)) {
                        val vals = line.substringAfter(":").split(",").map { it.trim() }
                        val map = styleFormatCols.zip(vals).toMap()
                        val styleName = map["name"] ?: "Default"
                        val fontSize = map["fontsize"]?.toFloatOrNull()?.let {
                            (it * (720f / playResY) * 0.65f).coerceIn(12f, 64f)
                        } ?: baseStyle.fontSizeSp
                        val primaryColor = parseAssColor(map["primarycolour"]) ?: baseStyle.textColorArgb
                        val outlineColor = parseAssColor(map["outlinecolour"]) ?: baseStyle.outlineColorArgb
                        val backColor = parseAssColor(map["backcolour"]) ?: baseStyle.shadowColorArgb
                        val bold = (map["bold"]?.toIntOrNull() ?: 0) != 0
                        val italic = (map["italic"]?.toIntOrNull() ?: 0) != 0
                        val outlinePx = map["outline"]?.toFloatOrNull()?.coerceIn(0f, 16f) ?: baseStyle.outlineThicknessPx
                        val shadowPx = map["shadow"]?.toFloatOrNull()?.coerceIn(0f, 16f) ?: baseStyle.shadowDistancePx
                        val alignmentCode = map["alignment"]?.toIntOrNull() ?: 2
                        val (alignMode, posX, posY) = mapAssAlignment(alignmentCode)

                        parsedAssStyles[styleName] = baseStyle.copy(
                            fontSizeSp = fontSize,
                            isBold = bold,
                            isItalic = italic,
                            textColorArgb = primaryColor,
                            outlineColorArgb = outlineColor,
                            outlineThicknessPx = outlinePx,
                            shadowColorArgb = backColor,
                            shadowDistancePx = shadowPx,
                            alignment = alignMode,
                            horizontalPosNorm = posX,
                            verticalPosNorm = posY,
                        )
                    }
                }

                currentSection == "[events]" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        eventFormatCols = line.substringAfter(":").split(",").map { it.trim().lowercase(Locale.ROOT) }
                    } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                        val rawPayload = line.substringAfter(":").trimStart()
                        val colCount = eventFormatCols.size
                        val parts = rawPayload.split(",", limit = colCount)
                        if (parts.size < colCount) {
                            warnings += "Skipped malformed Dialogue line: $line"
                            continue
                        }
                        val colMap = eventFormatCols.zip(parts).toMap()
                        val startMs = parseAssTimestamp(colMap["start"]?.trim() ?: "")
                        val endMs = parseAssTimestamp(colMap["end"]?.trim() ?: "")
                        if (startMs == null || endMs == null) {
                            warnings += "Skipped Dialogue with invalid timestamps."
                            continue
                        }
                        val styleName = colMap["style"]?.trim() ?: "Default"
                        var entryStyle = parsedAssStyles[styleName]
                        val rawText = colMap["text"] ?: ""

                        // Detect ASS override tags
                        var posXOverride: Float? = null
                        var posYOverride: Float? = null
                        var boldOverride: Boolean? = null
                        var italicOverride: Boolean? = null
                        var alignOverride: Int? = null

                        val tagMatches = Regex("\\{([^}]*)\\}").findAll(rawText)
                        for (m in tagMatches) {
                            val tags = m.groupValues[1]
                            if (tags.contains("\\k", ignoreCase = true)) {
                                unsupported += "ASS karaoke timing (\\k/\\kf/\\ko) is not supported and was stripped."
                            }
                            if (tags.contains("\\move", ignoreCase = true)) {
                                unsupported += "ASS \\move coordinate animations are not supported; static positioning applied."
                            }
                            if (tags.contains("\\clip", ignoreCase = true) || tags.contains("\\iclip", ignoreCase = true)) {
                                unsupported += "ASS vector clipping (\\clip) is not supported and was ignored."
                            }
                            if (Regex("\\\\p[1-9]").containsMatchIn(tags)) {
                                unsupported += "ASS vector drawing commands (\\p1+) are not supported."
                            }
                            Regex("\\\\pos\\(([0-9.]+),([0-9.]+)\\)").find(tags)?.let { posMatch ->
                                val x = posMatch.groupValues[1].toFloatOrNull()
                                val y = posMatch.groupValues[2].toFloatOrNull()
                                if (x != null && y != null) {
                                    posXOverride = (x / playResX).coerceIn(0.05f, 0.95f)
                                    posYOverride = (y / playResY).coerceIn(0.05f, 0.95f)
                                }
                            }
                            Regex("\\\\an([1-9])").find(tags)?.let { anMatch ->
                                alignOverride = anMatch.groupValues[1].toIntOrNull()
                            }
                            if (tags.contains("\\b1")) boldOverride = true
                            if (tags.contains("\\b0")) boldOverride = false
                            if (tags.contains("\\i1")) italicOverride = true
                            if (tags.contains("\\i0")) italicOverride = false
                        }

                        if (alignOverride != null || boldOverride != null || italicOverride != null || posXOverride != null) {
                            val baseForEntry = entryStyle ?: baseStyle
                            val mappedAlign = alignOverride?.let { mapAssAlignment(it) }
                            entryStyle = baseForEntry.copy(
                                isBold = boldOverride ?: baseForEntry.isBold,
                                isItalic = italicOverride ?: baseForEntry.isItalic,
                                alignment = mappedAlign?.first ?: baseForEntry.alignment,
                                horizontalPosNorm = posXOverride ?: mappedAlign?.second ?: baseForEntry.horizontalPosNorm,
                                verticalPosNorm = posYOverride ?: mappedAlign?.third ?: baseForEntry.verticalPosNorm,
                            )
                        }

                        val cleanText = rawText
                            .replace(Regex("\\{[^}]*\\}"), "")
                            .replace("\\N", "\n")
                            .replace("\\n", "\n")
                            .replace("\\h", " ")
                            .trim()

                        entries += SubtitleEntry(
                            id = UUID.randomUUID().toString(),
                            startMs = startMs,
                            endMs = endMs,
                            text = cleanText,
                            styleOverride = entryStyle,
                            assRawTags = if (rawText.contains("{")) rawText else null,
                            positionOverrideX = posXOverride,
                            positionOverrideY = posYOverride,
                        )
                    }
                }
            }
        }

        return SubtitleImportResult(
            format = format,
            entries = entries,
            warnings = warnings,
            unsupportedFeatures = unsupported.toList(),
        )
    }

    private fun parseTxt(
        content: String,
        totalDurationMs: Long,
        autoDistribute: Boolean,
    ): SubtitleImportResult {
        val rawLines = content.replace("\r\n", "\n").replace("\r", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (rawLines.isEmpty()) {
            return SubtitleImportResult(
                format = SubtitleFormat.TXT,
                entries = emptyList(),
                warnings = listOf("The TXT file contains no non-empty text lines."),
                requiresManualTiming = true,
            )
        }

        val entries = if (autoDistribute && totalDurationMs > 0L) {
            // Word-weighted approximate distribution across the chosen duration (NOT speech recognition)
            val weights = rawLines.map { line -> line.split(Regex("\\s+")).size.coerceAtLeast(1) }
            val totalWeight = weights.sum().coerceAtLeast(1)
            var cursorMs = 0L
            rawLines.mapIndexed { idx, line ->
                val sliceMs = if (idx == rawLines.lastIndex) {
                    (totalDurationMs - cursorMs).coerceAtLeast(800L)
                } else {
                    ((totalDurationMs * weights[idx]) / totalWeight).coerceAtLeast(800L)
                }
                val start = cursorMs
                val end = (start + sliceMs).coerceAtMost(totalDurationMs.coerceAtLeast(start + 800L))
                cursorMs = end
                SubtitleEntry(
                    id = UUID.randomUUID().toString(),
                    startMs = start,
                    endMs = end,
                    text = line,
                )
            }
        } else {
            // Default manual staging slots (2s each) so user can drag/adjust manually
            rawLines.mapIndexed { idx, line ->
                val start = idx * 2500L
                val end = start + 2200L
                SubtitleEntry(
                    id = UUID.randomUUID().toString(),
                    startMs = start,
                    endMs = end,
                    text = line,
                )
            }
        }

        return SubtitleImportResult(
            format = SubtitleFormat.TXT,
            entries = entries,
            warnings = listOf(
                "TXT files have no timestamps. Timing was assigned manually/approximately and must be verified."
            ),
            rawLines = rawLines,
            requiresManualTiming = true,
        )
    }

    private fun parseCsv(content: String, mapping: CsvColumnMapping): SubtitleImportResult {
        val rows = parseCsvRows(content, mapping.delimiter)
        val dataRows = if (mapping.hasHeaderRow && rows.isNotEmpty()) rows.drop(1) else rows
        val entries = mutableListOf<SubtitleEntry>()
        val warnings = mutableListOf<String>()

        for ((idx, row) in dataRows.withIndex()) {
            val startRaw = row.getOrNull(mapping.startColumn)?.trim() ?: ""
            val endRaw = row.getOrNull(mapping.endColumn)?.trim() ?: ""
            val textRaw = row.getOrNull(mapping.textColumn)?.trim() ?: ""
            if (startRaw.isEmpty() && endRaw.isEmpty() && textRaw.isEmpty()) continue
            val startMs = TimecodeFormatter.parseTimecode(startRaw)
            val endMs = TimecodeFormatter.parseTimecode(endRaw)
            if (startMs == null || endMs == null) {
                warnings += "Row #${idx + 1}: invalid timestamp ('$startRaw' -> '$endRaw')."
                continue
            }
            entries += SubtitleEntry(
                id = UUID.randomUUID().toString(),
                startMs = startMs,
                endMs = endMs,
                text = textRaw,
            )
        }

        return SubtitleImportResult(
            format = SubtitleFormat.CSV,
            entries = entries,
            warnings = warnings,
            csvPreviewRows = rows.take(6),
        )
    }

    fun parseCsvRows(content: String, delimiter: Char = ','): List<List<String>> {
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n")
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < normalized.length && normalized[i + 1] == '"') {
                        currentField.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    currentRow += currentField.toString()
                    currentField.clear()
                }
                ch == '\n' && !inQuotes -> {
                    currentRow += currentField.toString()
                    currentField.clear()
                    if (currentRow.any { it.isNotEmpty() }) {
                        rows += currentRow.toList()
                    }
                    currentRow.clear()
                }
                else -> currentField.append(ch)
            }
            i++
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += currentField.toString()
            rows += currentRow.toList()
        }
        return rows
    }

    fun exportToSrt(entries: List<SubtitleEntry>): String {
        val sorted = entries.sortedBy { it.startMs }
        return buildString {
            sorted.forEachIndexed { index, entry ->
                append(index + 1).append('\n')
                append(TimecodeFormatter.formatSrtMillis(entry.startMs))
                    .append(" --> ")
                    .append(TimecodeFormatter.formatSrtMillis(entry.endMs))
                    .append('\n')
                append(entry.text.trim()).append("\n\n")
            }
        }
    }

    internal fun parseAssTimestamp(raw: String): Long? {
        // ASS format: H:MM:SS.cc (centiseconds)
        val parts = raw.trim().split(':')
        if (parts.size != 3) return null
        return try {
            val h = parts[0].toLong()
            val m = parts[1].toLong()
            val secParts = parts[2].split('.')
            val s = secParts[0].toLong()
            val cs = if (secParts.size > 1) secParts[1].padEnd(2, '0').take(2).toLong() else 0L
            (h * 3600_000L) + (m * 60_000L) + (s * 1000L) + (cs * 10L)
        } catch (_: NumberFormatException) {
            null
        }
    }

    internal fun parseAssColor(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().removePrefix("&H").removePrefix("&h").removeSuffix("&")
        return try {
            val value = hex.toLong(16)
            // ASS uses AABBGGRR where AA is inverted transparency (00 = opaque, FF = transparent)
            val assAlpha = ((value shr 24) and 0xFF).toInt()
            val b = ((value shr 16) and 0xFF).toInt()
            val g = ((value shr 8) and 0xFF).toInt()
            val r = (value and 0xFF).toInt()
            val a = 255 - assAlpha
            ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun mapAssAlignment(code: Int): Triple<TextAlignMode, Float, Float> {
        val align = when (code) {
            1, 4, 7 -> TextAlignMode.LEFT
            3, 6, 9 -> TextAlignMode.RIGHT
            else -> TextAlignMode.CENTER
        }
        val x = when (align) {
            TextAlignMode.LEFT -> 0.14f
            TextAlignMode.CENTER -> 0.50f
            TextAlignMode.RIGHT -> 0.86f
        }
        val y = when (code) {
            7, 8, 9 -> 0.12f
            4, 5, 6 -> 0.50f
            else -> 0.86f
        }
        return Triple(align, x, y)
    }
}
