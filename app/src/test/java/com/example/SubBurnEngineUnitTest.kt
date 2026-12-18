package com.example

import com.example.editor.UndoRedoManager
import com.example.export.BitrateEstimator
import com.example.model.ExportMode
import com.example.model.ExportSettings
import com.example.model.FrameRateOption
import com.example.model.QualityPreset
import com.example.model.ResolutionPreset
import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TimecodeFormatter
import com.example.model.VideoCodecOption
import com.example.model.VideoSourceInfo
import com.example.subtitle.CsvColumnMapping
import com.example.subtitle.SubtitleFormat
import com.example.subtitle.SubtitleParser
import com.example.subtitle.SubtitleValidator
import com.example.subtitle.ValidationIssueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubBurnEngineUnitTest {

    @Test
    fun `timecode formatting and parsing roundtrip`() {
        val ms = 3_723_456L // 01:02:03.456
        val formatted = TimecodeFormatter.formatMillis(ms)
        assertEquals("01:02:03.456", formatted)
        assertEquals(ms, TimecodeFormatter.parseTimecode(formatted))
        assertEquals(ms, TimecodeFormatter.parseTimecode("01:02:03,456"))
        assertEquals(65_500L, TimecodeFormatter.parseTimecode("01:05.500"))
        assertNull(TimecodeFormatter.parseTimecode("-01:00:00.000"))
    }

    @Test
    fun `srt parser and exporter preserve timestamps and bold italic tags`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            <b>Hello</b> World

            2
            00:00:04,000 --> 00:00:06,250
            <i>Second</i> line
        """.trimIndent()

        val result = SubtitleParser.parse(srt, SubtitleFormat.SRT)
        assertEquals(2, result.entries.size)
        assertEquals(1000L, result.entries[0].startMs)
        assertEquals(3500L, result.entries[0].endMs)
        assertEquals("Hello World", result.entries[0].text)
        assertTrue(result.entries[0].styleOverride?.isBold == true)
        assertTrue(result.entries[1].styleOverride?.isItalic == true)

        val exported = SubtitleParser.exportToSrt(result.entries)
        assertTrue(exported.contains("00:00:01,000 --> 00:00:03,500"))
        assertTrue(exported.contains("Second line"))
    }

    @Test
    fun `vtt parser strips metadata and parses cues`() {
        val vtt = """
            WEBVTT

            00:01.000 --> 00:04.200 align:center
            First cue

            00:05.000 --> 00:08.000
            Second cue
        """.trimIndent()

        val result = SubtitleParser.parse(vtt, SubtitleFormat.VTT)
        assertEquals(2, result.entries.size)
        assertEquals(1000L, result.entries[0].startMs)
        assertEquals(4200L, result.entries[0].endMs)
        assertEquals("First cue", result.entries[0].text)
    }

    @Test
    fun `ass parser preserves positioning and flags unsupported karaoke tags`() {
        val ass = """
            [Script Info]
            PlayResX: 1920
            PlayResY: 1080

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, BackColour, Bold, Italic, Outline, Shadow, Alignment
            Style: Default,Inter,48,&H00FFFFFF,&H00000000,&H80000000,-1,0,3,2,2

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:02.50,0:00:05.00,Default,,0,0,0,,{\pos(960,270)\k20}Welcome\NLine 2
        """.trimIndent()

        val result = SubtitleParser.parse(ass, SubtitleFormat.ASS)
        assertEquals(1, result.entries.size)
        val entry = result.entries.first()
        assertEquals(2500L, entry.startMs)
        assertEquals(5000L, entry.endMs)
        assertEquals("Welcome\nLine 2", entry.text)
        assertEquals(0.5f, entry.positionOverrideX ?: 0f, 0.01f)
        assertEquals(0.25f, entry.positionOverrideY ?: 0f, 0.01f)
        assertTrue(result.unsupportedFeatures.any { it.contains("karaoke", ignoreCase = true) })
    }

    @Test
    fun `txt parser supports approximate distribution and flags manual timing`() {
        val txt = "First short line\nSecond much longer subtitle line with more words"
        val res = SubtitleParser.parse(txt, SubtitleFormat.TXT, txtDurationMs = 10_000L, txtAutoDistribute = true)
        assertTrue(res.requiresManualTiming)
        assertEquals(2, res.entries.size)
        assertEquals(0L, res.entries[0].startMs)
        assertEquals(10_000L, res.entries[1].endMs)
    }

    @Test
    fun `csv parser respects custom column mapping and header flag`() {
        val csv = """
            text,start,end
            "Hello, world",00:00:01.000,00:00:03.000
            "Line two",00:00:03.500,00:00:05.000
        """.trimIndent()
        val mapping = CsvColumnMapping(startColumn = 1, endColumn = 2, textColumn = 0, hasHeaderRow = true)
        val res = SubtitleParser.parse(csv, SubtitleFormat.CSV, csvMapping = mapping)
        assertEquals(2, res.entries.size)
        assertEquals("Hello, world", res.entries[0].text)
        assertEquals(1000L, res.entries[0].startMs)
        assertEquals(3000L, res.entries[0].endMs)
    }

    @Test
    fun `validator detects overlaps, empty text, inverted range and resolves overlaps`() {
        val entries = listOf(
            SubtitleEntry("1", 1000L, 4000L, "First"),
            SubtitleEntry("2", 3000L, 5000L, ""),
            SubtitleEntry("3", 6000L, 5500L, "Inverted"),
        )
        val issues = SubtitleValidator.validate(entries)
        assertTrue(issues.any { it.type == ValidationIssueType.OVERLAPPING_ENTRY })
        assertTrue(issues.any { it.type == ValidationIssueType.MISSING_TEXT })
        assertTrue(issues.any { it.type == ValidationIssueType.END_BEFORE_START })

        val fixed = SubtitleValidator.resolveOverlaps(listOf(entries[0], entries[1]))
        assertTrue(fixed[0].endMs <= fixed[1].startMs)
    }

    @Test
    fun `subtitle split, merge, and shift preserve timing integrity`() {
        val entry = SubtitleEntry("a", 1000L, 5000L, "Hello world today tomorrow")
        val (first, second) = SubtitleValidator.splitEntry(entry, 3000L)
        assertEquals(1000L, first.startMs)
        assertEquals(3000L, first.endMs)
        assertEquals(3000L, second.startMs)
        assertEquals(5000L, second.endMs)

        val merged = SubtitleValidator.mergeEntries(first, second)
        assertEquals(1000L, merged.startMs)
        assertEquals(5000L, merged.endMs)

        val shifted = SubtitleValidator.shiftAll(listOf(merged), -1500L)
        assertEquals(0L, shifted.first().startMs)
        assertEquals(4000L, shifted.first().endMs)
    }

    @Test
    fun `undo redo manager restores previous states cleanly`() {
        val manager = UndoRedoManager<String>()
        var state = "v1"
        manager.recordBeforeMutation(state)
        state = "v2"
        manager.recordBeforeMutation(state)
        state = "v3"

        assertTrue(manager.canUndo)
        state = manager.undo(state)!!
        assertEquals("v2", state)
        state = manager.undo(state)!!
        assertEquals("v1", state)
        assertFalse(manager.canUndo)
        assertTrue(manager.canRedo)
        state = manager.redo(state)!!
        assertEquals("v2", state)
    }

    @Test
    fun `bitrate estimator keeps 850MB 1080p video near original size instead of multi-gigabyte bloat`() {
        // 30-minute 1080p30 video at ~3.78 Mbps (~850 MB)
        val source = VideoSourceInfo(
            uriString = "content://test/video.mp4",
            displayName = "lecture.mp4",
            videoCodec = "H.264 (AVC)",
            audioCodec = "AAC",
            width = 1920,
            height = 1080,
            frameRate = 30f,
            durationMs = 1_800_000L, // 30 minutes
            videoBitrateBps = 3_650_000L,
            audioBitrateBps = 128_000L,
            fileSizeBytes = 850_000_000L,
        )

        val originalLikePlan = BitrateEstimator.buildExportPlan(
            source,
            ExportSettings(mode = ExportMode.ORIGINAL_LIKE),
            hevcSupported = true
        )
        assertEquals(1920, originalLikePlan.targetWidth)
        assertEquals(1080, originalLikePlan.targetHeight)
        assertTrue(originalLikePlan.estimatedOutputBytes < 1_100_000_000L)
        assertFalse(originalLikePlan.isSubstantiallyLargerThanSource)

        val compactPlan = BitrateEstimator.buildExportPlan(
            source,
            ExportSettings(mode = ExportMode.SIZE_CONSCIOUS, codec = VideoCodecOption.H265),
            hevcSupported = true
        )
        assertTrue(compactPlan.estimatedOutputBytes < originalLikePlan.estimatedOutputBytes)

        val bloatedAdvancedPlan = BitrateEstimator.buildExportPlan(
            source,
            ExportSettings(
                mode = ExportMode.ADVANCED,
                resolutionPreset = ResolutionPreset.UHD_2160P,
                frameRateOption = FrameRateOption.FPS_60,
                qualityPreset = QualityPreset.MAXIMUM,
                customVideoBitrateKbps = 45_000,
            ),
            hevcSupported = true
        )
        assertTrue(bloatedAdvancedPlan.isSubstantiallyLargerThanSource)
        assertNotNull(bloatedAdvancedPlan.sizeWarning)
    }
}
