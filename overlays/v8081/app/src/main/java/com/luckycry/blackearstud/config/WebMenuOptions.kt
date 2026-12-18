package com.luckycry.blackearstud.config

import android.content.SharedPreferences

/** A startup-only preference: main and the exact tools process use the same restart contract. */
internal object WebMenuOptions {
    const val KEY_JD_FIRST = "web_menu_jd_first"
    const val KEY_BROWSER_JD_FIRST = "browser_chooser_jd_first"
    const val KEY_COPY_FIRST = "web_menu_copy_first"
    const val JD_PACKAGE = "com.jingdong.app.mall"

    fun jdFirst(preferences: SharedPreferences): Boolean =
        runCatching { preferences.getBoolean(KEY_JD_FIRST, false) }.getOrDefault(false)

    /** Preserve the upgraded grid effect until the independent switch is explicitly saved. */
    fun browserJdFirst(preferences: SharedPreferences): Boolean = runCatching {
        if (preferences.contains(KEY_BROWSER_JD_FIRST)) preferences.getBoolean(KEY_BROWSER_JD_FIRST, false)
        else jdFirst(preferences)
    }.getOrDefault(false)

    fun copyFirst(preferences: SharedPreferences): Boolean =
        runCatching { preferences.getBoolean(KEY_COPY_FIRST, false) }.getOrDefault(false)
}
