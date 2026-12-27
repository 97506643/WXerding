package com.luckycry.blackearstud.config

import android.content.SharedPreferences

/**
 * WeKit-style "液态玻璃效果" switches ported into BlackEarStud.
 * Every flag is independent; the host runtime reads them live through [SharedPreferences].
 */
data class LiquidGlassOptions(
    val master: Boolean = false,
    val titleBar: Boolean = false,
    val inputBox: Boolean = false,
    val home: Boolean = false,
    val bottomBarIos: Boolean = false,
    val standardDialog: Boolean = false,
    val standardPage: Boolean = false,
    val standardSwitch: Boolean = false
) {
    fun preferenceMap(): Map<String, Any> = mapOf(
        KEY_MASTER to master,
        KEY_TITLE_BAR to titleBar,
        KEY_INPUT_BOX to inputBox,
        KEY_HOME to home,
        KEY_BOTTOM_BAR_IOS to bottomBarIos,
        KEY_STANDARD_DIALOG to standardDialog,
        KEY_STANDARD_PAGE to standardPage,
        KEY_STANDARD_SWITCH to standardSwitch
    )

    companion object {
        const val KEY_MASTER = "liquid_glass_effects_enabled"
        const val KEY_TITLE_BAR = "liquid_glass_title_bar"
        const val KEY_INPUT_BOX = "liquid_glass_input_box"
        const val KEY_HOME = "liquid_glass_home"
        const val KEY_BOTTOM_BAR_IOS = "liquid_glass_bottom_bar_ios"
        const val KEY_STANDARD_DIALOG = "liquid_glass_standard_dialog"
        const val KEY_STANDARD_PAGE = "liquid_glass_standard_page"
        const val KEY_STANDARD_SWITCH = "liquid_glass_standard_switch"
        val allowedKeys = setOf(
            KEY_MASTER, KEY_TITLE_BAR, KEY_INPUT_BOX, KEY_HOME, KEY_BOTTOM_BAR_IOS,
            KEY_STANDARD_DIALOG, KEY_STANDARD_PAGE, KEY_STANDARD_SWITCH
        )

        fun fromBundle(bundle: android.os.Bundle): LiquidGlassOptions = LiquidGlassOptions(
            bundle.getBoolean(KEY_MASTER, false), bundle.getBoolean(KEY_TITLE_BAR, false),
            bundle.getBoolean(KEY_INPUT_BOX, false), bundle.getBoolean(KEY_HOME, false),
            bundle.getBoolean(KEY_BOTTOM_BAR_IOS, false), bundle.getBoolean(KEY_STANDARD_DIALOG, false),
            bundle.getBoolean(KEY_STANDARD_PAGE, false), bundle.getBoolean(KEY_STANDARD_SWITCH, false)
        )

        fun fromPreferences(prefs: SharedPreferences?): LiquidGlassOptions {
            if (prefs == null) return LiquidGlassOptions()
            fun read(key: String) = runCatching { prefs.getBoolean(key, false) }.getOrDefault(false)
            return LiquidGlassOptions(
                read(KEY_MASTER), read(KEY_TITLE_BAR), read(KEY_INPUT_BOX), read(KEY_HOME),
                read(KEY_BOTTOM_BAR_IOS), read(KEY_STANDARD_DIALOG), read(KEY_STANDARD_PAGE),
                read(KEY_STANDARD_SWITCH)
            )
        }
    }
}
