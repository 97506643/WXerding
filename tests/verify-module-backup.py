#!/usr/bin/env python3
"""Offline JVM regression: set BLACK_EAR_STUD_BUILD_ENV, then run python3 tests/verify-module-backup.py.

Compile each overlay's actual archive, UI preferences and keys without theme readers.
Only Context, SharedPreferences and the HostSettingsStore boundary are doubles.
No real user data, Android, Gradle, network or generated engine sources are used.
"""
from pathlib import Path
from types import SimpleNamespace
import os
import runpy
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ENV = Path(os.environ.get('BLACK_EAR_STUD_BUILD_ENV', ROOT.parent / 'blackearstud-build-env'))
SRC = Path('app/src/main/java/com/luckycry/blackearstud')

ANDROID = r'''package android.content
import java.io.File

class Context(val root: File) {
    companion object { const val MODE_PRIVATE = 0 }
    val filesDir = root.resolve("files").apply { check(mkdirs()) }
    var noBackupFilesDir = root.resolve("no_backup").apply { check(mkdirs()) }
    val prefs = mutableMapOf<String, SharedPreferences>()
    var blockThemeMetadata = false
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        check(mode == MODE_PRIVATE)
        check(!blockThemeMetadata || name != "blackearstud.wechat_theme.metadata.v1") {
            "Backup must not read or write theme metadata"
        }
        return prefs.getOrPut(name) { SharedPreferences() }
    }
}

class SharedPreferences {
    var memory: Map<String, Any> = emptyMap()
    var disk: Map<String, Any> = emptyMap()
    val all get() = memory.toMap()
    var commits = 0
    var failNext = false
    fun seed(values: Map<String, Any>) { memory = values; disk = values }
    fun getString(key: String, fallback: String?) = memory[key] as String? ?: fallback
    fun edit() = Editor()
    inner class Editor {
        private val next = memory.toMutableMap()
        fun clear() = apply { next.clear() }
        fun putBoolean(key: String, value: Boolean) = apply { next[key] = value }
        fun putString(key: String, value: String) = apply { next[key] = value }
        fun putInt(key: String, value: Int) = apply { next[key] = value }
        fun putLong(key: String, value: Long) = apply { next[key] = value }
        fun putFloat(key: String, value: Float) = apply { next[key] = value }
        fun putStringSet(key: String, value: Set<String>) = apply { next[key] = value }
        fun commit(): Boolean {
            commits++
            memory = next.toMap() // Android can expose the candidate even on failed disk writes.
            if (failNext) { failNext = false; return false }
            disk = memory
            return true
        }
    }
}
'''

STORE = r'''package com.luckycry.blackearstud.config
class HostSettingsStore(var values: Map<String, Any>) {
    var writes = 0
    var failNext = false
    fun backupSnapshot() = values.toMap()
    fun restoreBackup(next: Map<String, Any>): Boolean {
        writes++
        values = next.toMap()
        if (failNext) { failNext = false; return false }
        return true
    }
}
'''

