package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import android.database.Cursor
import io.github.libxposed.api.XposedInterface
import com.luckycry.blackearstud.config.CloseFriendOptions
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Local visibility filters for the explicitly selected, current-account friends. */
internal class CloseFriendRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val skipRawQuery = ThreadLocal<Boolean>()
    private val cacheLock = Any()
    @Volatile private var cacheInitialized = false
    @Volatile private var cachedAccountTag: String? = null
    @Volatile private var cachedData: String? = null
    @Volatile private var cachedIds: Set<String> = emptySet()
    @Volatile private var loader: ClassLoader? = null
    @Volatile private var atSomeoneItemClass: Class<*>? = null
    @Volatile private var atSomeoneContactField: java.lang.reflect.Field? = null
    @Volatile private var atSomeoneUsernameMethod: java.lang.reflect.Method? = null
    private val atSomeoneInstallAttempted = AtomicBoolean(false)

    @Synchronized fun install(classLoader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        loader = classLoader
        var hooked = 0
        try {
            val database = classLoader.loadClass("com.tencent.wcdb.database.SQLiteDatabase")
            for (method in database.declaredMethods) {
                if (Modifier.isAbstract(method.modifiers) || !Cursor::class.java.isAssignableFrom(method.returnType)) continue
                val shape = shape(method) ?: continue
                try {
                    api.hook(method).setId(hookId(method)).intercept { chain ->
                        // Skip SQL tokenization and reflective account access on an unconfigured installation.
                        if (skipRawQuery.get() == true || resolvingAccount.get() == true ||
                            prefs?.getString(CloseFriendOptions.KEY_DATA, null).isNullOrEmpty()) chain.proceed()
                        else if (shape.raw) interceptRaw(chain, shape.index)
                        else interceptTable(chain, shape.index, shape.selectionIndex)
                    }
                    hooked++
                } catch (error: Throwable) {
                    emit("close_friends.query_hook_failed", error)
                }
            }
            if (hooked == 0) emit("close_friends.no_query_hooks", IllegalStateException("no supported cursor query methods"))
            else emit("close_friends.query_hooks_installed_$hooked", null)
        } catch (error: Throwable) {
            installed.set(false)
            emit("close_friends.database_unavailable", error)
        }
        installAtSomeone(classLoader)
    }

    private fun installAtSomeone(classLoader: ClassLoader) {
        if (!atSomeoneInstallAttempted.compareAndSet(false, true)) return
        try {
            val listClass = classLoader.loadClass(AT_SOMEONE_LIST_CLASS)
            val candidates = listClass.declaredMethods.filter { method ->
                method.name == AT_SOMEONE_LIST_METHOD && method.returnType == List::class.java &&
                    method.parameterTypes.contentEquals(arrayOf(List::class.java)) && Modifier.isPublic(method.modifiers) &&
                    !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) && !method.isBridge
            }
            require(candidates.size == 1) { "expected one AtSomeoneLiveList List -> List method, found ${candidates.size}" }
            val itemClass = classLoader.loadClass(AT_SOMEONE_ITEM_CLASS)
            val contactField = itemClass.getDeclaredField(AT_SOMEONE_CONTACT_FIELD)
            require(Modifier.isPublic(contactField.modifiers) && !Modifier.isStatic(contactField.modifiers) &&
                contactField.type.name == AT_SOMEONE_CONTACT_CLASS) {
                "AtSomeone item contact field did not match the reviewed host ABI"
            }
            val usernameMethod = contactField.type.getMethod(AT_SOMEONE_USERNAME_METHOD)
            require(usernameMethod.declaringClass.name == AT_SOMEONE_USERNAME_OWNER &&
                !Modifier.isStatic(usernameMethod.modifiers) && !Modifier.isAbstract(usernameMethod.modifiers) &&
                usernameMethod.parameterTypes.isEmpty() && usernameMethod.returnType == String::class.java) {
                "AtSomeone contact ID accessor did not match the reviewed host ABI"
            }
            atSomeoneItemClass = itemClass
            atSomeoneContactField = contactField
            atSomeoneUsernameMethod = usernameMethod
            api.hook(candidates.single()).setId("blackearstud.close_friends.at_someone_list")
                .intercept(::interceptAtSomeone)
            emit("close_friends.at_someone_hook_installed", null)
        } catch (error: Throwable) {
            atSomeoneItemClass = null
            atSomeoneContactField = null
            atSomeoneUsernameMethod = null
            atSomeoneInstallAttempted.set(false)
            emit("close_friends.at_someone_hook_unavailable", error)
        }
    }

    private fun interceptAtSomeone(chain: XposedInterface.Chain): Any? {
        // Never catch/proceed again if the original method itself throws.
        val filtered = runCatching { filterAtSomeone(chain.args.singleOrNull() as? List<*>) }.getOrNull()
            ?: return chain.proceed()
        return chain.proceed(arrayOf<Any?>(filtered))
    }

    private fun filterAtSomeone(original: List<*>?): List<*>? {
        val preferences = prefs ?: return null
        if (original == null || !preferences.getBoolean(CloseFriendOptions.KEY_HIDE_AT_SOMEONE,
                CloseFriendOptions.DEFAULT_HIDE_AT_SOMEONE)) return null
        val account = loader?.let(::accountTag) ?: return null
        if (isTemporarilyRevealed(preferences, account)) return null
        val ids = accountIds(preferences, account)
        if (ids.isEmpty()) return null
        val itemClass = atSomeoneItemClass ?: return null
        val contactField = atSomeoneContactField ?: return null
        val usernameMethod = atSomeoneUsernameMethod ?: return null
        val filtered = ArrayList<Any?>(original.size)
        var removed = false
        for (item in original) {
            val username = if (item?.javaClass == itemClass) runCatching {
                val contact = contactField.get(item) ?: return@runCatching null
                usernameMethod.invoke(contact) as? String
            }.getOrNull() else null
            if (!username.isNullOrBlank() && username != "notify@all" && username in ids) removed = true
            else filtered += item
        }
        if (!removed || loader?.let(::accountTag) != account || isTemporarilyRevealed(preferences, account)) return null
        return filtered
    }

    private fun shape(method: java.lang.reflect.Method): Shape? {
        val types = method.parameterTypes
        if (method.name == "rawQuery" || method.name == "rawQueryWithFactory") {
            val sql = types.indexOfFirst { it == String::class.java }
            return if (sql >= 0) Shape(raw = true, index = sql) else null
        }
        if (method.name != "query" && method.name != "queryWithFactory") return null
        val table = types.indices.firstOrNull { index ->
            types[index] == String::class.java && types.getOrNull(index + 1)?.isArray == true &&
                types.getOrNull(index + 2) == String::class.java
        } ?: return null
        return Shape(raw = false, index = table, selectionIndex = table + 2)
    }

    private fun interceptRaw(chain: XposedInterface.Chain, sqlIndex: Int): Any? {
        if (skipRawQuery.get() == true) return chain.proceed()
        val original = chain.args.getOrNull(sqlIndex) as? String ?: return chain.proceed()
        // Ordinary list rows are masked in CloseFriendLists. Removing them from a cached
        // cursor here would make a temporary reveal unable to show them until a requery or
        // WeChat restart. Keep only fresh FTS search queries filtered at the SQL layer.
        if (!original.contains("FTS5Meta", ignoreCase = true)) return chain.proceed()
        val rewritten = rewriteRawQuery(original) ?: return chain.proceed()
        val args = chain.args.toTypedArray()
        args[sqlIndex] = rewritten
        return proceedMasked(chain, args)
    }

    private fun interceptTable(chain: XposedInterface.Chain, tableIndex: Int, selectionIndex: Int): Any? {
        // Table-shaped queries back cached conversation/contact/message adapters.
        // Never remove rows there; callers remain responsible for their own refresh.
        return chain.proceed()
        @Suppress("UNREACHABLE_CODE")
        val rawTable = (chain.args.getOrNull(tableIndex) as? String)?.trim() ?: return chain.proceed()
        if (rawTable.any { it.isWhitespace() }) return chain.proceed()
        val table = rawTable.trim('`', '"', '[', ']').lowercase(Locale.ROOT)
        val column = columnFor(table) ?: return chain.proceed()
        val ids = hiddenIds(table) ?: return chain.proceed()
        if (ids.isEmpty()) return chain.proceed()
        val args = chain.args.toTypedArray()
        val existing = args.getOrNull(selectionIndex) as? String
        if (pointLookup(table, existing)) return chain.proceed()
        val changed = appendSelection(existing, column, ids) ?: return chain.proceed()
        args[selectionIndex] = changed
        return proceedMasked(chain, args)
    }

    // WCDB overloads delegate to other hooked overloads on the same thread.
    private fun proceedMasked(chain: XposedInterface.Chain, args: Array<Any?>): Any? {
        val previous = skipRawQuery.get()
        skipRawQuery.set(true)
        return try { chain.proceed(args) } finally { skipRawQuery.set(previous) }
    }

    private fun rewriteRawQuery(sql: String): String? {
        if (sql.length > MAX_SQL_LENGTH || hasSqlComment(sql)) return null
        val statementEnd = topLevelSemicolon(sql)
        if (statementEnd != null && sql.substring(statementEnd + 1).isNotBlank()) return null
        val tokens = topLevelTokens(sql)
        if (tokens.firstOrNull()?.first == "with") return rewriteTopConversations(sql, tokens)
        if (tokens.firstOrNull()?.first != "select") return null
        if (tokens.any { it.first in setOf("union", "intersect", "except", "with") }) return null
        if (sql.contains("FTS5Meta", ignoreCase = true)) return rewriteSearch(sql, statementEnd, tokens)
        if (tokens.any { it.first in setOf("join", "union", "intersect", "except", "with") }) return null
        val froms = tokens.withIndex().filter { it.value.first == "from" }
        if (froms.size != 1) return null
        val from = froms.single().value
        val fromStart = from.second + "from".length
        val fromEnd = tokens.firstOrNull { it.second > from.second && it.first in
            setOf("where", "group", "order", "limit", "having", "window", "returning") }?.second
            ?: topLevelSemicolon(sql) ?: sql.length
        if (hasTopLevelComma(sql, fromStart, fromEnd)) return null
        val table = tableAfter(sql, fromStart) ?: return null
        val column = columnFor(table) ?: return null
        if (table == "rcontact" && isContactPickerQuery(sql)) return null
        val ids = hiddenIds(table) ?: return null
        if (ids.isEmpty()) return null
        val predicate = notIn(column, ids)
        val tail = tokens.firstOrNull { it.second > from.second && it.first in
            setOf("group", "order", "limit", "having", "window", "returning") }?.second ?: statementEnd ?: sql.length
        val where = tokens.firstOrNull { it.first == "where" && it.second < tail }
        val before = sql.substring(0, tail).trimEnd()
        val after = sql.substring(tail)
        if (where == null) return before + " WHERE (" + predicate + ")" +
            (if (after.isNotEmpty() && after.first() != ';') " " else "") + after
        val keywordEnd = where.second + "where".length
        val existing = sql.substring(keywordEnd, tail).trim()
        if (existing.isEmpty() || pointLookup(table, existing)) return null
        val prefix = sql.substring(0, where.second) + sql.substring(where.second, keywordEnd)
        return prefix + " (" + existing + ") AND (" + predicate + ")" +
            (if (after.isNotEmpty() && !after.first().isWhitespace()) " " else "") + after
    }

    // Both hosts may use a bounded top_conv CTE rather than a simple list. Filter before
    // GROUP BY and LIMIT, not after, so a hidden match cannot use up a visible slot.
    private fun rewriteTopConversations(sql: String, tokens: List<Pair<String, Int>>): String? {
        if (sql.length > 16384 || tokens.take(3).map { it.first } != listOf("with", "top_conv", "as") ||
            tokens.getOrNull(3)?.first != "select" || tokens.any { it.first in setOf("union", "except", "intersect") }) return null
        val outer = tokens[3].second
        val cte = sql.substring(0, outer).trim().lowercase(Locale.ROOT).replace(SPACES, " ")
        if (!cte.startsWith("with top_conv as ( select aux_index, max(timestamp) as max_ts from fts5metamessage not indexed join fts5indexmessage on (fts5metamessage.docid = fts5indexmessage.rowid) where fts5indexmessage match ") ||
            !TOP_END.containsMatchIn(cte)) return null
        val body = sql.substring(outer).lowercase(Locale.ROOT).replace(SPACES, " ")
        if (!body.startsWith("select m.aux_index, m.entity_id, m.subtype, m.type, m.timestamp,") ||
            !body.contains("from fts5metamessage m join top_conv t on (m.aux_index = t.aux_index and m.timestamp = t.max_ts)")) return null
        val ids = searchIds() ?: return null
        val at = sql.indexOf("where", ignoreCase = true) + 5
        return sql.substring(0, at) + " (aux_index IS NULL OR " + notIn("aux_index", ids) + ") AND" + sql.substring(at)
    }

    private fun searchIds(): Set<String>? {
        val preferences = prefs ?: return null
        val scope = CloseFriendOptions.surface
        if (scope == CloseFriendOptions.Surface.SELECTOR || scope == CloseFriendOptions.Surface.STORAGE ||
            !preferences.getBoolean(CloseFriendOptions.searchSwitch().key, false)) return null
        val account = loader?.let(::accountTag) ?: return null
        if (isTemporarilyRevealed(preferences, account)) return null
        return accountIds(preferences, account).takeIf { it.isNotEmpty() }
    }

    // Verified FTS5 projections in the 3220/3240 hosts. Insert the filter before ranking and
    // pagination. Keep host bindings, aliases, projection order and FTS MATCH context unchanged.
    private fun rewriteSearch(sql: String, end: Int?, tokens: List<Pair<String, Int>>): String? {
        val from = tokens.singleOrNull { it.first == "from" }?.second ?: return null
        val table = tableAfter(sql, from + 4) ?: return null
        if (table !in FTS_TABLES || from > 2048) return null
        val projection = sql.substring(0, from).trim().lowercase(Locale.ROOT).replace(SPACES, " ")
        if (!projection.startsWith("select $table.docid, type, subtype, entity_id, aux_index,") &&
            !(table == "fts5metamessage" && projection.startsWith("select type, subtype, entity_id, aux_index,"))) return null
        val where = tokens.singleOrNull { it.first == "where" }?.second ?: return null
        if (where <= from || !tokens.any { it.first == "match" && it.second > where }) return null
        // Do not guess the meaning of aux_index in unrelated or multi-way joins.
        if (hasTopLevelComma(sql, from + 4, where)) return null
        val join = tokens.singleOrNull { it.first == "join" }?.second ?: return null
        if (join !in (from + 4) until where || tableAfter(sql, join + 4) != table.replace("fts5meta", "fts5index")) return null
        val tail = tokens.firstOrNull { it.second > where && it.first in setOf("group", "having", "order", "limit", "window") }?.second
            ?: end ?: sql.length
        val condition = sql.substring(where + 5, tail).trim()
        if (condition.isBlank()) return null
        val ids = searchIds() ?: return null
        return sql.substring(0, where + 5) + " ($condition) AND (aux_index IS NULL OR " +
            notIn("aux_index", ids) + ") " + sql.substring(tail)
    }

    private fun hiddenIds(table: String): Set<String>? {
        val preferences = prefs ?: return null
        val key = when (table) {
            "rconversation", "conversations" -> CloseFriendOptions.KEY_HIDE_CONVERSATIONS
            "rcontact" -> CloseFriendOptions.KEY_HIDE_CONTACTS
            "message" -> CloseFriendOptions.KEY_HIDE_HISTORY
            else -> return null
        }
        val default = when (key) {
            CloseFriendOptions.KEY_HIDE_CONVERSATIONS -> CloseFriendOptions.DEFAULT_HIDE_CONVERSATIONS
            CloseFriendOptions.KEY_HIDE_CONTACTS -> CloseFriendOptions.DEFAULT_HIDE_CONTACTS
            else -> CloseFriendOptions.DEFAULT_HIDE_HISTORY
        }
        val enabled = runCatching { preferences.getBoolean(key, default) }.getOrDefault(false)
        val scope = CloseFriendOptions.surface
        // Pickers and storage management have their own adapters. Do not narrow their data
        // models: rows are addressed by native index, and storage may also compute deletion sets.
        if (scope == CloseFriendOptions.Surface.SELECTOR || scope == CloseFriendOptions.Surface.STORAGE) return emptySet()
        val scoped = when {
            table == "message" && scope == CloseFriendOptions.Surface.SINGLE_SEARCH -> CloseFriendOptions.Switch.SINGLE_SEARCH
            scope == CloseFriendOptions.Surface.MAIN_SEARCH -> CloseFriendOptions.Switch.MAIN_SEARCH
            else -> null
        }
        if (scoped != null && !preferences.getBoolean(scoped.key, false)) return emptySet()
        if (scoped == null && !enabled && table != "message") return emptySet()
        val account = loader?.let(::accountTag) ?: return null
        if (isTemporarilyRevealed(preferences, account)) return emptySet()
        val ids = accountIds(preferences, account)
        return if (scoped == null && table == "message") CloseFriendOptions.historyIds(account, ids, enabled) else ids
    }

    private fun accountIds(preferences: SharedPreferences, account: String): Set<String> {
        val raw = runCatching { preferences.getString(CloseFriendOptions.KEY_DATA, null) }.getOrNull()
        synchronized(cacheLock) {
            if (cacheInitialized && cachedAccountTag == account && cachedData == raw) return cachedIds
            cachedIds = (CloseFriendOptions.parse(raw) ?: CloseFriendOptions.Saved()).ids(account)
            cachedAccountTag = account
            cachedData = raw
            cacheInitialized = true
            return cachedIds
        }
    }

    // A host lookup of one contact/conversation/message by primary key is not a list.
    // In particular, reporting an existing row as missing can interfere with message sync.
    private fun pointLookup(table: String, where: String?): Boolean {
        if (where.isNullOrEmpty() || where.length > 512) return false
        return (if (table == "message") MESSAGE_KEY else USER_KEY).matches(where)
    }

    private fun columnFor(table: String): String? = when (table.lowercase(Locale.ROOT)) {
        "rconversation", "conversations", "rcontact" -> "username"
        "message" -> "talker"
        else -> null
    }

    private fun appendSelection(selection: String?, column: String, ids: Set<String>): String? {
        if (ids.isEmpty()) return null
        if (selection != null && (selection.length > MAX_SQL_LENGTH || hasSqlComment(selection) ||
                topLevelSemicolon(selection) != null)) return null
        val predicate = notIn(column, ids)
        return if (selection.isNullOrBlank()) predicate else "($selection) AND ($predicate)"
    }

    private fun notIn(column: String, ids: Set<String>): String = "$column NOT IN (${ids.sorted().joinToString(",") { "'${it.replace("'", "''")}'" }})"

    private fun isContactPickerQuery(sql: String): Boolean {
        val normalized = sql.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val prefix = "select username,conremark,nickname,type,verifyflag,encryptusername from rcontact where verifyflag=0 and (type & 8)=0 and (type & 32)=0"
        val suffix = "and username not like '%@chatroom' and username not like '%@im.chatroom' order by username limit 5000"
        return normalized == "$prefix and (type & 1)!=0 and encryptusername!='' $suffix" || normalized == "$prefix $suffix"
    }

    private fun hasTopLevelComma(sql: String, start: Int, end: Int): Boolean {
        var depth = 0
        var quote: Char? = null
        var index = start.coerceAtLeast(0)
        val stop = end.coerceAtMost(sql.length)
        while (index < stop) {
            val ch = sql[index]
            if (quote != null) {
                if (ch == quote) {
                    if (index + 1 < stop && sql[index + 1] == quote) index++ else quote = null
                }
                index++
                continue
            }
            when (ch) {
                '\'', '"', '`' -> { quote = ch; index++; continue }
                '[' -> { quote = ']'; index++; continue }
                '(' -> depth++
                ')' -> depth = (depth - 1).coerceAtLeast(0)
                ',' -> if (depth == 0) return true
            }
            index++
        }
        return false
    }

    /** Reject actual SQL comments, but do not mistake comment markers inside literals for comments. */
    private fun hasSqlComment(sql: String): Boolean {
        var quote: Char? = null
        var index = 0
        while (index < sql.length) {
            val ch = sql[index]
            if (quote != null) {
                if (ch == quote) {
                    if (index + 1 < sql.length && sql[index + 1] == quote) index += 2
                    else { quote = null; index++ }
                } else index++
                continue
            }
            when {
                ch == '\'' || ch == '"' || ch == '`' -> { quote = ch; index++ }
                ch == '[' -> { quote = ']'; index++ }
                ch == '-' && index + 1 < sql.length && sql[index + 1] == '-' -> return true
                ch == '/' && index + 1 < sql.length && sql[index + 1] == '*' -> return true
                ch == '*' && index + 1 < sql.length && sql[index + 1] == '/' -> return true
                else -> index++
            }
        }
        return false
    }

    private fun tableAfter(sql: String, start: Int): String? {
        var index = start
        while (index < sql.length && sql[index].isWhitespace()) index++
        if (index >= sql.length) return null
        val open = sql[index]
        if (open == '\"' || open == '`' || open == '[') {
            val close = if (open == '[') ']' else open
            val nameStart = ++index
            while (index < sql.length) {
                if (sql[index] == close) {
                    if (open != '[' && index + 1 < sql.length && sql[index + 1] == close) { index += 2; continue }
                    return sql.substring(nameStart, index).replace("$close$close", "$close").lowercase(Locale.ROOT)
                }
                index++
            }
            return null
        }
        val nameStart = index
        while (index < sql.length && (sql[index].isLetterOrDigit() || sql[index] == '_' || sql[index] == '$')) index++
        return if (index == nameStart) null else sql.substring(nameStart, index).lowercase(Locale.ROOT)
    }

    private fun topLevelSemicolon(sql: String): Int? {
        var depth = 0
        var quote: Char? = null
        var index = 0
        while (index < sql.length) {
            val ch = sql[index]
            if (quote != null) {
                if (ch == quote) {
                    if (index + 1 < sql.length && sql[index + 1] == quote) index++ else quote = null
                }
                index++
                continue
            }
            when (ch) {
                '\'', '"', '`' -> { quote = ch; index++; continue }
                '[' -> { quote = ']'; index++; continue }
                '(' -> depth++
                ')' -> depth = (depth - 1).coerceAtLeast(0)
                ';' -> if (depth == 0) return index
            }
            index++
        }
        return null
    }

    /** Only unquoted top-level tokens are considered; unknown SQL shapes are left untouched, not fully filtered. */
    private fun topLevelTokens(sql: String): List<Pair<String, Int>> {
        val result = ArrayList<Pair<String, Int>>()
        var depth = 0
        var quote: Char? = null
        var index = 0
        while (index < sql.length) {
            val ch = sql[index]
            if (quote != null) {
                if (ch == quote) {
                    if (index + 1 < sql.length && sql[index + 1] == quote) index++ else quote = null
                }
                index++
                continue
            }
            when (ch) {
                '\'', '"', '`' -> { quote = ch; index++; continue }
                '[' -> { quote = ']'; index++; continue }
                '(' -> { depth++; index++; continue }
                ')' -> { depth = (depth - 1).coerceAtLeast(0); index++; continue }
            }
            if (depth == 0 && (ch.isLetter() || ch == '_')) {
                val start = index
                index++
                while (index < sql.length && (sql[index].isLetterOrDigit() || sql[index] == '_')) index++
                result += sql.substring(start, index).lowercase(Locale.ROOT) to start
            } else index++
        }
        return result
    }

    private fun isTemporarilyRevealed(preferences: SharedPreferences, account: String): Boolean =
        runCatching { CloseFriendOptions.remainingMs(preferences.getLong(CloseFriendOptions.tempRevealKey(account), 0L)) > 0L }
            .getOrDefault(false)
    private fun emit(stage: String, error: Throwable?) = runCatching {
        report(stage, error?.let { IllegalStateException(it.javaClass.name) })
    }

    private data class Shape(val raw: Boolean, val index: Int, val selectionIndex: Int = -1)

    companion object {
        private const val MAX_SQL_LENGTH = 1_048_576
        private val SPACES = Regex("\\s+")
        private const val EQUAL_VALUE = """\s*={1,2}\s*(?:[?][0-9]*|[0-9]+|'[A-Za-z0-9_.@-]{1,128}')\s*[)]?\s*(?:limit\s+1)?\s*"""
        private val USER_KEY = Regex("""(?i)\s*[(]?\s*(?:rcontact[.]|rconversation[.])?username""" + EQUAL_VALUE)
        private val MESSAGE_KEY = Regex("""(?i)\s*[(]?\s*(?:message[.])?(?:msgid|msgsvrid|rowid)""" + EQUAL_VALUE)
        private val TOP_END = Regex(" and status >= 0 group by aux_index order by max_ts desc limit [0-9]{1,9} [)]$")
        private val FTS_TABLES = setOf("fts5metacontact", "fts5metatophits", "fts5metakefucontact", "fts5metamessage")
        private const val AT_SOMEONE_LIST_CLASS = "com.tencent.mm.ui.chatting.atsomeone.AtSomeoneLiveList"
        private const val AT_SOMEONE_LIST_METHOD = "h"
        private const val AT_SOMEONE_ITEM_CLASS = "com.tencent.mm.ui.chatting.atsomeone.b"
        private const val AT_SOMEONE_CONTACT_FIELD = "e"
        private const val AT_SOMEONE_CONTACT_CLASS = "com.tencent.mm.storage.z3"
        private const val AT_SOMEONE_USERNAME_OWNER = "lm.f2"
        private const val AT_SOMEONE_USERNAME_METHOD = "a1"
        @Volatile private var accountLoader: ClassLoader? = null
        @Volatile private var accountMethod: java.lang.reflect.Method? = null
        private val accountMethodLock = Any()
        // Reading the host account may itself cause a WCDB lookup.
        private val resolvingAccount = ThreadLocal<Boolean>()
        /** Return a one-way tag so different WeChat accounts never share a mask list. */
        @JvmStatic fun accountTag(loader: ClassLoader): String? {
            if (resolvingAccount.get() == true) return null
            resolvingAccount.set(true)
            val account = try {
                val method = accountMethodFor(loader) ?: return null
                runCatching { method.invoke(null) as? String }.getOrNull()
                    ?.takeIf { it.isNotBlank() && it.length <= 128 } ?: return null
            } finally { resolvingAccount.remove() }
            val bytes = MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8))
            return buildString(64) {
                val digits = "0123456789abcdef"
                for (byte in bytes) {
                    append(digits[(byte.toInt() ushr 4) and 15]); append(digits[byte.toInt() and 15])
                }
            }
        }

        private fun accountMethodFor(loader: ClassLoader): java.lang.reflect.Method? {
            if (accountLoader === loader) return accountMethod
            synchronized(accountMethodLock) {
                if (accountLoader === loader) return accountMethod
                accountMethod = listOf("w41.z1").firstNotNullOfOrNull { className ->
                    runCatching {
                        loader.loadClass(className).getDeclaredMethod("u").apply {
                            if (!Modifier.isStatic(modifiers) || returnType != String::class.java) return@runCatching null
                            isAccessible = true
                        }
                    }.getOrNull()
                }
                accountLoader = loader
                return accountMethod
            }
        }

        private fun hookId(method: java.lang.reflect.Method): String =
            "blackearstud.close_friends.db.${method.name}.${method.parameterTypes.joinToString(".") { it.name }}.${method.returnType.name}"
    }
}
