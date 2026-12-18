package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExportMode
import com.example.model.ExportSettings
import com.example.model.SubtitleStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "subburn_preferences")

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AppLanguage(val tag: String, val displayName: String) {
    ENGLISH("en", "English"),
    BENGALI("bn", "বাংলা (Bengali)"),
    CHINESE("zh-CN", "简体中文 (Chinese)"),
    JAPANESE("ja", "日本語 (Japanese)"),
    KOREAN("ko", "한국어 (Korean)"),
}

data class StudioPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val defaultSubtitleStyle: SubtitleStyle = SubtitleStyle(),
    val defaultExportSettings: ExportSettings = ExportSettings(mode = ExportMode.ORIGINAL_LIKE),
    val recentColorsArgb: List<Long> = listOf(
        0xFFFFFFFFL,
        0xFFFFD54FL,
        0xFF4C8DFFL,
        0xFF34D399L,
        0xFFF87171L,
        0xFF000000L,
    ),
    val favoriteFontIds: Set<String> = setOf("builtin:inter", "builtin:oswald"),
)

class PreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val DEFAULT_SUBTITLE_STYLE = stringPreferencesKey("default_subtitle_style")
        val DEFAULT_EXPORT_SETTINGS = stringPreferencesKey("default_export_settings")
        val RECENT_COLORS = stringPreferencesKey("recent_colors")
        val FAVORITE_FONTS = stringPreferencesKey("favorite_fonts")
    }

    val preferencesFlow: Flow<StudioPreferences> = context.studioDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.DARK

        val lang = prefs[Keys.APP_LANGUAGE]?.let { tag ->
            AppLanguage.entries.firstOrNull { it.tag == tag }
        } ?: AppLanguage.ENGLISH

        val subtitleStyle = prefs[Keys.DEFAULT_SUBTITLE_STYLE]?.let {
            runCatching { json.decodeFromString<SubtitleStyle>(it) }.getOrNull()
        } ?: SubtitleStyle()

        val exportSettings = prefs[Keys.DEFAULT_EXPORT_SETTINGS]?.let {
            runCatching { json.decodeFromString<ExportSettings>(it) }.getOrNull()
        } ?: ExportSettings()

        val colors = prefs[Keys.RECENT_COLORS]?.let {
            runCatching { json.decodeFromString<List<Long>>(it) }.getOrNull()
        } ?: StudioPreferences().recentColorsArgb

        val favFonts = prefs[Keys.FAVORITE_FONTS]?.let {
            runCatching { json.decodeFromString<Set<String>>(it) }.getOrNull()
        } ?: StudioPreferences().favoriteFontIds

        StudioPreferences(
            themeMode = theme,
            appLanguage = lang,
            defaultSubtitleStyle = subtitleStyle,
            defaultExportSettings = exportSettings,
            recentColorsArgb = colors,
            favoriteFontIds = favFonts,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.studioDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.studioDataStore.edit { it[Keys.APP_LANGUAGE] = language.tag }
    }

    suspend fun setDefaultSubtitleStyle(style: SubtitleStyle) {
        context.studioDataStore.edit {
            it[Keys.DEFAULT_SUBTITLE_STYLE] = json.encodeToString(style)
        }
    }

    suspend fun setDefaultExportSettings(settings: ExportSettings) {
        context.studioDataStore.edit {
            it[Keys.DEFAULT_EXPORT_SETTINGS] = json.encodeToString(settings)
        }
    }

    suspend fun pushRecentColor(argb: Long) {
        context.studioDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_COLORS]?.let {
                runCatching { json.decodeFromString<List<Long>>(it) }.getOrNull()
            } ?: StudioPreferences().recentColorsArgb
            val updated = (listOf(argb) + current.filterNot { it == argb }).take(10)
            prefs[Keys.RECENT_COLORS] = json.encodeToString(updated)
        }
    }

    suspend fun toggleFavoriteFont(fontId: String) {
        context.studioDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_FONTS]?.let {
                runCatching { json.decodeFromString<Set<String>>(it) }.getOrNull()
            } ?: StudioPreferences().favoriteFontIds
            val updated = if (fontId in current) current - fontId else current + fontId
            prefs[Keys.FAVORITE_FONTS] = json.encodeToString(updated)
        }
    }
}