TEST = r'''package com.luckycry.blackearstud.ui
import android.content.Context
import com.luckycry.blackearstud.config.HostSettingsStore
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.config.WechatThemeOptions.KEY_ENABLED
import com.luckycry.blackearstud.config.WeKitPortKeys.QR_PREFS
import com.luckycry.blackearstud.config.WeKitPortKeys.QR_RECORDS
import com.luckycry.blackearstud.ui.ModuleUiStyle
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.*
import org.json.JSONArray
import org.json.JSONObject

private const val UI = "blackearstud_module_ui"
private const val DRAWER = "blackearstud.drawer.layout.v1"
private const val META = "blackearstud.wechat_theme.metadata.v1"
private const val COVER = "blackear.drawer.cover.png"
private const val THEMES = "blackearstud-wechat-theme-v1"
private const val CURRENT = "imm_theme/素材/bg.bin"
private const val HISTORY = "thememuse_saved/first/config.json"
private const val MANIFEST = "manifest.json"
private const val STYLE = "interface_style"
private const val TRANSITION = ModuleUiStyle.KEY_PAGE_TRANSITION
private val host = mapOf(KEY_ENABLED to true, "flag" to false, "size" to 2.5f,
    "count" to 7, "revision" to 9007199254740993L, "title" to "测试\ntext",
    WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR to true, WechatThemeOptions.KEY_LIQUID_REFRACTION to false,
    WechatThemeOptions.KEY_CHAT_QUICK_BAR to true, "wekit_qr_code_record" to true)
private val drawer = mapOf("cards" to "clock,weather", "actions" to "friend,module", "grid" to true,
    "source" to false, "lunar" to true, "onlineQuote" to false, "mode" to 2, "height" to 300)
private val qr = mapOf(QR_RECORDS to """[{"url":"fixture:样例","time":1234}]""")
private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02x".format(it) }
private fun zip(items: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z -> items.forEach { (name, bytes) ->
        z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry()
    } }
    return out.toByteArray()
}
private fun repack(items: Map<String, ByteArray>, version: Int = 2): ByteArray {
    val payload = items - MANIFEST
    val rows = JSONArray()
    payload.forEach { (name, bytes) ->
        rows.put(JSONObject().put("name", name).put("size", bytes.size).put("sha256", sha(bytes)))
    }
    val manifest = JSONObject().put("format", "blackearstud-module-backup").put("version", version)
        .put("entries", rows).toString().toByteArray()
    return zip(linkedMapOf(MANIFEST to manifest) + payload)
}
private fun unpack(bytes: ByteArray, version: Int = 2): Map<String, ByteArray> {
    val items = linkedMapOf<String, ByteArray>()
    ZipInputStream(bytes.inputStream()).use { z ->
        while (true) {
            val entry = z.nextEntry ?: break
            check(items.put(entry.name, z.readBytes()) == null)
        }
    }
    check(items.keys.first() == MANIFEST)
    val manifest = JSONObject(items.getValue(MANIFEST).decodeToString())
    check(manifest.getString("format") == "blackearstud-module-backup" && manifest.getInt("version") == version)
    val rows = manifest.getJSONArray("entries")
    check(rows.length() == items.size - 1)
    val seen = mutableSetOf<String>()
    for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        val name = row.getString("name")
        val data = items.getValue(name)
        check(name != MANIFEST && seen.add(name) && row.getLong("size") == data.size.toLong())
        check(row.getString("sha256") == sha(data)) { "Inconsistent digest for $name" }
    }
    return items
}
private fun File.put(bytes: ByteArray) { parentFile.mkdirs(); writeBytes(bytes) }
private class Fixture(root: File, values: Map<String, Any> = mapOf(KEY_ENABLED to false, "old" to 123)) {
    val context = Context(root)
    val files = context.filesDir
    val store = HostSettingsStore(values)
    fun pref(name: String) = context.getSharedPreferences(name, 0)
    init {
        pref(UI).seed(mapOf(STYLE to "weui"))
        pref(DRAWER).seed(mapOf<String, Any>("mode" to 1, "quoteAt" to 55L))
        pref(QR_PREFS).seed(mapOf(QR_RECORDS to "[]"))
        pref(META).seed(emptyMap())
        pref("unrelated").seed(mapOf("test" to "unrelated"))
        files.resolve("plugins/demo/main.java").put("excluded".toByteArray())
        files.resolve("cache/fixture").put(byteArrayOf(9))
    }
    fun oldFiles() {
        for (dir in listOf(THEMES, "imm_theme", "thememuse_saved")) files.resolve("$dir/old").put(byteArrayOf(42))
        files.resolve(CURRENT).put(byteArrayOf(43))
        files.resolve(HISTORY).put(byteArrayOf(44))
        pref(META).seed(mapOf("active" to "f".repeat(64)))
        context.noBackupFilesDir.resolve(COVER).put(byteArrayOf(42))
    }
    private fun <T> withoutThemeAccess(block: () -> T): T {
        context.blockThemeMetadata = true
        try { return block() } finally { context.blockThemeMetadata = false }
    }
    fun export() = withoutThemeAccess {
        ByteArrayOutputStream().also { ModuleBackupArchive.export(context, store, it) }.toByteArray()
    }
    fun restore(bytes: ByteArray) = withoutThemeAccess { ModuleBackupArchive.restore(context, store, bytes.inputStream()) }
    fun themeState() = Triple(store.values.filterKeys { it == KEY_ENABLED }, pref(META).all to pref(META).disk,
        listOf(THEMES, "imm_theme", "thememuse_saved").associateWith { name ->
            val tree = files.resolve(name)
            if (!tree.exists()) null else tree.walkTopDown().associate {
                it.relativeTo(tree).path to if (it.isFile) sha(it.readBytes()) else "dir"
            }
        })
    fun state() = Triple(store.backupSnapshot(), context.prefs.mapValues { it.value.all to it.value.disk },
        context.root.walkTopDown().associate { it.relativeTo(context.root).path to if (it.isFile) sha(it.readBytes()) else "dir" })
    fun writes() = store.writes to context.prefs.values.sumOf { it.commits }
    fun clean() = check(files.listFiles()!!.none { it.name.startsWith(".blackearstud-backup-") })
}

fun main(args: Array<String>) {
    val root = File(args.single())
    val source = Fixture(root.resolve("source"), host)
    source.pref(UI).seed(mapOf(STYLE to "shadcn", TRANSITION to ModuleUiStyle.PageTransition.FADE.id))
    source.pref(DRAWER).seed(drawer + mapOf("quote" to "transient", "from" to "cached", "quoteAt" to 7L))
    source.pref(QR_PREFS).seed(qr)
    val club = zip(mapOf("info.json" to """{"name":"本地样例"}""".toByteArray(), "icon.png" to byteArrayOf(1,2)))
    val legacy = zip(mapOf("settings.json" to "{}".toByteArray()))
    val active = sha(club)
    source.pref(META).seed(mapOf("active" to active))
    for (data in listOf(club, legacy)) source.files.resolve("$THEMES/${sha(data)}.zip").put(data)
    source.files.resolve("$THEMES/work.pending").put(byteArrayOf(7))
    val cover = byteArrayOf(0, -1, 12, 45)
    source.context.noBackupFilesDir.resolve(COVER).put(cover)
    val current = kotlin.random.Random(42).nextBytes(32768)
    val history = "{\"fixture\":1}".toByteArray()
    source.files.resolve(CURRENT).put(current)
    source.files.resolve(HISTORY).put(history)
    val before = source.state()
    val backup = source.export()
    check(source.state() == before && source.writes() == (0 to 0))
    val items = unpack(backup)
    check(items.keys == setOf(MANIFEST, "prefs/host.json", "prefs/ui.json", "prefs/wekit.json", "prefs/drawer.json",
        "assets/drawer-cover.png"))
    val hostRows = JSONObject(items.getValue("prefs/host.json").decodeToString()).getJSONArray("entries")
    check((0 until hostRows.length()).map { hostRows.getJSONObject(it).getString("key") }.toSet() == host.keys - KEY_ENABLED)
    val rows = JSONObject(items.getValue("prefs/drawer.json").decodeToString()).getJSONArray("entries")
    check((0 until rows.length()).map { rows.getJSONObject(it).getString("key") }.toSet() == drawer.keys)
    val target = Fixture(root.resolve("target"))
    target.oldFiles()
    val localThemes = target.themeState()
    target.restore(backup); target.clean()
    check(target.store.values == host + (KEY_ENABLED to false) && target.pref(UI).disk ==
        mapOf(STYLE to "shadcn", TRANSITION to ModuleUiStyle.PageTransition.FADE.id))
    check(ModuleUiStyle.read(target.context) == ModuleUiStyle.Kind.SHADCN &&
        ModuleUiStyle.readPageTransition(target.context) == ModuleUiStyle.PageTransition.FADE)
    check(target.pref(DRAWER).disk == drawer && target.pref(QR_PREFS).disk == qr)
    check(target.themeState() == localThemes && target.pref(META).commits == 0)
    check(target.pref("unrelated").commits == 0 && target.files.resolve("plugins/demo/main.java").readText() == "excluded")
    for (data in listOf(club, legacy)) check(!target.files.resolve("$THEMES/${sha(data)}.zip").exists())
    check(target.context.noBackupFilesDir.resolve(COVER).readBytes().contentEquals(cover))
    val empty = Fixture(root.resolve("empty"), host)
    empty.pref(META).seed(mapOf("active" to active))
    check(unpack(empty.export()).keys == items.keys - "assets/drawer-cover.png")
    check(target.restore(empty.export()).warning == null); target.clean()
    check(target.store.values == host + (KEY_ENABLED to false) && target.themeState() == localThemes)
    check(!target.context.noBackupFilesDir.resolve(COVER).exists())
    println("PASS v2 exact non-theme manifest, all non-theme keys, theme preservation and optional cover")

    val failures = mutableListOf<String>()
    fun test(name: String, block: () -> Unit) {
        try { block(); println("PASS $name") } catch (e: Exception) {
            failures.add(name); System.err.println("FAIL $name: $e"); e.printStackTrace()
        }
    }
    for (transition in ModuleUiStyle.PageTransition.values()) test("UI transition round-trip: ${transition.id}") {
        val original = Fixture(root.resolve("transition-source-${transition.id}"))
        val values = mapOf(STYLE to "shadcn", TRANSITION to transition.id)
        original.pref(UI).seed(values)
        val beforeExport = original.state()
        val data = original.export()
        unpack(data)
        check(original.state() == beforeExport && original.writes() == (0 to 0))
        val restored = Fixture(root.resolve("transition-target-${transition.id}"))
        restored.restore(data); restored.clean()
        check(restored.pref(UI).disk == values && ModuleUiStyle.read(restored.context) == ModuleUiStyle.Kind.SHADCN)
        check(ModuleUiStyle.readPageTransition(restored.context) == transition)
    }
    test("canonical parent alias remains usable") {
        // Android may expose filesDir through /data/user/0 with a canonical /data/data ancestor.
        val physical = root.resolve("parent-real").apply { check(mkdirs()) }
        val alias = root.resolve("parent-alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(), physical.toPath())
        val original = Fixture(alias.resolve("source"))
        original.files.resolve(CURRENT).put(current)
        original.files.resolve(HISTORY).put(history)
        original.context.noBackupFilesDir.resolve(COVER).put(cover)
        val data = original.export()
        val archived = unpack(data)
        check(archived.keys == items.keys && archived.getValue("assets/drawer-cover.png").contentEquals(cover))
        val restored = Fixture(alias.resolve("target"))
        restored.oldFiles()
        val themeBefore = restored.themeState()
        restored.restore(data); restored.clean()
        check(restored.themeState() == themeBefore)
        check(restored.context.noBackupFilesDir.resolve(COVER).readBytes().contentEquals(cover))
    }
    val malformedTheme = zip(mapOf("../bad.png" to byteArrayOf(5, 6)))
    test("export ignores damaged themes and invalid nested archive paths") {
        val original = Fixture(root.resolve("damaged-theme"), host)
        for (themeData in listOf(malformedTheme, byteArrayOf(3, 4, 5))) {
            original.files.resolve("$THEMES/${sha(themeData)}.zip").put(themeData)
        }
        original.pref(META).seed(mapOf("active" to sha(malformedTheme)))
        val beforeExport = original.state()
        check(unpack(original.export()).keys == items.keys - "assets/drawer-cover.png")
        check(original.state() == beforeExport && original.writes() == (0 to 0))
    }
    test("export ignores a linked archive inside the theme directory") {
        val original = Fixture(root.resolve("theme-child-link"))
        val outside = root.resolve("theme-child-outside").apply { check(mkdirs()) }
        val themeData = malformedTheme
        val themeHash = sha(themeData)
        val payload = outside.resolve("$themeHash.zip").apply { writeBytes(themeData) }
        val link = original.files.resolve("$THEMES/$themeHash.zip")
        link.parentFile.mkdirs()
        java.nio.file.Files.createSymbolicLink(link.toPath(), payload.toPath())
        check(unpack(original.export()).keys == items.keys - "assets/drawer-cover.png")
        check(original.writes() == (0 to 0) && payload.readBytes().contentEquals(themeData))
    }
    for (dir in listOf(THEMES, "imm_theme", "thememuse_saved")) {
        for (treeRoot in listOf(true, false)) test("ignore theme symlink: $dir root=$treeRoot") {
            val original = Fixture(root.resolve("symlink-$dir-$treeRoot"))
            val outside = root.resolve("outside-$dir-$treeRoot").apply { check(mkdirs()) }
            val payload = outside.resolve("asset.bin").apply { writeBytes(current) }
            val link = original.files.resolve(if (treeRoot) dir else "$dir/link.bin")
            link.parentFile.mkdirs()
            java.nio.file.Files.createSymbolicLink(link.toPath(), (if (treeRoot) outside else payload).toPath())
            check(unpack(original.export()).keys == items.keys - "assets/drawer-cover.png")
            check(original.writes() == (0 to 0))
            original.restore(backup); original.clean()
            check(java.nio.file.Files.isSymbolicLink(link.toPath()) && payload.readBytes().contentEquals(current))
            check(original.pref(META).commits == 0)
        }
    }
    for (linkedParent in listOf(true, false)) test("reject linked drawer cover: parent=$linkedParent") {
        val original = Fixture(root.resolve("cover-link-$linkedParent"))
        val outside = root.resolve("cover-outside-$linkedParent").apply { check(mkdirs()) }
        val payload = outside.resolve(COVER).apply { writeBytes(cover) }
        val link = if (linkedParent) original.files.resolve("linked-no-backup") else original.context.noBackupFilesDir.resolve(COVER)
        java.nio.file.Files.createSymbolicLink(link.toPath(), (if (linkedParent) outside else payload).toPath())
        if (linkedParent) original.context.noBackupFilesDir = link
        val beforeExport = original.state()
        val failure = runCatching { original.export() }.exceptionOrNull()
        check(failure is IllegalStateException && failure.message.orEmpty().contains("读取抽屉封面"))
        check(original.state() == beforeExport && original.writes() == (0 to 0))
        check(runCatching { original.restore(backup) }.isFailure)
        check(original.state() == beforeExport && payload.readBytes().contentEquals(cover))
    }
    val legacyThemes = mapOf("prefs/theme_meta.json" to "not-json".toByteArray(),
        "assets/wechat-theme/${sha(malformedTheme)}.zip" to malformedTheme,
        "assets/thememuse/$CURRENT" to current, "assets/thememuse/$HISTORY" to history)
    for (version in listOf(1, 2)) test("v$version restore creates no theme directories on a fresh device") {
        val fresh = Fixture(root.resolve("fresh-$version"), emptyMap())
        val directories = listOf(THEMES, "imm_theme", "thememuse_saved").map { fresh.files.resolve(it) }
        check(directories.none { it.exists() })
        fresh.restore(if (version == 1) repack(items + legacyThemes, 1) else backup)
        fresh.clean()
        check(directories.none { it.exists() } && fresh.pref(META).commits == 0)
        check(fresh.store.values == host - KEY_ENABLED)
        check(ModuleUiStyle.read(fresh.context) == ModuleUiStyle.Kind.SHADCN &&
            ModuleUiStyle.readPageTransition(fresh.context) == ModuleUiStyle.PageTransition.FADE)
    }
    fun importedHost(enabled: Boolean?): ByteArray {
        val prefs = JSONObject(items.getValue("prefs/host.json").decodeToString())
        if (enabled != null) prefs.getJSONArray("entries").put(
            JSONObject().put("key", KEY_ENABLED).put("type", "boolean").put("value", enabled))
        return prefs.toString().toByteArray()
    }
    for (version in listOf(1, 2)) for (local in listOf<Boolean?>(true, false, null)) {
        for (incoming in listOf<Boolean?>(true, false, null)) test("preserve local theme: v$version local=$local incoming=$incoming") {
            val localValues = mapOf<String, Any>("old" to 123) + if (local == null) emptyMap() else mapOf(KEY_ENABLED to local)
            val restored = Fixture(root.resolve("theme-state-$version-$local-$incoming"), localValues)
            restored.oldFiles()
            val themeBefore = restored.themeState()
            val payload = items + ("prefs/host.json" to importedHost(incoming)) + if (version == 1) legacyThemes else emptyMap()
            val encoded = repack(payload, version)
            unpack(encoded, version)
            restored.restore(encoded); restored.clean()
            check(restored.themeState() == themeBefore && restored.pref(META).commits == 0)
            check(restored.store.values == (host - KEY_ENABLED) + localValues.filterKeys { it == KEY_ENABLED })
            check(restored.pref(QR_PREFS).disk == qr && restored.pref(DRAWER).disk == drawer)
            check(restored.context.noBackupFilesDir.resolve(COVER).readBytes().contentEquals(cover))
        }
    }
    test("drawer hide") {
        empty.pref(DRAWER).seed(drawer + ("hide" to true))
        target.restore(empty.export()); check(target.pref(DRAWER).disk == drawer + ("hide" to true))
    }
    for (fault in listOf("host", "pref", "files")) test("rollback: $fault") {
        val dest = Fixture(root.resolve("fail-$fault")); dest.oldFiles()
        when (fault) {
            "host" -> dest.store.failNext = true
            "pref" -> dest.pref(DRAWER).failNext = true
            // Last install step: a file, not a directory, blocks the cover after preference commits.
            "files" -> dest.context.noBackupFilesDir = dest.files.resolve("blocked").apply { writeText("file") }
        }
        val original = dest.state()
        check(runCatching { dest.restore(backup) }.isFailure)
        check(dest.state() == original && dest.store.writes >= 2) { "Incomplete rollback or fault not reached" }
        if (fault != "host") check(dest.pref(DRAWER).commits >= 2)
    }
    val manifest = JSONObject(items.getValue(MANIFEST).decodeToString())
    val future = zip(items + (MANIFEST to manifest.put("version", 999).toString().toByteArray()))
    fun invalidUi(key: String, type: String, value: Any): ByteArray {
        val ui = JSONObject(items.getValue("prefs/ui.json").decodeToString())
        val rows = ui.getJSONArray("entries")
        val uiRows = (0 until rows.length()).map { rows.getJSONObject(it) }
        uiRows.single { it.getString("key") == key }.put("type", type).put("value", value)
        if (key == TRANSITION) check(uiRows.single { it.getString("key") == STYLE }.let {
            it.getString("type") == "string" && it.getString("value") == "shadcn"
        }) { "Transition rejection must not be caused by an invalid style" }
        val data = ui.toString().toByteArray()
        val updated = JSONObject(items.getValue(MANIFEST).decodeToString())
        val declarations = updated.getJSONArray("entries")
        for (i in 0 until declarations.length()) declarations.getJSONObject(i).let {
            if (it.getString("name") == "prefs/ui.json") it.put("size", data.size).put("sha256", sha(data))
        }
        val result = zip(items + mapOf(MANIFEST to updated.toString().toByteArray(), "prefs/ui.json" to data))
        unpack(result) // Integrity is valid: rejection must reach semantic UI validation.
        return result
    }
    val legacyBackup = unpack(repack(items + legacyThemes, 1), 1)
    val ignoredThemePath = legacyThemes.keys.first { it.startsWith("assets/wechat-theme/") }
    val duplicateRows = JSONObject(items.getValue(MANIFEST).decodeToString()).also {
        val declarations = it.getJSONArray("entries")
        declarations.put(declarations.getJSONObject(0))
    }
    for ((label, bad) in mapOf("not-zip" to byteArrayOf(1,2,3), "version" to future,
        "missing" to zip(items - "prefs/drawer.json"), "digest" to zip(items + ("assets/drawer-cover.png" to cover.reversedArray())),
        "missing-required-declaration" to repack(items - "prefs/drawer.json"),
        "duplicate-manifest-path" to zip(items + (MANIFEST to duplicateRows.toString().toByteArray())),
        "v2-forbids-theme-resources" to repack(items + legacyThemes),
        "v1-ignored-theme-digest" to zip(legacyBackup + (ignoredThemePath to malformedTheme.reversedArray())),
        "v1-ignored-theme-missing" to zip(legacyBackup - ignoredThemePath),
        "v1-ignored-metadata-size" to zip(legacyBackup + ("prefs/theme_meta.json" to byteArrayOf(1))),
        "v1-traversal" to repack(items + ("assets/thememuse/imm_theme/../bad.bin" to byteArrayOf(1)), 1),
        "v1-backslash" to repack(items + ("assets/thememuse/imm_theme/a\\b" to byteArrayOf(1)), 1),
        "v1-control-name" to repack(items + ("assets/thememuse/imm_theme/a\nb" to byteArrayOf(1)), 1),
        "style" to invalidUi(STYLE, "string", "invalid"),
        "transition-id" to invalidUi(TRANSITION, "string", "invalid-transition"),
        "transition-type" to invalidUi(TRANSITION, "int", "1"))) test("reject without writes: $label") {
        val dest = Fixture(root.resolve("bad-$label")); dest.oldFiles()
        val original = dest.state()
        check(runCatching { dest.restore(bad) }.isFailure) { "Invalid archive accepted" }
        check(dest.writes() == (0 to 0)) { "Unexpected (host, preference) writes: ${dest.writes()}" }
        check(dest.state() == original)
    }
    val large = Fixture(root.resolve("large"))
    fun payload(text: String, count: Int): String {
        val prefix = "[{\"url\":\""
        val suffix = "\",\"time\":1}]"
        return prefix + text.repeat(count - prefix.length - suffix.length) + suffix
    }
    test("QR at 1,000,000 characters") {
        large.pref(QR_PREFS).seed(mapOf(QR_RECORDS to payload("x", 1_000_000)))
        target.restore(large.export()); check(target.pref(QR_PREFS).disk == large.pref(QR_PREFS).disk)
    }
    for ((label, value) in mapOf("over 1,000,000 characters" to payload("x", 1_000_001),
        "over 2 MiB encoded" to payload("码", 710_000))) test("reject export: $label") {
        large.pref(QR_PREFS).seed(mapOf(QR_RECORDS to value))
        val out = ByteArrayOutputStream()
        val result = runCatching { ModuleBackupArchive.export(large.context, large.store, out) }
        val failure = result.exceptionOrNull()
        check(failure is IllegalStateException && failure.message.orEmpty().contains("读取模块设置") &&
            failure.cause is IllegalArgumentException && out.size() == 0) { "Oversize export stage/cause not reported before ZIP write: $failure" }
    }
    test("overlong theme resource paths do not affect export") {
        val invalid = Fixture(root.resolve("invalid-theme-path"))
        val path = invalid.files.resolve("imm_theme/${"x".repeat(101)}")
        path.parentFile.mkdirs(); path.writeBytes(byteArrayOf(1))
        check(unpack(invalid.export()).keys == items.keys - "assets/drawer-cover.png")
        check(invalid.writes() == (0 to 0) && path.readBytes().contentEquals(byteArrayOf(1)))
    }
    test("source changed during export: refuse or keep consistent snapshot") {
        // Large incompressible content forces a write while the file is still being read.
        val largeCover = kotlin.random.Random(107).nextBytes(131072)
        source.context.noBackupFilesDir.resolve(COVER).writeBytes(largeCover)
        var changed = false
        val out = object : ByteArrayOutputStream() {
            override fun write(buf: ByteArray, offset: Int, length: Int) {
                if (!changed) {
                    source.context.noBackupFilesDir.resolve(COVER).writeBytes(largeCover.reversedArray())
                    changed = true
                }
                super.write(buf, offset, length)
            }
        }
        val result = runCatching { ModuleBackupArchive.export(source.context, source.store, out) }
        check(changed)
        if (result.isSuccess) check(unpack(out.toByteArray()).getValue("assets/drawer-cover.png").contentEquals(largeCover))
        else check(result.exceptionOrNull() is IllegalStateException || result.exceptionOrNull() is IllegalArgumentException)
    }
    check(failures.isEmpty()) { "Failed: $failures" }
    println("PASS module backup JVM")
}
'''


