package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle
import java.util.Locale

/** Module UI only. Two opaque colors are committed together; legacy palettes remain readable. */
data class ModuleColorOptions(val accent: String = "#3480FF", val track: String = "#3480FF") {
    fun validated() = normalizeColor(accent) != null && normalizeColor(track) != null
    fun normalized(): ModuleColorOptions? {
        return ModuleColorOptions(normalizeColor(accent) ?: return null, normalizeColor(track) ?: return null)
    }
    fun preferenceMap(): Map<String, Any> {
        val value = requireNotNull(normalized()) { "Invalid opaque module colors" }
        return mapOf(KEY_ACCENT to value.accent, KEY_TRACK to value.track)
    }
    fun writeTo(bundle: Bundle) {
        val value = requireNotNull(normalized()) { "Invalid opaque module colors" }
        bundle.putString(KEY_ACCENT, value.accent)
        bundle.putString(KEY_TRACK, value.track)
    }
    companion object {
        const val KEY_ACCENT = "module_accent_color"
        const val KEY_TRACK = "module_switch_track_color"
        val allowedKeys = setOf(KEY_ACCENT, KEY_TRACK)
        fun normalizeColor(raw: String): String? {
            val value = raw.trim().uppercase(Locale.ROOT)
            return when {
                Regex("#[0-9A-F]{6}").matches(value) -> value
                Regex("#FF[0-9A-F]{6}").matches(value) -> "#" + value.substring(3)
                else -> null
            }
        }
        @Suppress("DEPRECATION") fun fromBundle(bundle: Bundle): ModuleColorOptions {
            val legacy = (bundle.get(ModuleTheme.KEY) as? String) ?: ModuleTheme.DEFAULT
            val fallback = ModuleTheme.option(legacy).lightAccent
            fun color(key: String) = if (!bundle.containsKey(key)) fallback
                else bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid module color primitive")
            return ModuleColorOptions(color(KEY_ACCENT), color(KEY_TRACK))
        }
        fun fromPreferences(prefs: SharedPreferences?): ModuleColorOptions {
            if (prefs == null) return ModuleColorOptions()
            val legacy = runCatching { prefs.getString(ModuleTheme.KEY, ModuleTheme.DEFAULT) }.getOrNull() ?: ModuleTheme.DEFAULT
            val fallback = ModuleTheme.option(legacy).lightAccent
            fun color(key: String) = runCatching { prefs.getString(key, fallback) }.getOrNull()
                ?.let(::normalizeColor) ?: fallback
            return ModuleColorOptions(color(KEY_ACCENT), color(KEY_TRACK))
        }
    }
}
