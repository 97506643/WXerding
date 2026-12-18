package com.luckycry.blackearstud.core

/**
 * Bounded process-local facts: a cached source bit was actually restored. This is
 * deliberately NOT a remote-deletion database. No text, disk IO or network IO.
 */
internal class MomentsRetentionNoticeState(private val clock: () -> Long = System::currentTimeMillis) {
    private data class Key(val account: String, val post: Long)
    private data class Saved(val owner: String, val flags: Int, val at: Long)
    private val entries = LinkedHashMap<Key, Saved>()

    @Synchronized fun retained(account: String, post: Long, owner: String, flags: Int): Boolean {
        val supported = flags and SOURCES
        if (account.isBlank() || owner.isBlank() || account == owner || post == 0L || supported == 0) return false
        trim()
        val key = Key(account, post)
        val previous = entries.remove(key)?.takeIf { it.owner == owner }
        val nextFlags = supported or (previous?.flags ?: 0)
        entries[key] = Saved(owner, nextFlags, clock())
        while (entries.size > MAX_POSTS) entries.remove(entries.keys.first())
        return previous == null || previous.flags != nextFlags
    }

    /** A verified native server-object conversion returned this post for this source. */
    @Synchronized fun observed(account: String, post: Long, owner: String, source: Int): Boolean {
        trim()
        val key = Key(account, post)
        val saved = entries[key]?.takeIf { it.owner == owner } ?: return false
        val flags = saved.flags and (source and SOURCES).inv()
        if (flags == saved.flags) return false
        if (flags == 0) entries.remove(key) else entries[key] = saved.copy(flags = flags)
        return true
    }

    @Synchronized fun contains(account: String, post: Long, owner: String): Boolean {
        trim()
        return entries[Key(account, post)]?.owner == owner
    }

    private fun trim() {
        val now = clock()
        entries.entries.removeIf { now - it.value.at !in 0..TTL }
    }

    companion object {
        const val LABEL = "[本机保留·删除状态待确认]"
        private const val SOURCES = 2 or 4 or 8 or 128
        private const val MAX_POSTS = 1024
        private const val TTL = 30L * 24 * 60 * 60 * 1000
    }
}
