package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle

/** Display-only style; saving it never changes the anti-recall master switch. */
data class RecallStyleOptions(
    val textSize: Float = 10f,
    val lightColor: String = "#FF999999",
    val darkColor: String = "#FFAAAAAA",
    val noticeText: String = DEFAULT_NOTICE
) {
    fun validated() = textSize.isFinite() && textSize in 8f..20f &&
        listOf(lightColor, darkColor).all { HEX.matches(it) } && validNotice(noticeText)
    fun formatNotice(actor: String): String = noticeText.replace("{昵称}", actor.take(80))
    fun preferenceMap(): Map<String, Any> = mapOf(KEY_SIZE to textSize, KEY_LIGHT to lightColor,
        KEY_DARK to darkColor, KEY_NOTICE to noticeText)
    fun writeTo(bundle: Bundle) {
        bundle.putFloat(KEY_SIZE, textSize)
        bundle.putString(KEY_LIGHT, lightColor)
        bundle.putString(KEY_DARK, darkColor)
        bundle.putString(KEY_NOTICE, noticeText)
    }
    companion object {
        const val KEY_SIZE = "recall_notice_text_size"
        const val KEY_LIGHT = "recall_notice_light_color"
        const val KEY_DARK = "recall_notice_dark_color"
        const val KEY_NOTICE = "recall_notice_custom_text"
        const val DEFAULT_NOTICE = "{昵称}撤回了这条消息"
        val allowedKeys = setOf(KEY_SIZE, KEY_LIGHT, KEY_DARK, KEY_NOTICE)
        private val HEX = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
        fun validNotice(value: String) = value.isNotBlank() && value.length <= 160 && value.none { it.isISOControl() }
        @Suppress("DEPRECATION") fun fromBundle(bundle: Bundle): RecallStyleOptions {
            val defaults = RecallStyleOptions()
            fun color(key: String, fallback: String) = if (!bundle.containsKey(key)) fallback
                else bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid recall color primitive")
            return RecallStyleOptions(
                if (!bundle.containsKey(KEY_SIZE)) defaults.textSize else bundle.get(KEY_SIZE) as? Float
                    ?: throw IllegalArgumentException("Invalid recall size primitive"),
                color(KEY_LIGHT, defaults.lightColor), color(KEY_DARK, defaults.darkColor),
                color(KEY_NOTICE, defaults.noticeText))
        }
        fun fromPreferences(prefs: SharedPreferences?): RecallStyleOptions {
            if (prefs == null) return RecallStyleOptions()
            val defaults = RecallStyleOptions()
            val notice = runCatching { prefs.getString(KEY_NOTICE, DEFAULT_NOTICE) }.getOrNull()
                ?.takeIf(::validNotice) ?: DEFAULT_NOTICE
            // RC34 validates the three style fields together. Keep the notice independent.
            return runCatching {
                RecallStyleOptions(prefs.getFloat(KEY_SIZE, defaults.textSize),
                    prefs.getString(KEY_LIGHT, defaults.lightColor) ?: defaults.lightColor,
                    prefs.getString(KEY_DARK, defaults.darkColor) ?: defaults.darkColor, notice)
            }.getOrNull()?.takeIf { it.validated() } ?: defaults.copy(noticeText = notice)
        }
    }
}
