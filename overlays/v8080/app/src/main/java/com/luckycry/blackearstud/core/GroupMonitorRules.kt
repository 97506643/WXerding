package com.luckycry.blackearstud.core

/** Event-only, in-memory baselines. Restart/off/unknown snapshots never reconstruct past changes. */
internal class GroupMonitorRules {
    data class Snapshot(val account: String, val room: String, val names: Map<String, String>)
    data class Event(val account: String, val room: String, val member: String, val old: String,
                     val current: String?, val revision: Long, val personalName: String = "") {
        fun text(): String {
            if (current == null) return "“${escapeName(displayName(old, personalName, member))}”退群了"
            return escapeName(displayName(old, personalName, member)) + RENAME_SEPARATOR +
                escapeName(current.takeIf(::usableName) ?: "未设置")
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
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&#x4fee;", "修")
            .replace("&#x5b;", "[").replace("&#x201c;", "“").replace("&#x201d;", "”").replace("&amp;", "&")
        // Canonical stored names cannot imitate the legacy prefix, quote envelope or rename
        // separator. Decode once for display; literal entity-like nicknames remain literal.
        private fun escapeName(value: String) = escapeXml(value).replace("修", "&#x4fee;")
            .replace("[", "&#x5b;").replace("“", "&#x201c;").replace("”", "&#x201d;")
        private fun canonicalName(value: String): String? = unescape(value).takeIf { escapeName(it) == value }
        private const val RENAME_SEPARATOR = "修改群昵称为"
        /** Blank/invisible names never displace the next fallback; do not cut UTF-16 names. */
        fun usableName(value: String?): Boolean = value != null && value.length in 1..128 &&
            value.none { it.isISOControl() } && value.any {
                !it.isWhitespace() && !Character.isSpaceChar(it) && Character.getType(it) != Character.FORMAT.toInt()
            }
        fun displayName(roomName: String, personalName: String?, member: String): String =
            roomName.takeIf(::usableName) ?: personalName?.takeIf(::usableName) ?: member
        private const val DEPARTURE_END = "”退群了"
        private fun departureName(source: String): String? {
            if (source.length > 4096 || !source.startsWith("“") || !source.endsWith(DEPARTURE_END)) return null
            return canonicalName(source.substring(1, source.length - DEPARTURE_END.length))
        }
        private fun renamedNames(source: String): Pair<String, String>? {
            if (source.length > 4096) return null
            val split = source.indexOf(RENAME_SEPARATOR)
            if (split <= 0 || source.indexOf(RENAME_SEPARATOR, split + RENAME_SEPARATOR.length) >= 0) return null
            val old = canonicalName(source.substring(0, split)) ?: return null
            val current = canonicalName(source.substring(split + RENAME_SEPARATOR.length)) ?: return null
            if (current != "未设置" && !usableName(current)) return null
            return old to current
        }
        fun isMonitorText(source: String) = source.length <= 4096 &&
            (source.startsWith(PREFIX) || departureName(source)?.isNotEmpty() == true || renamedNames(source) != null)
        private data class Legacy(val name: String, val tail: String, val repeatsRealMember: Boolean = false)
        private fun suffix(value: String) = value == "已离开群聊" ||
            (value.startsWith("将群昵称由“") && value.contains("”改为“") && value.endsWith("”"))
        private fun legacy(source: String, member: String): Legacy? {
            if (!source.startsWith(PREFIX) || source.length > 4096) return null
            val body = unescape(source).removePrefix(PREFIX)
            val standalone = "微信 ID：$member"
            val tail = if (body.startsWith(standalone)) body.removePrefix(standalone).trimStart() else ""
            val anchors = Regex("（(?:微信 ID：)?" + Regex.escape(member) + "）").findAll(body)
                .filter { match ->
                    val leading = body.substring(0, match.range.first)
                    val rest = body.substring(match.range.last + 1)
                    if (!suffix(rest)) false else if (rest == "已离开群聊") true else {
                        // Require the repeated old name, not a rename-looking fragment inside it.
                        val names = if (leading == member) listOf(member, "未设置")
                            else listOf(leading.ifBlank { "未设置" })
                        names.any { rest.startsWith("将群昵称由“$it”改为“") }
                    }
                }.toList()
            if (anchors.isNotEmpty()) {
                val anchor = anchors.singleOrNull() ?: return null
                val name = body.substring(0, anchor.range.first)
                val rest = body.substring(anchor.range.last + 1)
                return Legacy(name, rest, name == member && rest.startsWith("将群昵称由“$member”改为“"))
            }
            if (!body.startsWith(standalone)) return null
            if (tail == "已离开群聊") return Legacy("", tail)
            if (!suffix(tail)) return null
            if (tail.startsWith("将群昵称由“$member”改为“")) return Legacy(member, tail, true)
            if (tail.startsWith("将群昵称由“未设置”改为“")) return Legacy("", tail)
            return null
        }
        fun needsPersonalName(source: String, member: String): Boolean {
            if (!id(member) || room(member)) return false
            val old = legacy(source, member) ?: return false
            return !usableName(old.name) || old.name == member && !old.repeatsRealMember
        }
        private fun departurePresentation(name: String) = Presentation("“$name”退群了", 1, 1 + name.length)
        private fun renamePresentation(old: String, current: String) =
            Presentation(old + RENAME_SEPARATOR + current, 0, old.length)
        /** Caller must prove exact local ledger ownership; names are never profile identifiers. */
        fun presentation(source: String, member: String, personalName: String? = null): Presentation? {
            if (!id(member) || room(member) || source.length > 4096) return null
            if (!source.startsWith(PREFIX)) {
                val name = departureName(source)
                if (name != null) {
                    if (!usableName(name) && name != member) return null
                    return departurePresentation(name)
                }
                val names = renamedNames(source) ?: return null
                if (!usableName(names.first) && names.first != member) return null
                return renamePresentation(names.first, names.second)
            }
            val old = legacy(source, member) ?: return null
            if (old.tail == "已离开群聊") {
                // Earlier releases substituted member for a missing name. Its original group
                // nickname cannot be reconstructed; only a confirmed personal name may improve it.
                val roomName = old.name.takeUnless { it == member }.orEmpty()
                return departurePresentation(displayName(roomName, personalName, member))
            }
            val roomName = old.name.takeUnless { it == member && !old.repeatsRealMember }.orEmpty()
            val repeatedNames = if (old.name == member) listOf(member, "未设置")
                else listOf(old.name.ifBlank { "未设置" })
            val starts = repeatedNames.map { "将群昵称由“$it”改为“" }.filter(old.tail::startsWith)
            val start = starts.singleOrNull() ?: return null
            val current = old.tail.removePrefix(start).dropLast(1)
            if (current != "未设置" && !usableName(current)) return null
            return renamePresentation(displayName(roomName, personalName, member), current)
        }
    }
}
