package com.luckycry.blackearstud.core

/** Event-only, in-memory baselines. Restart/off/unknown snapshots never reconstruct past changes. */
internal class GroupMonitorRules {
    data class Snapshot(val account: String, val room: String, val names: Map<String, String>)
    data class Event(val account: String, val room: String, val member: String, val old: String,
                     val current: String?, val revision: Long) {
        fun text(): String {
            val label = old.takeUnless { it.isBlank() || it == member }
            val identity = if (label == null) "微信 ID：$member " else "${escapeXml(label)}（微信 ID：$member）"
            return PREFIX + identity + if (current == null) "已离开群聊"
                else "将群昵称由“${nickname(old)}”改为“${nickname(current)}”"
        }
    }
    private data class Baseline(val value: Snapshot, val readyAt: Long, val revision: Long)
    private val rooms = LinkedHashMap<String, Baseline>(16, .75f, true)
    private var account = ""
    @Synchronized fun clear() { rooms.clear(); account = "" }
    @Synchronized fun observe(value: Snapshot?, enabled: Boolean, now: Long): List<Event> {
        if (!enabled || value == null || !valid(value)) { clear(); return emptyList() }
        if (account != value.account) { clear(); account = value.account }
        val previous = rooms[value.room]
        if (previous == null) {
            put(value, now + WARMUP, 0); return emptyList()
        }
        val left = previous.value.names.keys - value.names.keys
        val joined = value.names.keys - previous.value.names.keys
        val renamed = value.names.keys.intersect(previous.value.names.keys).filter {
            val old = previous.value.names.getValue(it); val current = value.names.getValue(it)
            old != current
        }
        val changes = left.size + joined.size + renamed.size
        val bulk = changes > 3 || (changes > 1 && changes * 4 > previous.value.names.size)
        val revision = previous.revision + 1
        if (bulk || now < previous.readyAt || now - previous.readyAt > MAX_IDLE) {
            put(value, now + WARMUP, revision); return emptyList()
        }
        put(value, previous.readyAt, revision)
        return left.filter { it != value.account }.map {
            Event(value.account, value.room, it, previous.value.names.getValue(it), null, revision)
        } + renamed.filter { it != value.account }.map {
            Event(value.account, value.room, it, previous.value.names.getValue(it), value.names.getValue(it), revision)
        }
    }
    private fun put(value: Snapshot, ready: Long, revision: Long) {
        rooms[value.room] = Baseline(value.copy(names = LinkedHashMap(value.names)), ready, revision)
        while (rooms.size > MAX_ROOMS || rooms.values.sumOf { it.value.names.size } > MAX_TOTAL_MEMBERS) {
            rooms.remove(rooms.keys.first())
        }
    }
    data class Presentation(val text: String, val idStart: Int, val idEnd: Int)
    companion object {
        const val PREFIX = "[黑耳钉群员监控] "
        const val WARMUP = 10_000L
        const val MAX_IDLE = 24 * 60 * 60 * 1000L
        const val MAX_ROOMS = 128
        const val MAX_MEMBERS = 5_000
        const val MAX_TOTAL_MEMBERS = 20_000
        fun id(value: String) = value.length in 1..256 && value.all { it.isLetterOrDigit() && it.code < 128 || it in "_-.@" }
        fun room(value: String) = id(value) && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"))
        fun valid(value: Snapshot) = id(value.account) && !room(value.account) && room(value.room) &&
            value.names.size in 2..MAX_MEMBERS && value.account in value.names &&
            value.names.all { (memberId, name) -> id(memberId) && !room(memberId) && name.length <= 128 && name.none { it.isISOControl() } }
        /** Native system-tip binders may recognize custom-link tags anywhere in text. */
        fun escapeXml(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;")
        fun unescape(value: String) = value.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
        private fun nickname(name: String) = escapeXml(name.ifBlank { "未设置" })
        private fun suffix(value: String) = value == "已离开群聊" ||
            (value.startsWith("将群昵称由“") && value.contains("”改为“") && value.endsWith("”"))
        /** Caller must first prove local ledger ownership; parsing alone is never authorization. */
        fun presentation(source: String, member: String): Presentation? {
            if (!id(member) || room(member) || !source.startsWith(PREFIX) || source.length > 4096) return null
            val text = unescape(source)
            val body = text.removePrefix(PREFIX)
            val standalone = "微信 ID：$member"
            val name: String
            val tail: String
            val standaloneTail = if (body.startsWith(standalone)) body.removePrefix(standalone).trimStart() else ""
            if (body.startsWith(standalone) && suffix(standaloneTail)) {
                name = ""; tail = standaloneTail
            } else {
                val matches = Regex("（(?:微信 ID：)?" + Regex.escape(member) + "）").findAll(body)
                    .filter { match ->
                        val leading = body.substring(0, match.range.first)
                        val rest = body.substring(match.range.last + 1)
                        if (!suffix(rest)) false else if (rest == "已离开群聊") true else {
                            // The old nickname is repeated in rename events. Match that exact
                            // repetition so an ID-like fragment inside the nickname cannot become
                            // a second candidate. Legacy blank nicknames displayed the member ID.
                            val names = if (leading == member) listOf(member, "未设置")
                                else listOf(leading.ifBlank { "未设置" })
                            names.any { rest.startsWith("将群昵称由“$it”改为“") }
                        }
                    }.toList()
                val anchor = matches.singleOrNull() ?: return null
                name = body.substring(0, anchor.range.first)
                tail = body.substring(anchor.range.last + 1)
            }
            val display = name.takeUnless { it.isBlank() || it == member }
            val leading = PREFIX + if (display == null) "微信 ID：" else "$display（微信 ID："
            val result = leading + member + (if (display == null) " " else "）") + tail
            return Presentation(result, leading.length, leading.length + member.length)
        }
    }
}
