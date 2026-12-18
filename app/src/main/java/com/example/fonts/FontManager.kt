package com.example.fonts

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class StudioFont(
    val id: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val resId: Int? = null,
    val filePath: String? = null,
    val scriptHint: String = "Latin / Multi",
)

class FontManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fontsDir: File by lazy { File(context.filesDir, "fonts").apply { mkdirs() } }
    private val indexFile: File by lazy { File(fontsDir, "custom_fonts.json") }

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    private val builtInFonts: List<StudioFont> = listOf(
        StudioFont("builtin:inter", "Inter", true, R.font.inter, scriptHint = "Latin / UI"),
        StudioFont("builtin:plus_jakarta_sans", "Plus Jakarta Sans", true, R.font.plus_jakarta_sans, scriptHint = "Display / Sans"),
        StudioFont("builtin:oswald", "Oswald Condensed", true, R.font.oswald, scriptHint = "Cinema Bold"),
        StudioFont("builtin:playfair_display", "Playfair Display", true, R.font.playfair_display, scriptHint = "Editorial Serif"),
        StudioFont("builtin:jetbrains_mono", "JetBrains Mono", true, R.font.jetbrains_mono, scriptHint = "Monospace"),
        StudioFont("builtin:noto_sans_bengali", "Noto Sans Bengali", true, R.font.noto_sans_bengali, scriptHint = "বাংলা / Bengali"),
        StudioFont("builtin:noto_sans_jp", "Noto Sans JP", true, R.font.noto_sans_jp, scriptHint = "日本語 / CJK"),
        StudioFont("builtin:noto_sans_kr", "Noto Sans KR", true, R.font.noto_sans_kr, scriptHint = "한국어 / Hangul"),
        StudioFont("builtin:system_sans", "System Sans", true, null, scriptHint = "Device Fallback"),
        StudioFont("builtin:system_serif", "System Serif", true, null, scriptHint = "Device Serif"),
        StudioFont("builtin:system_mono", "System Mono", true, null, scriptHint = "Device Mono"),
    )

    private val _fonts = MutableStateFlow(builtInFonts)
    val fonts: StateFlow<List<StudioFont>> = _fonts.asStateFlow()

    @Volatile
    private var loadedCustomFonts = false

    suspend fun ensureLoaded() {
        if (loadedCustomFonts) return
        withContext(Dispatchers.IO) {
            val custom = readCustomIndex().filter { it.filePath != null && File(it.filePath).exists() }
            _fonts.value = builtInFonts + custom
            loadedCustomFonts = true
        }
    }

    suspend fun importFont(uri: Uri): Result<StudioFont> = withContext(Dispatchers.IO) {
        ensureLoaded()
        runCatching {
            val displayName = resolveFileName(uri) ?: "Custom Font"
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in listOf("ttf", "otf")) {
                error("Unsupported font file '$displayName'. Only .ttf and .otf fonts are supported.")
            }

            val destFile = File(fontsDir, "font_${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("Could not read selected font file.")

            if (!isValidFontHeader(destFile)) {
                destFile.delete()
                error("File '$displayName' does not have a valid TrueType/OpenType header.")
            }

            val testTypeface = runCatching { Typeface.createFromFile(destFile) }.getOrNull()
            if (testTypeface == null) {
                destFile.delete()
                error("Android could not parse font '$displayName'.")
            }

            val cleanName = displayName.substringBeforeLast('.').replace('_', ' ').trim()
                .ifBlank { "Imported Font" }
            val newFont = StudioFont(
                id = "custom:${UUID.randomUUID()}",
                displayName = cleanName,
                isBuiltIn = false,
                resId = null,
                filePath = destFile.absolutePath,
                scriptHint = ext.uppercase(),
            )
            val custom = (readCustomIndex().filter { it.filePath != null && File(it.filePath).exists() } + newFont)
            writeCustomIndex(custom)
            _fonts.value = builtInFonts + custom
            newFont
        }
    }

    suspend fun deleteImportedFont(fontId: String): Boolean = withContext(Dispatchers.IO) {
        ensureLoaded()
        val currentCustom = readCustomIndex()
        val target = currentCustom.firstOrNull { it.id == fontId } ?: return@withContext false
        target.filePath?.let { File(it).delete() }
        val updated = currentCustom.filterNot { it.id == fontId }
        writeCustomIndex(updated)
        typefaceCache.keys.filter { it.startsWith(fontId) }.forEach { typefaceCache.remove(it) }
        _fonts.value = builtInFonts + updated
        true
    }

    fun getFontById(fontId: String): StudioFont {
        return _fonts.value.firstOrNull { it.id == fontId } ?: builtInFonts.first()
    }

    fun getTypeface(fontId: String, bold: Boolean = false, italic: Boolean = false, sampleText: String = ""): Typeface {
        val font = getFontById(fontId)
        val styleInt = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val cacheKey = "${font.id}|$styleInt"
        val primary = typefaceCache.getOrPut(cacheKey) {
            buildFallbackAwareTypeface(font, styleInt)
        }

        // On API < 29 or when custom font lacks Bengali/CJK glyphs, switch to the appropriate bundled Unicode fallback
        if (sampleText.isNotEmpty() && !canRenderSample(primary, sampleText)) {
            val fallbackId = detectScriptFallbackFontId(sampleText)
            if (fallbackId != null && fallbackId != font.id) {
                return getTypeface(fallbackId, bold, italic, "")
            }
        }
        return primary
    }

    private fun buildFallbackAwareTypeface(font: StudioFont, styleInt: Int): Typeface {
        val base = loadRawTypeface(font)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val primaryFamily = when {
                    font.filePath != null && File(font.filePath).exists() ->
                        FontFamily.Builder(Font.Builder(File(font.filePath)).build()).build()
                    font.resId != null ->
                        FontFamily.Builder(Font.Builder(context.resources, font.resId).build()).build()
                    else -> null
                }
                if (primaryFamily != null) {
                    val builder = Typeface.CustomFallbackBuilder(primaryFamily)
                    val fallbackResIds = listOf(
                        R.font.inter,
                        R.font.noto_sans_bengali,
                        R.font.noto_sans_jp,
                        R.font.noto_sans_kr,
                    ).filter { it != font.resId }
                    for (resId in fallbackResIds) {
                        runCatching {
                            FontFamily.Builder(Font.Builder(context.resources, resId).build()).build()
                        }.getOrNull()?.let { builder.addCustomFallback(it) }
                    }
                    val built = builder.setSystemFallback("sans-serif").build()
                    return Typeface.create(built, styleInt)
                }
            } catch (_: Throwable) {
                // Fall back to standard Typeface creation below
            }
        }
        return Typeface.create(base, styleInt)
    }

    private fun loadRawTypeface(font: StudioFont): Typeface {
        return when {
            font.filePath != null && File(font.filePath).exists() ->
                runCatching { Typeface.createFromFile(font.filePath) }.getOrDefault(Typeface.SANS_SERIF)
            font.resId != null ->
                runCatching { ResourcesCompat.getFont(context, font.resId) }.getOrNull() ?: Typeface.SANS_SERIF
            font.id == "builtin:system_serif" -> Typeface.SERIF
            font.id == "builtin:system_mono" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
    }

    private fun canRenderSample(typeface: Typeface, text: String): Boolean {
        val paint = Paint().apply { this.typeface = typeface }
        for (cp in text.codePoints().toArray()) {
            if (Character.isWhitespace(cp) || Character.isISOControl(cp)) continue
            val str = String(Character.toChars(cp))
            if (!paint.hasGlyph(str)) return false
        }
        return true
    }

    private fun detectScriptFallbackFontId(text: String): String? {
        for (cp in text.codePoints().toArray()) {
            val block = Character.UnicodeBlock.of(cp)
            when (block) {
                Character.UnicodeBlock.BENGALI -> return "builtin:noto_sans_bengali"
                Character.UnicodeBlock.HIRAGANA,
                Character.UnicodeBlock.KATAKANA -> return "builtin:noto_sans_jp"
                Character.UnicodeBlock.HANGUL_SYLLABLES,
                Character.UnicodeBlock.HANGUL_JAMO,
                Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO -> return "builtin:noto_sans_kr"
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A -> return "builtin:noto_sans_jp"
                else -> {}
            }
        }
        return null
    }

    private fun isValidFontHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 12) return false
        val header = ByteArray(4)
        file.inputStream().use { it.read(header) }
        val tag = String(header, Charsets.US_ASCII)
        val isTtf = (header[0].toInt() == 0 && header[1].toInt() == 1 && header[2].toInt() == 0 && header[3].toInt() == 0)
        return isTtf || tag == "OTTO" || tag == "true" || tag == "typ1" || tag == "ttcf"
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun readCustomIndex(): List<StudioFont> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<StudioFont>>(indexFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeCustomIndex(list: List<StudioFont>) {
        indexFile.writeText(json.encodeToString(list))
    }
}
