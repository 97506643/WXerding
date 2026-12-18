package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle

/** Display-only style; saving it never changes the anti-recall master switch. */
data class RecallStyleOptions(
    val textSize: Float = 10f,
    val lightColor: String = "#FF999999",
    val darkColor: String = "#FFAAAAAA"
) {
    fun validated() = textSize.isFinite() && textSize in 8f..20f &&
        listOf(lightColor, darkColor).all { HEX.matches(it) }
    fun preferenceMap(): Map<String, Any> = mapOf(KEY_SIZE to textSize, KEY_LIGHT to lightColor, KEY_DARK to darkColor)
    fun writeTo(bundle: Bundle) {
        bundle.putFloat(KEY_SIZE, textSize)
        bundle.putString(KEY_LIGHT, lightColor)
        bundle.putString(KEY_DARK, darkColor)
    }
    companion object {
        const val KEY_SIZE = "recall_notice_text_size"
        const val KEY_LIGHT = "recall_notice_light_color"
        const val KEY_DARK = "recall_notice_dark_color"
        val allowedKeys = setOf(KEY_SIZE, KEY_LIGHT, KEY_DARK)
        private val HEX = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
        @Suppress("DEPRECATION") fun fromBundle(bundle: Bundle): RecallStyleOptions {
            val defaults = RecallStyleOptions()
            fun color(key: String, fallback: String) = if (!bundle.containsKey(key)) fallback
                else bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid recall color primitive")
            return RecallStyleOptions(
                if (!bundle.containsKey(KEY_SIZE)) defaults.textSize else bundle.get(KEY_SIZE) as? Float
                    ?: throw IllegalArgumentException("Invalid recall size primitive"),
                color(KEY_LIGHT, defaults.lightColor), color(KEY_DARK, defaults.darkColor))
        }
        fun fromPreferences(prefs: SharedPreferences?): RecallStyleOptions {
            if (prefs == null) return RecallStyleOptions()
            return runCatching {
                RecallStyleOptions(prefs.getFloat(KEY_SIZE, 10f),
                    prefs.getString(KEY_LIGHT, "#FF999999") ?: "#FF999999",
                    prefs.getString(KEY_DARK, "#FFAAAAAA") ?: "#FFAAAAAA")
                    .takeIf { it.validated() } ?: RecallStyleOptions()
            }.getOrDefault(RecallStyleOptions())
        }
    }
}
