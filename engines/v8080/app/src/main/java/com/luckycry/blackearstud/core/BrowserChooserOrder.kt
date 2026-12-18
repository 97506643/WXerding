package com.luckycry.blackearstud.core

/** Stable, display-only promotion for the pinned full browser chooser grid. */
internal object BrowserChooserOrder {
    /** Returns null for malformed, empty, oversized, absent/ambiguous JD, or already-first lists. */
    fun <T : Any> promoteUniqueJdFirst(rows: List<T>, isJd: (T) -> Boolean): List<T>? {
        if (rows.size !in 1..128) return null
        val matches = rows.indices.filter { isJd(rows[it]) }
        val index = matches.singleOrNull() ?: return null
        if (index == 0) return null
        return ArrayList<T>(rows.size).apply {
            add(rows[index])
            for (i in rows.indices) if (i != index) add(rows[i])
        }
    }
}
