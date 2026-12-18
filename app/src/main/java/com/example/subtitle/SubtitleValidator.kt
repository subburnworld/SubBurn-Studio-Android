package com.example.subtitle

import com.example.model.SubtitleEntry
import java.util.UUID

enum class ValidationIssueType {
    MISSING_TEXT,
    INVALID_TIMESTAMP,
    END_BEFORE_START,
    OVERLAPPING_ENTRY,
    TOO_SHORT,
    TOO_LONG
}

data class SubtitleValidationIssue(
    val entryId: String,
    val entryIndex: Int,
    val type: ValidationIssueType,
    val message: String,
)

object SubtitleValidator {

    const val MIN_RECOMMENDED_DURATION_MS = 300L
    const val MAX_RECOMMENDED_DURATION_MS = 12_000L

    fun validate(entries: List<SubtitleEntry>): List<SubtitleValidationIssue> {
        val issues = mutableListOf<SubtitleValidationIssue>()
        val sorted = entries.withIndex().sortedBy { it.value.startMs }

        for (i in sorted.indices) {
            val (origIndex, entry) = sorted[i]
            if (entry.text.isBlank()) {
                issues += SubtitleValidationIssue(
                    entryId = entry.id,
                    entryIndex = origIndex,
                    type = ValidationIssueType.MISSING_TEXT,
                    message = "Entry #${origIndex + 1} has empty subtitle text."
                )
            }
            if (entry.startMs < 0L || entry.endMs < 0L) {
                issues += SubtitleValidationIssue(
                    entryId = entry.id,
                    entryIndex = origIndex,
                    type = ValidationIssueType.INVALID_TIMESTAMP,
                    message = "Entry #${origIndex + 1} has negative timestamps."
                )
            }
            if (entry.endMs <= entry.startMs) {
                issues += SubtitleValidationIssue(
                    entryId = entry.id,
                    entryIndex = origIndex,
                    type = ValidationIssueType.END_BEFORE_START,
                    message = "Entry #${origIndex + 1} ends before or at its start time."
                )
            } else {
                val dur = entry.durationMs
                if (dur < MIN_RECOMMENDED_DURATION_MS) {
                    issues += SubtitleValidationIssue(
                        entryId = entry.id,
                        entryIndex = origIndex,
                        type = ValidationIssueType.TOO_SHORT,
                        message = "Entry #${origIndex + 1} is very short (${dur}ms < ${MIN_RECOMMENDED_DURATION_MS}ms)."
                    )
                } else if (dur > MAX_RECOMMENDED_DURATION_MS) {
                    issues += SubtitleValidationIssue(
                        entryId = entry.id,
                        entryIndex = origIndex,
                        type = ValidationIssueType.TOO_LONG,
                        message = "Entry #${origIndex + 1} is unusually long (${dur / 1000}s > ${MAX_RECOMMENDED_DURATION_MS / 1000}s)."
                    )
                }
            }

            if (i > 0) {
                val prev = sorted[i - 1].value
                if (entry.startMs < prev.endMs) {
                    issues += SubtitleValidationIssue(
                        entryId = entry.id,
                        entryIndex = origIndex,
                        type = ValidationIssueType.OVERLAPPING_ENTRY,
                        message = "Entry #${origIndex + 1} overlaps the previous subtitle by ${prev.endMs - entry.startMs}ms."
                    )
                }
            }
        }
        return issues
    }

    fun shiftAll(entries: List<SubtitleEntry>, deltaMs: Long, maxDurationMs: Long? = null): List<SubtitleEntry> {
        return entries.map { entry ->
            val dur = entry.durationMs.coerceAtLeast(100L)
            val newStart = (entry.startMs + deltaMs).coerceAtLeast(0L)
            val rawEnd = newStart + dur
            val newEnd = if (maxDurationMs != null && maxDurationMs > 0L) {
                rawEnd.coerceAtMost(maxDurationMs)
            } else rawEnd
            entry.copy(startMs = newStart, endMs = newEnd.coerceAtLeast(newStart + 100L))
        }
    }

    fun resolveOverlaps(entries: List<SubtitleEntry>, minGapMs: Long = 20L): List<SubtitleEntry> {
        val sorted = entries.sortedBy { it.startMs }.toMutableList()
        for (i in 0 until sorted.lastIndex) {
            val current = sorted[i]
            val next = sorted[i + 1]
            if (current.endMs > next.startMs - minGapMs) {
                val clampedEnd = (next.startMs - minGapMs).coerceAtLeast(current.startMs + 100L)
                sorted[i] = current.copy(endMs = clampedEnd)
            }
        }
        return sorted
    }

    fun splitEntry(entry: SubtitleEntry, splitAtMs: Long? = null): Pair<SubtitleEntry, SubtitleEntry> {
        val midTime = (splitAtMs ?: ((entry.startMs + entry.endMs) / 2L))
            .coerceIn(entry.startMs + 100L, (entry.endMs - 100L).coerceAtLeast(entry.startMs + 100L))
        val words = entry.text.trim().split(Regex("\\s+"))
        val (firstText, secondText) = if (words.size >= 2) {
            val splitWordIdx = words.size / 2
            words.take(splitWordIdx).joinToString(" ") to words.drop(splitWordIdx).joinToString(" ")
        } else {
            entry.text to entry.text
        }
        val first = entry.copy(endMs = midTime, text = firstText)
        val second = entry.copy(
            id = UUID.randomUUID().toString(),
            startMs = midTime,
            endMs = entry.endMs.coerceAtLeast(midTime + 100L),
            text = secondText,
        )
        return first to second
    }

    fun mergeEntries(first: SubtitleEntry, second: SubtitleEntry): SubtitleEntry {
        val orderedFirst = if (first.startMs <= second.startMs) first else second
        val orderedSecond = if (first.startMs <= second.startMs) second else first
        return orderedFirst.copy(
            endMs = maxOf(orderedFirst.endMs, orderedSecond.endMs),
            text = listOf(orderedFirst.text.trim(), orderedSecond.text.trim())
                .filter { it.isNotEmpty() }
                .joinToString("\n"),
        )
    }

    fun replaceText(
        entries: List<SubtitleEntry>,
        query: String,
        replacement: String,
        ignoreCase: Boolean = true,
        targetIds: Set<String>? = null,
    ): List<SubtitleEntry> {
        if (query.isEmpty()) return entries
        return entries.map { entry ->
            if (targetIds != null && entry.id !in targetIds) return@map entry
            entry.copy(text = entry.text.replace(query, replacement, ignoreCase = ignoreCase))
        }
    }
}
