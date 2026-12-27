package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.Context
import com.luckycry.blackearstud.core.LocalMessageEditRules as Rules

/** Dedicated local display-time overrides. This never touches WeChat's message database. */
internal class LocalMessageTimeStore(host: Application) {
    private val disk = host.getSharedPreferences("blackearstud.local_time.overrides.v1", Context.MODE_PRIVATE)
    private val entries = LinkedHashMap<String, Rules.TimeEntry>()

    init {
        val loaded = LinkedHashMap<String, Rules.TimeEntry>()
        for ((key, value) in disk.all) {
            val encoded = value as? String ?: continue
            val split = encoded.indexOf('\n')
            if (split <= 0) continue
            val at = encoded.substring(0, split).toLongOrNull() ?: continue
            val millis = encoded.substring(split + 1).toLongOrNull() ?: continue
            loaded[key] = Rules.TimeEntry(at, millis)
            if (loaded.size >= Rules.MAX_ENTRIES * 2) break
        }
        entries.putAll(Rules.boundedTimes(loaded, System.currentTimeMillis()))
    }

    @Synchronized fun get(key: String): Long? = entries[key]
        ?.takeIf { System.currentTimeMillis() - it.at in 0..Rules.TTL && Rules.validTime(it.millis) }
        ?.millis

    @Synchronized fun has(key: String): Boolean = get(key) != null

    /** Commit synchronously on the caller's worker thread and update the in-memory view only on success. */
    @Synchronized fun set(key: String, millis: Long?): Boolean {
        if (!key.matches(Regex("[0-9a-f]{64}")) || (millis != null && !Rules.validTime(millis))) return false
        val next = entries.toMutableMap()
        if (millis == null) next.remove(key)
        else next[key] = Rules.TimeEntry(System.currentTimeMillis(), millis)
        val bounded = Rules.boundedTimes(next, System.currentTimeMillis())
        return try {
            val edit = disk.edit().clear()
            bounded.forEach { (entryKey, entry) -> edit.putString(entryKey, "${entry.at}\n${entry.millis}") }
            if (!edit.commit()) false else {
                entries.clear(); entries.putAll(bounded); true
            }
        } catch (_: Throwable) { false }
    }
}
