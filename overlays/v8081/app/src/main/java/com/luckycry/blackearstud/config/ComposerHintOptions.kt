package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle

/** Custom placeholder shown by the native composer editor before text is entered. */
data class ComposerHintOptions(
    val text: String = DEFAULT_TEXT,
    val color: String = DEFAULT_COLOR
) {
    fun normalized(): ComposerHintOptions? = ComposerHintOptions(
        normalizeText(text) ?: return null,
        ModuleColorOptions.normalizeColor(color) ?: return null
    )

    fun validated() = normalized() != null

    fun preferenceMap(): Map<String, Any> {
        val value = requireNotNull(normalized()) { "Invalid composer hint options" }
        return mapOf(KEY_TEXT to value.text, KEY_COLOR to value.color)
    }

    fun writeTo(bundle: Bundle) {
        val value = requireNotNull(normalized()) { "Invalid composer hint options" }
        bundle.putString(KEY_TEXT, value.text)
        bundle.putString(KEY_COLOR, value.color)
    }

    companion object {
        const val KEY_ENABLED = "composer_hint_customization_enabled"
        const val KEY_TEXT = "composer_hint_text"
        const val KEY_COLOR = "composer_hint_text_color"
        const val DEFAULT_TEXT = "可按住 转文字"
        const val DEFAULT_COLOR = "#BFC7D5"
        val allowedKeys = setOf(KEY_TEXT, KEY_COLOR)

        fun normalizeText(raw: String): String? {
            return raw.takeIf {
                it.trim().isNotEmpty() && it.length <= 48 && it.none(Char::isISOControl)
            }
        }

        @Suppress("DEPRECATION")
        fun fromBundle(bundle: Bundle): ComposerHintOptions {
            fun read(key: String, fallback: String): String = if (!bundle.containsKey(key)) fallback
                else bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid composer hint primitive")
            return ComposerHintOptions(read(KEY_TEXT, DEFAULT_TEXT), read(KEY_COLOR, DEFAULT_COLOR))
        }

        fun fromPreferences(prefs: SharedPreferences?): ComposerHintOptions {
            if (prefs == null) return ComposerHintOptions()
            val text = runCatching { prefs.getString(KEY_TEXT, DEFAULT_TEXT) }.getOrNull()
                ?.let(::normalizeText) ?: DEFAULT_TEXT
            val color = runCatching { prefs.getString(KEY_COLOR, DEFAULT_COLOR) }.getOrNull()
                ?.let(ModuleColorOptions::normalizeColor) ?: DEFAULT_COLOR
            return ComposerHintOptions(text, color)
        }
    }
}
