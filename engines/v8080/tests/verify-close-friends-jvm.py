#!/usr/bin/env python3
"""Compile and exercise real close-friend option/runtime logic with tiny host stubs."""
from pathlib import Path
import argparse
import sqlite3
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--cache", required=True, type=Path, help="Gradle modules-2/files-2.1 cache")
parser.add_argument("--json-jar", required=True, type=Path, help="org.json runtime JAR")
parser.add_argument("--engine", choices=("v8080", "v8081"), default="v8080")
args = parser.parse_args()
if not args.json_jar.is_file():
    raise RuntimeError("org.json runtime JAR not found")

repo = Path(__file__).resolve().parents[3]
overlay = repo / f"overlays/{args.engine}/app/src/main/java/com/luckycry/blackearstud"
work = Path(tempfile.mkdtemp(prefix="blackearstud-close-friends-jvm-"))
src, classes = work / "src", work / "classes"
classes.mkdir()

def put(name, content):
    path = src / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)
    return path

def artifact(group, name, version):
    matches = list((args.cache / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached artifact: {name} {version}")
    return str(matches[0])

put("android/content/SharedPreferences.kt", """package android.content
interface SharedPreferences {
    fun getString(key: String, defaultValue: String?): String?
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun getLong(key: String, defaultValue: Long): Long
}""")
put("android/app/Application.kt", """package android.app
open class Application
""")
put("android/database/Cursor.kt", """package android.database
interface Cursor
""")
put("com/tencent/wcdb/database/SQLiteDatabase.kt", """package com.tencent.wcdb.database
import android.database.Cursor
class SQLiteDatabase {
    fun query(table: String, columns: Array<String>?, selection: String?, args: Array<String>?): Cursor? = null
    fun queryWithFactory(factory: Any, table: String, columns: Array<String>?, selection: String?, args: Array<String>?): Cursor? = null
    fun rawQuery(sql: String, args: Array<String>?): Cursor? = null
    fun rawQueryWithFactory(factory: Any, sql: String, args: Array<String>?, cancellation: Any?): Cursor? = null
}""")
contact_class = "z3" if args.engine == "v8080" else "a4"
contact_method = "a1" if args.engine == "v8080" else "Y0"
contact_owner = "lm" if args.engine == "v8080" else "tm"
put(f"{contact_owner}/f2.kt", f"""package {contact_owner}
open class f2(private val id: String) {{
    fun {contact_method}(): String {{
        if (id == "throw") error("row unavailable")
        return id
    }}
}}""")
put("com/tencent/mm/contact/s.kt", f"""package com.tencent.mm.contact
open class s(id: String) : {contact_owner}.f2(id)""")
put(f"com/tencent/mm/storage/{contact_class}.kt", f"""package com.tencent.mm.storage
class {contact_class}(id: String) : com.tencent.mm.contact.s(id)""")
put("com/tencent/mm/ui/chatting/atsomeone/b.kt", f"""package com.tencent.mm.ui.chatting.atsomeone
import com.tencent.mm.storage.{contact_class}
class b(@JvmField val e: {contact_class}?)""")
put("com/tencent/mm/ui/chatting/atsomeone/AtSomeoneLiveList.kt", """package com.tencent.mm.ui.chatting.atsomeone
class AtSomeoneLiveList { fun h(values: List<Any?>): List<Any?> = values }""")
put("io/github/libxposed/api/XposedInterface.kt", """package io.github.libxposed.api
import java.lang.reflect.Method
interface XposedInterface {
    fun hook(method: Method): HookBuilder
    interface HookHandle
    interface HookBuilder {
        fun setId(id: String): HookBuilder
        fun intercept(callback: (Chain) -> Any?): HookHandle
    }
    interface Chain {
        val args: List<Any?>
        fun proceed(): Any?
        fun proceed(args: Array<Any?>): Any?
    }
}""")
account_class = "w41.z1" if args.engine == "v8080" else "o61.z1"
account_java = put(account_class.replace(".", "/") + ".java", f"""package {account_class.rsplit('.', 1)[0]};
public final class z1 {{
    private static volatile String account = "account-a";
    public static Runnable onRead;
    public static String u() {{ if (onRead != null) onRead.run(); return account; }}
    public static void set(String value) {{ account = value; }}
}}""")
test = put("CloseFriendRuntimeTest.kt", r"""package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

private class Prefs : SharedPreferences {
    val strings = mutableMapOf<String, String>()
    val longs = mutableMapOf<String, Long>()
    val booleans = mutableMapOf<String, Boolean>()
    override fun getString(key: String, defaultValue: String?) = strings[key] ?: defaultValue
    override fun getBoolean(key: String, defaultValue: Boolean) = booleans[key] ?: defaultValue
    override fun getLong(key: String, defaultValue: Long) = longs[key] ?: defaultValue
}
private class CapturingHooks : XposedInterface {
    val callbacks = mutableMapOf<Method, (XposedInterface.Chain) -> Any?>()
    override fun hook(method: Method): XposedInterface.HookBuilder = object : XposedInterface.HookBuilder {
        override fun setId(id: String) = this
        override fun intercept(callback: (XposedInterface.Chain) -> Any?): XposedInterface.HookHandle {
            callbacks[method] = callback
            return object : XposedInterface.HookHandle {}
        }
    }
}
private open class RecordingChain(override val args: List<Any?>) : XposedInterface.Chain {
    var forwarded: Array<Any?>? = null
    var originalProceedCount = 0
    var rewrittenProceedCount = 0
    override fun proceed(): Any? { originalProceedCount++; return "proceeded" }
    override fun proceed(args: Array<Any?>): Any? { rewrittenProceedCount++; forwarded = args; return "rewritten" }
}
private var cases = 0
private fun checkCase(condition: Boolean, message: String) { check(condition) { message }; cases++ }
private fun privateCall(instance: Any, name: String, vararg types: Class<*>): Method =
    instance.javaClass.getDeclaredMethod(name, *types).apply { isAccessible = true }

fun main(args: Array<String>) {
    val loader = CloseFriendRuntimeTestMarker::class.java.classLoader
    val accountA = CloseFriendRuntime.accountTag(loader)!!
    w41.z1.set("account-b")
    val accountB = CloseFriendRuntime.accountTag(loader)!!
    checkCase(accountA != accountB && accountA.length == 64 && accountB.length == 64, "account tags are distinct SHA-256 values")

    val idsA = setOf("wxid_alpha", "room@chatroom")
    val idsB = setOf("wxid_beta")
    val encoded = com.luckycry.blackearstud.config.CloseFriendOptions.Saved()
        .withIds(accountA, idsA).withIds(accountB, idsB).encode()
    val parsed = com.luckycry.blackearstud.config.CloseFriendOptions.parse(encoded)!!
    checkCase(parsed.ids(accountA) == idsA && parsed.ids(accountB) == idsB, "list is isolated per account")
    checkCase(com.luckycry.blackearstud.config.CloseFriendOptions.parse(encoded + " ") != null, "valid JSON whitespace is accepted")
    checkCase(com.luckycry.blackearstud.config.CloseFriendOptions.parse("{}") == null, "unknown schema is rejected")
    checkCase(runCatching { parsed.withIds(accountA, (0..500).map { "wxid_$it" }) }.isFailure, "more than 500 IDs is rejected")
    checkCase(!com.luckycry.blackearstud.config.CloseFriendOptions.validId("wxid_bad/quote'"), "unsafe identifier is rejected")

    val prefs = Prefs().apply {
        strings[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_DATA] = encoded
        booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_HISTORY] = true
    }
    val hooks = CapturingHooks()
    val runtime = CloseFriendRuntime(hooks, Application(), prefs) { _, _ -> }
    CloseFriendRuntime::class.java.getDeclaredField("loader").apply { isAccessible = true }.set(runtime, loader)
    val hiddenIds = privateCall(runtime, "hiddenIds", String::class.java)
    w41.z1.set("account-a")
    checkCase(hiddenIds.invoke(runtime, "rconversation") == idsA, "runtime resolves account A list")
    val revealA = com.luckycry.blackearstud.config.CloseFriendOptions.tempRevealKey(accountA)
    prefs.longs[revealA] = System.currentTimeMillis() + 5 * 60 * 1000L
    checkCase(hiddenIds.invoke(runtime, "rconversation") == emptySet<String>(), "account A temporary reveal applies")
    w41.z1.set("account-b")
    checkCase(hiddenIds.invoke(runtime, "rconversation") == idsB, "account A reveal does not reveal account B")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_CONTACTS] = true
    checkCase(hiddenIds.invoke(runtime, "rcontact") == idsB, "contact table uses the contact visibility switch")
    checkCase(hiddenIds.invoke(runtime, "message") == idsB, "message table uses the history visibility switch")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_CONTACTS] = false
    checkCase(hiddenIds.invoke(runtime, "rcontact") == emptySet<String>(), "disabled contact visibility switch disables masking")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_CONTACTS] = true
    val revealB = com.luckycry.blackearstud.config.CloseFriendOptions.tempRevealKey(accountB)
    prefs.longs[revealB] = System.currentTimeMillis() - 1L
    checkCase(hiddenIds.invoke(runtime, "rcontact") == idsB, "expired temporary reveal resumes masking")
    runtime.install(loader)
    val atClass = loader.loadClass("com.tencent.mm.ui.chatting.atsomeone.AtSomeoneLiveList")
    val atMethod = atClass.getDeclaredMethod("h", List::class.java)
    val atCallback = hooks.callbacks[atMethod]
    checkCase(atCallback != null, "reviewed AtSomeoneLiveList List -> List method is hooked")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_CONTACTS] = false
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_AT_SOMEONE] = true
    val hiddenAt = com.tencent.mm.ui.chatting.atsomeone.b(com.tencent.mm.storage.$contact_class("wxid_beta"))
    val visibleAt = com.tencent.mm.ui.chatting.atsomeone.b(com.tencent.mm.storage.$contact_class("wxid_gamma"))
    val notifyAllAt = com.tencent.mm.ui.chatting.atsomeone.b(com.tencent.mm.storage.$contact_class("notify@all"))
    val atItems = listOf(hiddenAt, visibleAt, notifyAllAt, "unknown-row", null)
    val atKey = com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_AT_SOMEONE
    val dataKey = com.luckycry.blackearstud.config.CloseFriendOptions.KEY_DATA
    prefs.booleans.remove(atKey)
    checkCase(atCallback!!.invoke(RecordingChain(listOf(atItems))) == "proceeded", "an absent @ switch defaults off")
    prefs.booleans[atKey] = true
    prefs.strings[dataKey] = parsed.withIds(accountB, idsB + "notify@all").encode()
    val atChain = RecordingChain(listOf(atItems))
    checkCase(atCallback.invoke(atChain) == "rewritten", "AtSomeone filter forwards only when a known hidden item is removed")
    val keptAtItems = atChain.forwarded?.get(0) as? List<*>
    checkCase(keptAtItems?.size == 4 && keptAtItems[0] === visibleAt && keptAtItems[1] === notifyAllAt &&
        keptAtItems[2] == "unknown-row" && keptAtItems[3] == null,
        "AtSomeone filter removes the matching ID and preserves unknown items and notify@all")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_AT_SOMEONE] = false
    checkCase(atChain.originalProceedCount == 0 && atChain.rewrittenProceedCount == 1 && atItems.size == 5 &&
        atItems.first() === hiddenAt, "original is called once with a copy; input is untouched")
    prefs.strings[dataKey] = encoded
    val atDisabledChain = RecordingChain(listOf(atItems))
    checkCase(atCallback.invoke(atDisabledChain) == "proceeded" && atDisabledChain.forwarded == null,
        "AtSomeone switch is independent and disabled by default")
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_AT_SOMEONE] = true
    prefs.longs[revealB] = System.currentTimeMillis() + 60_000L
    val atRevealChain = RecordingChain(listOf(atItems))
    checkCase(atCallback.invoke(atRevealChain) == "proceeded" && atRevealChain.forwarded == null,
        "temporary reveal disables AtSomeone masking for the current account")
    prefs.longs[revealB] = System.currentTimeMillis() - 1L
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.KEY_HIDE_CONTACTS] = true

    val noMatch = RecordingChain(listOf(listOf(visibleAt)))
    checkCase(atCallback.invoke(noMatch) == "proceeded" && noMatch.originalProceedCount == 1 && noMatch.forwarded == null,
        "unmatched list is not replaced")
    val brokenAt = com.tencent.mm.ui.chatting.atsomeone.b(com.tencent.mm.storage.$contact_class("throw"))
    val emptyAt = com.tencent.mm.ui.chatting.atsomeone.b(null)
    val mixed = RecordingChain(listOf(listOf(brokenAt, hiddenAt, emptyAt, hiddenAt)))
    checkCase(atCallback.invoke(mixed) == "rewritten" && mixed.forwarded?.single() == listOf(brokenAt, emptyAt),
        "failed getters and absent contacts are retained while duplicate hidden items are removed")
    val unreadable = object : AbstractList<Any?>() {
        override val size = 1
        override fun get(index: Int): Any? = throw ConcurrentModificationException()
    }
    checkCase(atCallback.invoke(RecordingChain(listOf(unreadable))) == "proceeded", "changed snapshot fails open")
    val hostError = IllegalArgumentException("host failure")
    val failingHost = object : RecordingChain(listOf(atItems)) {
        override fun proceed(args: Array<Any?>): Any? { super.proceed(args); throw hostError }
    }
    checkCase(runCatching { atCallback.invoke(failingHost) }.exceptionOrNull() === hostError &&
        failingHost.rewrittenProceedCount == 1 && failingHost.originalProceedCount == 0, "never retry original host exceptions")
    w41.z1.set("account-a")
    prefs.longs[revealA] = 0L
    checkCase(atCallback.invoke(RecordingChain(listOf(atItems))) == "proceeded", "account switch invalidates cached @ IDs")
    w41.z1.set("")
    checkCase(atCallback.invoke(RecordingChain(listOf(atItems))) == "proceeded", "unknown account passes through")
    w41.z1.set("account-b")
    prefs.longs[revealB] = Long.MAX_VALUE
    checkCase(atCallback.invoke(RecordingChain(listOf(atItems))) == "rewritten", "out-of-window deadline cannot reveal")
    prefs.longs[revealB] = 0L
    val shape = privateCall(runtime, "shape", Method::class.java)
    val database = loader.loadClass("com.tencent.wcdb.database.SQLiteDatabase")
    val query = shape.invoke(runtime, database.getDeclaredMethod("query", String::class.java,
        Array<String>::class.java, String::class.java, Array<String>::class.java))!!
    val queryFactory = shape.invoke(runtime, database.getDeclaredMethod("queryWithFactory", Any::class.java,
        String::class.java, Array<String>::class.java, String::class.java, Array<String>::class.java))!!
    val rawQuery = shape.invoke(runtime, database.getDeclaredMethod("rawQuery", String::class.java,
        Array<String>::class.java))!!
    val rawFactory = shape.invoke(runtime, database.getDeclaredMethod("rawQueryWithFactory", Any::class.java,
        String::class.java, Array<String>::class.java, Any::class.java))!!
    fun shapeField(value: Any, field: String): Any? = value.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(value)
    checkCase(shapeField(query, "raw") == false && shapeField(query, "index") == 0 && shapeField(query, "selectionIndex") == 2,
        "query signature identifies table and selection arguments")
    checkCase(shapeField(queryFactory, "raw") == false && shapeField(queryFactory, "index") == 1 && shapeField(queryFactory, "selectionIndex") == 3,
        "queryWithFactory signature identifies table and selection arguments")
    checkCase(shapeField(rawQuery, "raw") == true && shapeField(rawQuery, "index") == 0,
        "rawQuery signature identifies SQL")
    checkCase(shapeField(rawFactory, "raw") == true && shapeField(rawFactory, "index") == 1,
        "rawQueryWithFactory signature identifies SQL")

    val rewrite = privateCall(runtime, "rewriteRawQuery", String::class.java)
    val rawHook = hooks.callbacks.getValue(database.getDeclaredMethod("rawQuery", String::class.java, Array<String>::class.java))
    val ftsProbe = "SELECT FTS5MetaContact.docid, type, subtype, entity_id, aux_index, timestamp FROM FTS5MetaContact NOT INDEXED JOIN FTS5IndexContact ON (FTS5MetaContact.docid = FTS5IndexContact.rowid) WHERE FTS5IndexContact MATCH ? ORDER BY timestamp LIMIT 10;"
    val simple = listOf(ftsProbe, arrayOf("hello"))
    val plainSimple = listOf("SELECT * FROM rcontact", null)
    val nestedRead = RecordingChain(simple)
    var reads = 0
    w41.z1.onRead = Runnable {
        reads++
        if (reads == 1) rawHook(nestedRead)
    }
    prefs.strings.remove(dataKey)
    checkCase(rawHook(RecordingChain(plainSimple)) == "proceeded" && reads == 0, "ordinary list queries bypass account lookup")
    prefs.strings[dataKey] = com.luckycry.blackearstud.config.CloseFriendOptions.Saved().encode()
    checkCase(rawHook(RecordingChain(plainSimple)) == "proceeded" && reads == 0, "ordinary list queries bypass SQL analysis")
    prefs.strings[dataKey] = encoded
    prefs.booleans[com.luckycry.blackearstud.config.CloseFriendOptions.Switch.MAIN_SEARCH.key] = true
    checkCase(rawHook(RecordingChain(simple)) == "rewritten" && reads == 1 && nestedRead.originalProceedCount == 1 &&
        nestedRead.forwarded == null, "host account lookup's own queries do not recursively filter")
    w41.z1.onRead = null
    checkCase(rawHook(RecordingChain(simple)) == "rewritten", "reentrancy guard clears for the next host query")
    val interceptTable = privateCall(runtime, "interceptTable", XposedInterface.Chain::class.java,
        Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
    val tableChain = RecordingChain(listOf("rcontact", arrayOf("username"), "type=1", null))
    checkCase(interceptTable.invoke(runtime, tableChain, 0, 2) == "proceeded" &&
        tableChain.forwarded == null,
        "table list queries stay in the native adapter for temporary reveal")
    val interceptRaw = privateCall(runtime, "interceptRaw", XposedInterface.Chain::class.java, Int::class.javaPrimitiveType!!)
    val rawChain = RecordingChain(listOf(ftsProbe, arrayOf("hello")))
    checkCase(interceptRaw.invoke(runtime, rawChain, 0) == "rewritten" &&
        (rawChain.forwarded?.get(0) as String).contains("NOT IN ('wxid_beta')"),
        "raw FTS query interceptor forwards rewritten SQL")
    val nested = object : RecordingChain(listOf(ftsProbe, arrayOf("hello"))) {
        override fun proceed(args: Array<Any?>): Any? {
            val inner = RecordingChain(args.toList())
            checkCase(interceptRaw.invoke(runtime, inner, 0) == "proceeded" && inner.forwarded == null, "WCDB delegation filters only once")
            return super.proceed(args)
        }
    }
    checkCase(interceptRaw.invoke(runtime, nested, 0) == "rewritten", "outer raw hook receives a single rewrite")
    prefs.booleans.remove(com.luckycry.blackearstud.config.CloseFriendOptions.Switch.MAIN_SEARCH.key)
    val commentSelection = RecordingChain(listOf("rcontact", null, "type=1 -- trailing", null))
    checkCase(interceptTable.invoke(runtime, commentSelection, 0, 2) == "proceeded", "table selection comments pass through")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM rcontact ORDER BY username LIMIT 20") ==
        "SELECT * FROM rcontact WHERE (username NOT IN ('wxid_beta')) ORDER BY username LIMIT 20", "no-WHERE sort boundary")
    val original = "SELECT * FROM rconversation WHERE name='semi;colon' AND (kind=1 OR kind=2) ORDER BY username;"
    val filtered = rewrite.invoke(runtime, original) as String
    checkCase(filtered.contains("WHERE (name='semi;colon' AND (kind=1 OR kind=2)) AND (username NOT IN ('wxid_beta')) ORDER BY username;"),
        "WHERE predicate and OR group are safely parenthesized")
    val noWhere = rewrite.invoke(runtime, "SELECT * FROM message;") as String
    checkCase(noWhere == "SELECT * FROM message WHERE (talker NOT IN ('wxid_beta'));", "query without WHERE gets a filter before semicolon")
    val join = "SELECT * FROM rcontact a JOIN rconversation b ON a.username=b.username"
    checkCase(rewrite.invoke(runtime, join) == null, "unknown joins fail open")
    val commaJoin = "SELECT * FROM rcontact a, rconversation b WHERE a.username=b.username"
    checkCase(rewrite.invoke(runtime, commaJoin) == null, "comma joins fail open before adding an ambiguous column")
    val commaProjection = "SELECT username,type FROM rcontact WHERE verifyFlag=0"
    checkCase((rewrite.invoke(runtime, commaProjection) as String).contains("username NOT IN ('wxid_beta')"),
        "commas in a SELECT projection do not suppress safe single-table filtering")
    val commentMarkersInString = "SELECT * FROM rcontact WHERE username='wxid--x' AND nickname='wxid/*x*/'"
    checkCase((rewrite.invoke(runtime, commentMarkersInString) as String).contains("username NOT IN ('wxid_beta')"),
        "comment-like text inside SQL strings does not bypass contact filtering")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM rcontact WHERE type=1 -- real comment") == null,
        "actual SQL comments remain fail-open")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM rcontact WHERE type=1; SELECT 1 FROM other") == null,
        "multiple SQL statements remain fail-open instead of leaving a partial mask")
    val backslashBeforeQuote = "SELECT 'x\\', username FROM rcontact WHERE type=1"
    checkCase((rewrite.invoke(runtime, backslashBeforeQuote) as String).contains("username NOT IN ('wxid_beta')"),
        "SQLite backslash before a closing quote does not hide the top-level FROM")
    val picker = "SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername FROM rcontact " +
        "WHERE verifyFlag=0 AND (type & 8)=0 AND (type & 32)=0 AND (type & 1)!=0 AND encryptUsername!='' " +
        "AND username NOT LIKE '%@chatroom' AND username NOT LIKE '%@im.chatroom' ORDER BY username LIMIT 5000"
    checkCase(rewrite.invoke(runtime, picker) == null, "only the module picker SQL is exempt")
    val pickerWithNonFriends = "SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername FROM rcontact " +
        "WHERE verifyFlag=0 AND (type & 8)=0 AND (type & 32)=0 " +
        "AND username NOT LIKE '%@chatroom' AND username NOT LIKE '%@im.chatroom' ORDER BY username LIMIT 5000"
    checkCase(rewrite.invoke(runtime, pickerWithNonFriends) == null, "module picker non-friend query is exempt too")
    checkCase(rewrite.invoke(runtime, pickerWithNonFriends.lowercase().replace(" ", "   \n")) == null,
        "picker exemption normalizes keyword case and whitespace")
    val pickerChain = RecordingChain(listOf(pickerWithNonFriends, null))
    checkCase(interceptRaw.invoke(runtime, pickerChain, 0) == "proceeded" && pickerChain.originalProceedCount == 1 && pickerChain.forwarded == null,
        "raw hook runs the module picker unchanged")
    val similarSearch = "SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername FROM rcontact WHERE type=1"
    checkCase((rewrite.invoke(runtime, similarSearch) as String).contains("username NOT IN ('wxid_beta')"),
        "other contact searches remain filtered")
    val o = com.luckycry.blackearstud.config.CloseFriendOptions
    val mainKey = com.luckycry.blackearstud.config.CloseFriendOptions.Switch.MAIN_SEARCH.key
    val singleKey = com.luckycry.blackearstud.config.CloseFriendOptions.Switch.SINGLE_SEARCH.key
    val fts = "SELECT FTS5MetaContact.docid, type, subtype, entity_id, aux_index, timestamp FROM FTS5MetaContact NOT INDEXED JOIN FTS5IndexContact ON (FTS5MetaContact.docid = FTS5IndexContact.rowid) WHERE FTS5IndexContact MATCH ? ORDER BY timestamp LIMIT 10;"
    checkCase(rewrite.invoke(runtime, fts) == null, "search is opt-in, independent of contact filter")
    prefs.booleans[mainKey] = true
    val result = rewrite.invoke(runtime, fts) as String
    checkCase(result.endsWith("(FTS5IndexContact MATCH ?) AND (aux_index IS NULL OR aux_index NOT IN ('wxid_beta')) ORDER BY timestamp LIMIT 10;"), "FTS bindings and order preserved")
    checkCase(rewrite.invoke(runtime, fts.replace("MetaContact", "MetaUnknown")) == null, "unknown FTS family")
    checkCase(rewrite.invoke(runtime, fts.replace("aux_index,", "foo,")) == null, "unexpected projection")
    checkCase(rewrite.invoke(runtime, fts + " SELECT 1") == null, "reject FTS batches")
    checkCase(rewrite.invoke(runtime, fts.replace("FTS5IndexContact", "OtherTable")) == null, "reject unrelated join")
    checkCase(rewrite.invoke(runtime, fts.replace(" WHERE", " JOIN unknown u ON (1=1) WHERE")) == null, "reject extra joins")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM rcontact WHERE username=?") == null, "never mask one contact lookup")
    val plainRaw = RecordingChain(listOf("SELECT * FROM rcontact WHERE type=1", null))
    checkCase(interceptRaw.invoke(runtime, plainRaw, 0) == "proceeded" &&
        plainRaw.originalProceedCount == 1 && plainRaw.forwarded == null,
        "ordinary list raw queries stay in the native adapter for temporary reveal")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM rconversation WHERE username='wxid_beta' LIMIT 1") == null, "do not make sync miss a conversation")
    checkCase(rewrite.invoke(runtime, "SELECT * FROM message WHERE msgSvrId = ?") == null, "keep message primary key lookup")
    val direct = RecordingChain(listOf("rcontact", null, "username = ?", arrayOf("wxid_beta")))
    checkCase(interceptTable.invoke(runtime, direct, 0, 2) == "proceeded", "retain direct table lookup")
    val cte = "WITH top_conv AS (   SELECT aux_index, MAX(timestamp) AS max_ts   FROM FTS5MetaMessage NOT INDEXED JOIN FTS5IndexMessage ON (FTS5MetaMessage.docid = FTS5IndexMessage.rowid)   WHERE FTS5IndexMessage MATCH 'hello'   AND status >= 0   GROUP BY aux_index   ORDER BY max_ts DESC   LIMIT 1 ) SELECT m.aux_index, m.entity_id, m.subtype, m.type, m.timestamp, CASE WHEN m.subtype = 44 THEN (SELECT content FROM FTS5IndexMessage WHERE rowid = m.docid) ELSE NULL END AS record_content FROM FTS5MetaMessage m JOIN top_conv t ON (m.aux_index = t.aux_index AND m.timestamp = t.max_ts) WHERE m.status >= 0 ORDER BY m.timestamp DESC;"
    val top = rewrite.invoke(runtime, cte) as String
    checkCase(top.contains("NOT IN ('wxid_beta')) AND FTS5IndexMessage MATCH"), "hide before top_conv limit")
    checkCase(rewrite.invoke(runtime, cte.replace("top_conv", "unrelated")) == null, "do not filter unknown CTEs")
    java.io.File(args.single()).writeText(listOf(fts, result, cte, top).joinToString("\n"))
    for (page in listOf(com.luckycry.blackearstud.config.CloseFriendOptions.Surface.SELECTOR,
            com.luckycry.blackearstud.config.CloseFriendOptions.Surface.STORAGE)) {
        o.surface = page
        checkCase(rewrite.invoke(runtime, fts) == null && rewrite.invoke(runtime, cte) == null &&
            rewrite.invoke(runtime, "SELECT * FROM rcontact") == null && rewrite.invoke(runtime, "SELECT * FROM message") == null,
            "storage and picker model indices stay unchanged")
    }
    o.surface = com.luckycry.blackearstud.config.CloseFriendOptions.Surface.ORDINARY
    val msg = "SELECT type, subtype, entity_id, aux_index, MAX(timestamp) as maxTime, count(aux_index) as msgCount, talker, FTS5MetaMessage.docid FROM FTS5MetaMessage NOT INDEXED JOIN FTS5IndexMessage ON (FTS5MetaMessage.docid = FTS5IndexMessage.rowid) WHERE FTS5IndexMessage MATCH 'group' AND status >= 0 GROUP BY aux_index;"
    checkCase((rewrite.invoke(runtime, msg) as String).endsWith("NOT IN ('wxid_beta')) GROUP BY aux_index;"), "filter messages before aggregation")
    o.surface = com.luckycry.blackearstud.config.CloseFriendOptions.Surface.SINGLE_SEARCH
    checkCase(rewrite.invoke(runtime, msg) == null && rewrite.invoke(runtime, "SELECT * FROM message") == null, "single search disabled")
    prefs.booleans[singleKey] = true
    checkCase(rewrite.invoke(runtime, msg) != null && rewrite.invoke(runtime, "SELECT * FROM message") != null, "single search enabled")
    prefs.longs[revealB] = System.currentTimeMillis() + 60_000L
    checkCase(rewrite.invoke(runtime, msg) == null, "temporary reveal also skips FTS")
    prefs.longs[revealB] = 0L
    o.surface = com.luckycry.blackearstud.config.CloseFriendOptions.Surface.ORDINARY
    o.overrideHistory(accountB, "wxid_beta", true)
    checkCase(rewrite.invoke(runtime, "SELECT * FROM message") == null && rewrite.invoke(runtime, "SELECT * FROM rcontact") != null, "reveal just the target chat")
    checkCase(o.historyIds(accountA, idsA, true) == idsA, "no cross-account reveal")
    checkCase(o.historyIds(accountB, idsB, true, System.currentTimeMillis()+300001L) == idsB, "single chat reveal expires")
    o.overrideHistory(accountB, "wxid_beta", false)
    checkCase(o.historyIds(accountB, idsB, false) == idsB, "manual #hide")
    o.overrideHistory(accountB, "wxid_beta", true, 100L)
    checkCase(o.historyIds(accountB, idsB, false, 200L).isEmpty(), "temporary #show of a manual mask")
    checkCase(o.historyIds(accountB, idsB, false, 300100L) == idsB, "#show expiry restores manual mask even with global history off")
    o.overrideHistory(accountB, "wxid_gamma", false)
    val pair = idsB + "wxid_gamma"
    checkCase(o.historyIds(accountB, pair, false) == pair, "manual masks on two chats do not replace each other")
    checkCase(o.historyIds(accountA, pair, false).isEmpty(), "manual masks do not affect other accounts")
    o.resetHistory()
    checkCase(o.historyIds(accountB, idsB, false).isEmpty(), "manual override cleared")
    println("PASS $cases real CloseFriendOptions/CloseFriendRuntime JVM cases (minimal Android/libxposed and reviewed AtSomeone ABI stubs; not WeChat/device tests)")
}
private object CloseFriendRuntimeTestMarker
""".replace("w41.z1", account_class).replace("$contact_class", contact_class))

subprocess.run(["javac", "-d", str(classes), str(account_java)], check=True)
compiler = artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.20")
stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.20")
coroutines = artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2")
annotations = artifact("org.jetbrains", "annotations", "13.0")
reflect = artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10")
runtime = ":".join([str(classes), stdlib, annotations, str(args.json_jar)])
sources = [
    src / "android/content/SharedPreferences.kt", src / "android/app/Application.kt",
    src / "android/database/Cursor.kt", src / "com/tencent/wcdb/database/SQLiteDatabase.kt",
    src / contact_owner / "f2.kt", src / "com/tencent/mm/contact/s.kt",
    src / "com/tencent/mm/storage" / f"{contact_class}.kt",
    src / "com/tencent/mm/ui/chatting/atsomeone/b.kt",
    src / "com/tencent/mm/ui/chatting/atsomeone/AtSomeoneLiveList.kt",
    src / "io/github/libxposed/api/XposedInterface.kt", test,
    overlay / "config/CloseFriendOptions.kt", overlay / "xposed/CloseFriendRuntime.kt",
]
subprocess.run([
    "java", "-cp", ":".join([compiler, stdlib, coroutines, annotations, reflect]),
    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "21",
    "-classpath", runtime, "-d", str(classes), *map(str, sources),
], check=True)
sql = work / 'queries.txt'
subprocess.run(["java", "-cp", runtime, "com.luckycry.blackearstud.xposed.CloseFriendRuntimeTestKt", str(sql)], check=True)
contact, hidden_contact, cte, hidden_cte = sql.read_text().splitlines()
db = sqlite3.connect(':memory:')
for kind in ('Contact', 'Message'):
    db.execute(f'CREATE VIRTUAL TABLE FTS5Index{kind} USING fts5(content)')
    db.execute(f'CREATE TABLE FTS5Meta{kind}(docid INTEGER PRIMARY KEY, type, subtype, entity_id, aux_index, timestamp, status)')
    for n, user in enumerate(('wxid_other', 'wxid_beta'), 1):
        db.execute(f'INSERT INTO FTS5Index{kind}(rowid, content) VALUES (?,?)', (n,'hello'))
        db.execute(f'INSERT INTO FTS5Meta{kind} VALUES (?,1,44,?,?,?,0)', (n,n,user,n))
assert [r[4] for r in db.execute(contact, ('hello',))] == ['wxid_other', 'wxid_beta']
assert [r[4] for r in db.execute(hidden_contact, ('hello',))] == ['wxid_other']
assert [r[0] for r in db.execute(cte)] == ['wxid_beta']
assert [r[0] for r in db.execute(hidden_cte)] == ['wxid_other']
assert db.execute('SELECT COUNT(*) FROM FTS5MetaMessage').fetchone() == (2,)
db.close()
print('PASS SQLite FTS5: generated contact and recent-conversation SQL, stable bindings, before-LIMIT exclusion')
print(f"Temporary {args.engine} JVM close-friend test output:", work)
