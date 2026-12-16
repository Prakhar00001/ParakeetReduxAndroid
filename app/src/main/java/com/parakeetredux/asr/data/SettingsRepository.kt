package com.parakeetredux.asr.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.parakeetredux.asr.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "parakeet_settings")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val transcriptFontSizeSp: Int = 18,
    val cpuThreads: Int = 4,
    val defaultExportFormat: String = "TXT"
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TRANSCRIPT_FONT_SIZE = intPreferencesKey("transcript_font_size")
        val CPU_THREADS = intPreferencesKey("cpu_threads")
        val EXPORT_FORMAT = stringPreferencesKey("export_format")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
        val theme = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.LIGHT)
        val fontSize = (prefs[Keys.TRANSCRIPT_FONT_SIZE] ?: 18).coerceIn(16, 28)
        val threads = (prefs[Keys.CPU_THREADS] ?: defaultCpuThreads()).coerceIn(1, 8)
        val exportFmt = prefs[Keys.EXPORT_FORMAT] ?: "TXT"
        UserSettings(
            themeMode = theme,
            transcriptFontSizeSp = fontSize,
            cpuThreads = threads,
            defaultExportFormat = exportFmt
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setTranscriptFontSize(sizeSp: Int) {
        context.settingsDataStore.edit { it[Keys.TRANSCRIPT_FONT_SIZE] = sizeSp.coerceIn(16, 28) }
    }

    suspend fun setCpuThreads(threads: Int) {
        context.settingsDataStore.edit { it[Keys.CPU_THREADS] = threads.coerceIn(1, 8) }
    }

    suspend fun setDefaultExportFormat(format: String) {
        context.settingsDataStore.edit { it[Keys.EXPORT_FORMAT] = format }
    }

    private fun defaultCpuThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return cores.coerceIn(2, 6)
    }
}
