package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle
import java.util.Locale

/** Snapshot of the three independently editable colors, with legacy palette fallbacks. */
data class ModuleColorOptions(
    val accent: String = DEFAULT_ACCENT,
    val track: String = "#3480FF",
    val composerCapsule: String = DEFAULT_COMPOSER_CAPSULE
) {
    fun validated() = normalizeColor(accent) != null && normalizeColor(track) != null &&
        normalizeColor(composerCapsule) != null

    fun normalized(): ModuleColorOptions? {
        return ModuleColorOptions(
            normalizeColor(accent) ?: return null,
            normalizeColor(track) ?: return null,
            normalizeColor(composerCapsule) ?: return null
        )
    }

    fun preferenceMap(): Map<String, Any> {
        val value = requireNotNull(normalized()) { "Invalid opaque module colors" }
        return mapOf(
            KEY_ACCENT to value.accent,
            KEY_TRACK to value.track,
            KEY_COMPOSER_CAPSULE to value.composerCapsule
        )
    }

    fun writeTo(bundle: Bundle) {
        val value = requireNotNull(normalized()) { "Invalid opaque module colors" }
        bundle.putString(KEY_ACCENT, value.accent)
        bundle.putString(KEY_TRACK, value.track)
        bundle.putString(KEY_COMPOSER_CAPSULE, value.composerCapsule)
    }

    companion object {
        const val KEY_ACCENT = "module_accent_color"
        const val DEFAULT_ACCENT = "#1D1B20"
        const val KEY_TRACK = "module_switch_track_color"
        const val KEY_NAV_GLASS = "module_nav_liquid_glass_enabled"
        const val KEY_COMPOSER_CAPSULE = "composer_capsule_color"
        const val DEFAULT_COMPOSER_CAPSULE = "#BFC7D5"
        val allowedKeys = setOf(KEY_ACCENT, KEY_TRACK, KEY_COMPOSER_CAPSULE)

        fun normalizeColor(raw: String): String? {
            val value = raw.trim().uppercase(Locale.ROOT)
            return when {
                Regex("#[0-9A-F]{6}").matches(value) -> value
                Regex("#FF[0-9A-F]{6}").matches(value) -> "#" + value.substring(3)
                else -> null
            }
        }

        @Suppress("DEPRECATION")
        fun fromBundle(bundle: Bundle): ModuleColorOptions {
            val legacy = bundle.get(ModuleTheme.KEY) as? String
            val themeFallback = ModuleTheme.option(legacy ?: ModuleTheme.DEFAULT).lightAccent
            val accentFallback = if (legacy == null || legacy == ModuleTheme.DEFAULT) DEFAULT_ACCENT else themeFallback
            fun legacyColor(key: String, fallback: String) = if (!bundle.containsKey(key)) fallback
                else bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid module color primitive")
            val composerCapsule = if (!bundle.containsKey(KEY_COMPOSER_CAPSULE)) DEFAULT_COMPOSER_CAPSULE
                else bundle.get(KEY_COMPOSER_CAPSULE) as? String
                    ?: throw IllegalArgumentException("Invalid module color primitive")
            return ModuleColorOptions(
                legacyColor(KEY_ACCENT, accentFallback), legacyColor(KEY_TRACK, themeFallback), composerCapsule
            )
        }

        fun fromPreferences(prefs: SharedPreferences?): ModuleColorOptions {
            if (prefs == null) return ModuleColorOptions()
            val legacy = runCatching { prefs.getString(ModuleTheme.KEY, null) }.getOrNull()
            val themeFallback = ModuleTheme.option(legacy ?: ModuleTheme.DEFAULT).lightAccent
            val accentFallback = if (legacy == null || legacy == ModuleTheme.DEFAULT) DEFAULT_ACCENT else themeFallback
            fun legacyColor(key: String, fallback: String) = runCatching { prefs.getString(key, fallback) }.getOrNull()
                ?.let(::normalizeColor) ?: fallback
            val composerCapsule = runCatching {
                prefs.getString(KEY_COMPOSER_CAPSULE, DEFAULT_COMPOSER_CAPSULE)
            }.getOrNull()?.let(::normalizeColor) ?: DEFAULT_COMPOSER_CAPSULE
            return ModuleColorOptions(
                legacyColor(KEY_ACCENT, accentFallback), legacyColor(KEY_TRACK, themeFallback), composerCapsule
            )
        }
    }
}
