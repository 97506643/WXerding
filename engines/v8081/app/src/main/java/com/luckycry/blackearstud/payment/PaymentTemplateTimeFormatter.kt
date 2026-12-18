/*
 * Adapted from Hchat alt-entry, commit b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors. MIT License.
 * Copyright and permission notice: see repository LICENSE-HCHAT-MIT.
 * BlackEarStud adaptations: namespace and explicitly injected confirmed preferences.
 */
package com.luckycry.blackearstud.payment

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PaymentTemplateTimeFormatter {
    const val DEFAULT_PATTERN = "yyyy-MM-dd HH:mm:ss"

    fun normalizePattern(value: String?): String {
        return value.orEmpty().trim().ifBlank { DEFAULT_PATTERN }
    }

    fun isValidPattern(value: String?): Boolean {
        return runCatching {
            SimpleDateFormat(normalizePattern(value), Locale.CHINA)
        }.isSuccess
    }

    fun format(pattern: String?, timestamp: Long): String {
        val date = Date(timestamp)
        return runCatching {
            SimpleDateFormat(normalizePattern(pattern), Locale.CHINA).format(date)
        }.getOrElse {
            SimpleDateFormat(DEFAULT_PATTERN, Locale.CHINA).format(date)
        }
    }
}