def main():
    tools = runpy.run_path(str(ROOT / 'tests/verify-interface-style.py'))
    args = SimpleNamespace(java='java', kotlin_lib=ENV / 'lib',
                           kotlin_cache=ENV / 'gradle-user-home/caches/modules-2/files-2.1')
    compiler, runtime = tools['compiler_inputs'](args)
    runtime.append(args.kotlin_lib / 'json-20250517.jar')
    failed = []
    for engine in ('v8080', 'v8081'):
        print(f'== {engine}: production archives + fake Android/host stores ==', flush=True)
        overlay = ROOT / 'overlays' / engine / SRC
        base = ROOT / 'engines' / engine / SRC
        sources = [overlay / 'ui/ModuleBackupArchive.kt', overlay / 'ui/ModuleUiStyle.kt',
                   overlay / 'config/WeKitPortKeys.kt', base / 'config/WechatThemeOptions.kt']
        with tempfile.TemporaryDirectory(prefix=f'blackear-backup-{engine}-') as folder:
            temp = Path(folder)
            for name, source in [('Context.kt', ANDROID), ('HostSettingsStore.kt', STORE), ('BackupTest.kt', TEST)]:
                path = temp / name
                path.write_text(source, encoding='utf-8')
                sources.append(path)
            classes = temp / 'classes'
            try:
                tools['run']([args.java, '-cp', os.pathsep.join(map(str, compiler)),
                              'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib',
                              '-no-reflect', '-jvm-target', '21', '-classpath', os.pathsep.join(map(str, runtime)),
                              '-d', classes, *sources])
                output = tools['run']([args.java, '-cp', os.pathsep.join(map(str, [classes, *runtime])),
                                       'com.luckycry.blackearstud.ui.BackupTestKt', temp / 'data'])
                if 'PASS module backup JVM' not in output:
                    failed.append(engine)
            except subprocess.SubprocessError:
                failed.append(engine)
    if failed:
        sys.exit('FAIL module backup: ' + ', '.join(failed))
    print('PASS both overlays; host sanitization, Android storage and process restart not exercised.')


if __name__ == '__main__':
    main()
