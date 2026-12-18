package com.luckycry.blackearstud.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Validates and formats the native contact timestamp; never substitutes chat history or now. */
internal object FriendAddedTimeRules {
    const val UNKNOWN = "未知"
    fun ordinaryUsername(value: String?): Boolean = value != null && value.length in 1..256 &&
        value.isNotBlank() && !value.startsWith("gh_") && value.all {
            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-."
        }

    /** Same second-resolution display and zone as the inspected reference feature. */
    fun display(seconds: Long?, nowMillis: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")): String {
        if (seconds == null || seconds < MIN_SECONDS || nowMillis <= 0 || seconds > nowMillis / 1000L) return UNKNOWN
        if (seconds > Long.MAX_VALUE / 1000L) return UNKNOWN
        return runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply { timeZone = zone }.format(Date(seconds * 1000L)) }
            .getOrDefault(UNKNOWN)
    }
    private const val MIN_SECONDS = 1_293_753_600L // 2011-01-01 UTC; reject absent/corrupt values.
}
