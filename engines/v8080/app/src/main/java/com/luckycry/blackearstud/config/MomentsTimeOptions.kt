package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle
import java.util.Locale

/** Independent confirmed-preference keys; no module accent/theme coupling. */
internal object MomentsTimeOptions {
    const val KEY_ENABLED = "moments_detailed_time_enabled"
    const val KEY_LIGHT = "moments_time_light_color"
    const val KEY_DARK = "moments_time_dark_color"
    const val DEFAULT_LIGHT = "#737373"
    const val DEFAULT_DARK = "#AAAAAA"
    val allowedColorKeys = setOf(KEY_LIGHT, KEY_DARK)

    fun normalizeColor(value: String?): String? {
        if (value == null) return null
        val color = value.uppercase(Locale.ROOT)
        return when {
            color.matches(Regex("#[0-9A-F]{6}")) -> color
            color.matches(Regex("#FF[0-9A-F]{6}")) -> "#" + color.substring(3)
            else -> null
        }
    }
    fun validColor(value: String?): Boolean = normalizeColor(value) != null
    fun enabled(prefs: SharedPreferences?): Boolean = runCatching {
        prefs?.getBoolean(KEY_ENABLED, false) == true
    }.getOrDefault(false)
    private fun color(prefs: SharedPreferences?, key: String, default: String): String = runCatching {
        normalizeColor(prefs?.getString(key, default)) ?: default
    }.getOrDefault(default)
    fun lightColor(prefs: SharedPreferences?): String = color(prefs, KEY_LIGHT, DEFAULT_LIGHT)
    fun darkColor(prefs: SharedPreferences?): String = color(prefs, KEY_DARK, DEFAULT_DARK)
    fun writeTo(bundle: Bundle, prefs: SharedPreferences?) {
        bundle.putBoolean(KEY_ENABLED, enabled(prefs))
        bundle.putString(KEY_LIGHT, lightColor(prefs))
        bundle.putString(KEY_DARK, darkColor(prefs))
    }
}
