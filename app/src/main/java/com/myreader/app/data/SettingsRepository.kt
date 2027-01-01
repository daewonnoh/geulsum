package com.myreader.app.data

import android.content.Context
import com.myreader.app.model.FootnoteMode
import com.myreader.app.model.ReaderThemeMode
import com.myreader.app.model.ReaderViewMode
import com.myreader.app.model.SmartFilterConfig
import com.myreader.app.model.TtsSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("myreader_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _ttsSettings = MutableStateFlow(loadTtsSettings())
    val ttsSettings: StateFlow<TtsSettings> = _ttsSettings.asStateFlow()

    private val _filterConfig = MutableStateFlow(loadFilterConfig())
    val filterConfig: StateFlow<SmartFilterConfig> = _filterConfig.asStateFlow()

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ReaderThemeMode> = _themeMode.asStateFlow()

    private val _fontSizeSp = MutableStateFlow(prefs.getFloat(KEY_FONT_SIZE, 17f))
    val fontSizeSp: StateFlow<Float> = _fontSizeSp.asStateFlow()

    private val _preferredViewMode = MutableStateFlow(loadViewMode())
    val preferredViewMode: StateFlow<ReaderViewMode> = _preferredViewMode.asStateFlow()

    private val _hasSeenOnboarding = MutableStateFlow(prefs.getBoolean(KEY_HAS_SEEN_ONBOARDING, false))
    val hasSeenOnboarding: StateFlow<Boolean> = _hasSeenOnboarding.asStateFlow()

    private val _dismissedReadingTip = MutableStateFlow(prefs.getBoolean(KEY_DISMISSED_READING_TIP, false))
    val dismissedReadingTip: StateFlow<Boolean> = _dismissedReadingTip.asStateFlow()

    private val _dismissedFormatTip = MutableStateFlow(prefs.getBoolean(KEY_DISMISSED_FORMAT_TIP, false))
    val dismissedFormatTip: StateFlow<Boolean> = _dismissedFormatTip.asStateFlow()

    fun setHasSeenOnboarding(seen: Boolean) {
        _hasSeenOnboarding.value = seen
        prefs.edit().putBoolean(KEY_HAS_SEEN_ONBOARDING, seen).apply()
    }

    fun dismissReadingTip() {
        _dismissedReadingTip.value = true
        prefs.edit().putBoolean(KEY_DISMISSED_READING_TIP, true).apply()
    }

    fun dismissFormatTip() {
        _dismissedFormatTip.value = true
        prefs.edit().putBoolean(KEY_DISMISSED_FORMAT_TIP, true).apply()
    }

    fun restoreAllLibraryTips() {
        _dismissedReadingTip.value = false
        _dismissedFormatTip.value = false
        prefs.edit()
            .putBoolean(KEY_DISMISSED_READING_TIP, false)
            .putBoolean(KEY_DISMISSED_FORMAT_TIP, false)
            .apply()
    }

    fun updateTtsSettings(transform: (TtsSettings) -> TtsSettings) {
        val updated = transform(_ttsSettings.value)
        _ttsSettings.value = updated
        prefs.edit().putString(KEY_TTS_SETTINGS, json.encodeToString(updated)).apply()
    }

    fun updateFootnoteMode(mode: FootnoteMode) {
        updateTtsSettings { it.copy(footnoteMode = mode) }
    }

    fun updateFilterConfig(transform: (SmartFilterConfig) -> SmartFilterConfig) {
        val updated = transform(_filterConfig.value)
        _filterConfig.value = updated
        prefs.edit().putString(KEY_FILTER_CONFIG, json.encodeToString(updated)).apply()
    }

    fun setThemeMode(mode: ReaderThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun cycleThemeMode() {
        val modes = ReaderThemeMode.entries
        val next = modes[(modes.indexOf(_themeMode.value) + 1) % modes.size]
        setThemeMode(next)
    }

    fun setFontSizeSp(size: Float) {
        val clamped = size.coerceIn(13f, 26f)
        _fontSizeSp.value = clamped
        prefs.edit().putFloat(KEY_FONT_SIZE, clamped).apply()
    }

    fun setPreferredViewMode(mode: ReaderViewMode) {
        _preferredViewMode.value = mode
        prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
    }

    fun getSkippedUpdateTag(): String? {
        return prefs.getString(KEY_SKIPPED_UPDATE_TAG, null)
    }

    fun setSkippedUpdateTag(tag: String?) {
        prefs.edit().apply {
            if (tag.isNullOrBlank()) remove(KEY_SKIPPED_UPDATE_TAG)
            else putString(KEY_SKIPPED_UPDATE_TAG, tag)
        }.apply()
    }

    fun getLastUpdateCheckEpochMs(): Long {
        return prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
    }

    fun setLastUpdateCheckEpochMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, epochMs).apply()
    }

    fun isUpdateSnoozed(tag: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val snoozedTag = prefs.getString(KEY_SNOOZED_UPDATE_TAG, null) ?: return false
        val untilMs = prefs.getLong(KEY_SNOOZED_UNTIL_MS, 0L)
        return snoozedTag == tag && nowMs < untilMs
    }

    fun snoozeUpdate(tag: String, durationMs: Long, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_SNOOZED_UPDATE_TAG, tag)
            .putLong(KEY_SNOOZED_UNTIL_MS, nowMs + durationMs)
            .apply()
    }

    fun clearSnoozedUpdate() {
        prefs.edit()
            .remove(KEY_SNOOZED_UPDATE_TAG)
            .remove(KEY_SNOOZED_UNTIL_MS)
            .apply()
    }

    private fun loadTtsSettings(): TtsSettings {
        val raw = prefs.getString(KEY_TTS_SETTINGS, null) ?: return TtsSettings()
        return runCatching { json.decodeFromString<TtsSettings>(raw) }.getOrDefault(TtsSettings())
    }

    private fun loadFilterConfig(): SmartFilterConfig {
        val raw = prefs.getString(KEY_FILTER_CONFIG, null) ?: return SmartFilterConfig()
        return runCatching { json.decodeFromString<SmartFilterConfig>(raw) }.getOrDefault(SmartFilterConfig())
    }

    private fun loadThemeMode(): ReaderThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, null) ?: return ReaderThemeMode.LIGHT
        return runCatching { ReaderThemeMode.valueOf(raw) }.getOrDefault(ReaderThemeMode.LIGHT)
    }

    private fun loadViewMode(): ReaderViewMode {
        val raw = prefs.getString(KEY_VIEW_MODE, null) ?: return ReaderViewMode.ORIGINAL
        return runCatching { ReaderViewMode.valueOf(raw) }.getOrDefault(ReaderViewMode.ORIGINAL)
    }

    companion object {
        private const val KEY_TTS_SETTINGS = "tts_settings_json"
        private const val KEY_FILTER_CONFIG = "filter_config_json"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_FONT_SIZE = "font_size_sp"
        private const val KEY_VIEW_MODE = "preferred_view_mode"
        private const val KEY_SKIPPED_UPDATE_TAG = "skipped_update_tag"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_epoch_ms"
        private const val KEY_SNOOZED_UPDATE_TAG = "snoozed_update_tag"
        private const val KEY_SNOOZED_UNTIL_MS = "snoozed_update_until_epoch_ms"
        private const val KEY_HAS_SEEN_ONBOARDING = "has_seen_onboarding"
        private const val KEY_DISMISSED_READING_TIP = "dismissed_reading_tip"
        private const val KEY_DISMISSED_FORMAT_TIP = "dismissed_format_tip"
    }
}
