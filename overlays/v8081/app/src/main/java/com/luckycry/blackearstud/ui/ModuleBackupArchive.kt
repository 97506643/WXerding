package com.luckycry.blackearstud.ui

import android.content.Context
import android.content.SharedPreferences
import com.luckycry.blackearstud.config.HostSettingsStore
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.config.WeKitPortKeys
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Back up module preferences and the drawer cover. WeChat themes stay on the device. */
internal object ModuleBackupArchive {
    private const val FORMAT = "blackearstud-module-backup"
    private const val VERSION = 2
    private const val MAX_ENTRIES = 512
    private const val MAX_FILE_BYTES = 64L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 96L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 256L * 1024
    private const val MAX_PREF_BYTES = 2L * 1024 * 1024
    private const val UI_PREFS = "blackearstud_module_ui"
    private const val DRAWER_PREFS = "blackearstud.drawer.layout.v1"
    private const val COVER = "assets/drawer-cover.png"
    private val requiredPrefs = setOf("prefs/host.json", "prefs/ui.json", "prefs/wekit.json", "prefs/drawer.json")
    private val drawerKeys = setOf("cards", "actions", "grid", "source", "lunar", "onlineQuote", "hide", "mode", "height")
    private val drawerTransientKeys = setOf("quote", "from", "quoteAt")

    private data class Source(val name: String, val file: File? = null, val bytes: ByteArray? = null) {
        fun length(): Long = bytes?.size?.toLong() ?: file?.length() ?: error("empty backup source")
        fun digest(): String = bytes?.let(::sha256) ?: sha256(checkNotNull(file))
    }

    fun export(context: Context, store: HostSettingsStore, output: OutputStream) {
        var phase = "准备备份来源"
        try {
            val sources = mutableListOf<Source>()
            phase = "读取模块设置"
            val hostValues = store.backupSnapshot() - WechatThemeOptions.KEY_ENABLED
            sources += Source("prefs/host.json", bytes = encodePrefs(hostValues))
            sources += Source("prefs/ui.json", bytes = encodePrefs(safeUi(context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).all)))
            sources += Source("prefs/wekit.json", bytes = encodePrefs(safeWekit(context.getSharedPreferences(WeKitPortKeys.QR_PREFS, Context.MODE_PRIVATE).all)))
            sources += Source("prefs/drawer.json", bytes = encodePrefs(safeDrawer(context.getSharedPreferences(DRAWER_PREFS, Context.MODE_PRIVATE).all)))

            phase = "读取抽屉封面"
            val cover = File(context.noBackupFilesDir, "blackear.drawer.cover.png")
            if (cover.exists() || cover.isSymbolicLink()) {
                require(!context.noBackupFilesDir.isSymbolicLink() && !cover.isSymbolicLink() && cover.isFile &&
                    cover.canonicalFile.parentFile == context.noBackupFilesDir.canonicalFile) { "Invalid or linked drawer cover" }
                sources += Source(COVER, file = cover)
            }
            phase = "校验备份来源清单"
            validateSources(sources)

            val rows = JSONArray()
            val declarations = linkedMapOf<String, Pair<Long, String>>()
            var total = 0L
            phase = "计算备份来源大小与校验值"
            sources.sortedBy { it.name }.forEach { source ->
                val size = source.length()
                require(size in 0..MAX_FILE_BYTES) { "Backup item is too large: ${source.name}" }
                total += size
                require(total <= MAX_TOTAL_BYTES) { "Backup is too large" }
                val digest = source.digest()
                require(declarations.put(source.name, size to digest) == null) { "Duplicate backup source: ${source.name}" }
                rows.put(JSONObject().put("name", source.name).put("size", size).put("sha256", digest))
            }
            phase = "生成备份清单"
            val manifest = JSONObject().put("format", FORMAT).put("version", VERSION)
                .put("createdAt", System.currentTimeMillis()).put("entries", rows).toString().toByteArray(Charsets.UTF_8)
            require(manifest.size <= MAX_MANIFEST_BYTES) { "Manifest is too large: ${manifest.size}" }
            phase = "写入备份 ZIP 临时文件"
            ZipOutputStream(BufferedOutputStream(output)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest); zip.closeEntry()
                for (source in sources.sortedBy { it.name }) {
                    zip.putNextEntry(ZipEntry(source.name))
                    val declaration = declarations.getValue(source.name)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var count = 0L
                    fun writeChunk(chunk: ByteArray, length: Int) {
                        count += length
                        require(count <= declaration.first) { "Backup item changed while exporting: ${source.name}" }
                        digest.update(chunk, 0, length); zip.write(chunk, 0, length)
                    }
                    if (source.bytes != null) writeChunk(source.bytes, source.bytes.size)
                    else FileInputStream(checkNotNull(source.file)).use { input ->
                        val buffer = ByteArray(8192)
                        while (true) { val n = input.read(buffer); if (n < 0) break; writeChunk(buffer, n) }
                    }
                    check(count == declaration.first && hex(digest.digest()) == declaration.second) { "Source changed while exporting: ${source.name}" }
                    zip.closeEntry()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
            throw IllegalStateException("完整备份导出失败【$phase】：$detail", error)
        }
    }

    data class RestoreResult(val warning: String? = null)

    fun restore(context: Context, store: HostSettingsStore, input: InputStream): RestoreResult {
        val stage = File(context.filesDir, ".blackearstud-backup-${UUID.randomUUID()}")
        check(stage.mkdir()) { "Cannot create backup staging directory" }
        val replaced = mutableListOf<() -> Unit>()
        val oldPrefs = linkedMapOf<String, Map<String, *>>()
        var hostBefore: Map<String, Any>? = null
        var hostRestoreAttempted = false
        try {
            val extracted = File(stage, "extracted").apply { check(mkdirs()) }
            val expected = linkedMapOf<String, Pair<Long, String>>()
            val seen = mutableSetOf<String>()
            var total = 0L
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                val first = zip.nextEntry ?: error("Empty backup")
                require(first.name == "manifest.json" && !first.isDirectory) { "Missing backup manifest" }
                val manifestBytes = readBounded(zip, MAX_MANIFEST_BYTES)
                zip.closeEntry()
                val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
                val version = manifest.optInt("version")
                require(manifest.optString("format") == FORMAT && (version == VERSION || version == 1)) { "Unsupported backup format" }
                val entries = manifest.getJSONArray("entries")
                require(entries.length() in requiredPrefs.size..MAX_ENTRIES)
                for (index in 0 until entries.length()) {
                    val row = entries.getJSONObject(index)
                    val name = row.getString("name")
                    val size = row.getLong("size")
                    val hash = row.getString("sha256")
                    require(isBackupItem(name) || (version == 1 && isLegacyThemeItem(name))) { "Unexpected manifest path" }
                    val limit = if (name.startsWith("prefs/")) MAX_PREF_BYTES else MAX_FILE_BYTES
                    require(size in 0..limit && validHash(hash))
                    require(expected.put(name, size to hash) == null) { "Duplicate manifest path" }
                }
                require(expected.keys.containsAll(requiredPrefs)) { "Required module settings are missing from backup" }
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && entry.name in expected) { "Unexpected backup entry" }
                    require(seen.add(entry.name)) { "Duplicate backup entry" }
                    // Verify the outer v1 manifest, but never stage, open as ZIP or install its theme items.
                    val target = if (isBackupItem(entry.name)) File(extracted, entry.name).also {
                        require(it.canonicalPath.startsWith(extracted.canonicalPath + File.separator)) { "Invalid backup path" }
                        check(it.parentFile?.mkdirs() == true || it.parentFile?.isDirectory == true)
                    } else null
                    val declaration = expected.getValue(entry.name)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    target?.outputStream().use { fileOut ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            size += count; total += count
                            require(size <= declaration.first && total <= MAX_TOTAL_BYTES) { "Backup is too large" }
                            digest.update(buffer, 0, count); fileOut?.write(buffer, 0, count)
                        }
                    }
                    require(size == declaration.first && hex(digest.digest()) == declaration.second) { "Backup item failed integrity check" }
                    zip.closeEntry()
                }
            }
            require(seen == expected.keys) { "Backup is incomplete" }
            val host = decodePrefs(File(extracted, "prefs/host.json")) - WechatThemeOptions.KEY_ENABLED
            val prefFiles = listOf(
                UI_PREFS to safeUi(decodePrefs(File(extracted, "prefs/ui.json"))),
                WeKitPortKeys.QR_PREFS to safeWekit(decodePrefs(File(extracted, "prefs/wekit.json"))),
                DRAWER_PREFS to safeDrawer(decodePrefs(File(extracted, "prefs/drawer.json")))
            )
            for ((name, _) in prefFiles) oldPrefs[name] = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            hostBefore = store.backupSnapshot()
            // restoreBackup replaces the entire map. Preserve even an explicit false or an absent key.
            val localTheme = hostBefore.filterKeys { it == WechatThemeOptions.KEY_ENABLED }
            hostRestoreAttempted = true
            require(store.restoreBackup(host + localTheme)) { "Could not restore main settings" }
            for ((name, prefs) in prefFiles) require(writePrefs(context.getSharedPreferences(name, Context.MODE_PRIVATE), prefs)) { "Could not restore module preferences" }

            val cover = File(context.noBackupFilesDir, "blackear.drawer.cover.png")
            replaceCover(cover, File(extracted, COVER), File(stage, "rollback/cover.png"), replaced)
        } catch (error: Throwable) {
            val rollbackErrors = mutableListOf<String>()
            replaced.asReversed().forEachIndexed { index, undo ->
                runCatching(undo).onFailure { rollbackErrors += "files[$index]: ${it.message ?: it.javaClass.simpleName}" }
            }
            if (hostRestoreAttempted) {
                hostBefore?.let { if (!store.restoreBackup(it)) rollbackErrors += "host settings" }
            }
            for ((name, prefs) in oldPrefs) {
                if (!writePrefs(context.getSharedPreferences(name, Context.MODE_PRIVATE), prefs)) rollbackErrors += "preferences/$name"
            }
            val cleanupOk = if (rollbackErrors.isEmpty()) {
                runCatching { stage.deleteRecursively() }.getOrDefault(false) || !stage.exists()
            } else false
            val details = buildString {
                append(error.message ?: "Backup restore failed")
                if (rollbackErrors.isNotEmpty()) {
                    append("\n自动回滚未完全成功，请勿继续导入或手动删除恢复文件：")
                    append(rollbackErrors.joinToString(", "))
                }
                if (!cleanupOk || rollbackErrors.isNotEmpty()) {
                    append("\n恢复文件保留在：").append(stage.absolutePath)
                }
            }
            throw IllegalArgumentException(details, error)
        }
        val cleanupOk = runCatching { stage.deleteRecursively() || !stage.exists() }.getOrDefault(false)
        return RestoreResult(if (cleanupOk) null else "设置已恢复，但临时文件未能清理：${stage.absolutePath}")
    }

    private fun replaceCover(target: File, staged: File, rollback: File, undo: MutableList<() -> Unit>) {
        target.parentFile?.let { check(!it.isSymbolicLink() && (it.isDirectory || it.mkdirs())) }
        rollback.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
        check(!target.isSymbolicLink() && (!target.exists() || target.isFile)) { "Invalid or linked drawer cover" }
        val existed = target.exists()
        if (existed) check(target.renameTo(rollback)) { "Could not protect existing files" }
        val restorePrevious = {
            if (target.exists()) check(target.delete() || !target.exists()) { "Could not remove partially restored cover" }
            if (existed) check(rollback.renameTo(target)) { "Could not restore previous files; recovery copy at ${rollback.absolutePath}" }
        }
        undo += restorePrevious
        if (!staged.exists()) return
        if (!staged.renameTo(target)) {
            error("Could not install restored files")
        }
    }

    private fun safeUi(values: Map<String, *>): Map<String, Any> {
        if (values.isEmpty()) return emptyMap()
        val allowed = setOf("interface_style", ModuleUiStyle.KEY_PAGE_TRANSITION)
        require(values.keys.all { it in allowed }) { "Unsupported UI preference keys: ${values.keys - allowed}" }
        val clean = linkedMapOf<String, Any>()
        values["interface_style"]?.let { raw ->
            val style = raw as? String ?: error("Invalid UI style")
            require(style in setOf("weui", "material3", "coui", "miuix", "shadcn")) { "Unsupported UI style: $style" }
            clean["interface_style"] = style
        }
        values[ModuleUiStyle.KEY_PAGE_TRANSITION]?.let { raw ->
            val transition = raw as? String ?: error("Invalid page transition")
            require(transition in ModuleUiStyle.PageTransition.values().map { it.id }) { "Unsupported page transition: $transition" }
            clean[ModuleUiStyle.KEY_PAGE_TRANSITION] = transition
        }
        return clean
    }

    private fun safeWekit(values: Map<String, *>): Map<String, Any> {
        if (values.isEmpty()) return emptyMap()
        require(values.keys == setOf(WeKitPortKeys.QR_RECORDS)) { "Unsupported WeKit backup preference keys: ${values.keys}" }
        val value = values[WeKitPortKeys.QR_RECORDS] as? String ?: error("Invalid QR history")
        require(value.length <= 1_000_000) { "QR history exceeds 1,000,000 characters" }; JSONArray(value)
        return mapOf(WeKitPortKeys.QR_RECORDS to value)
    }

    private fun safeDrawer(values: Map<String, *>): Map<String, Any> {
        require(values.keys.all { it in drawerKeys || it in drawerTransientKeys }) {
            "Unsupported drawer preference keys: ${values.keys - drawerKeys - drawerTransientKeys}"
        }
        val clean = values.filterKeys { it in drawerKeys }
        for ((key, value) in clean) when (key) {
            "cards", "actions" -> require(value is String && value.length <= 4096) { "Invalid drawer preference type or length: $key" }
            "grid", "source", "lunar", "onlineQuote", "hide" -> require(value is Boolean) { "Invalid drawer preference type: $key" }
            "mode" -> require(value is Int && value in 0..3) { "Invalid drawer preference range: $key" }
            "height" -> require(value is Int && value in 80..800) { "Invalid drawer preference range: $key" }
        }
        return clean.mapValues { requireNotNull(it.value) }
    }

    private fun isBackupItem(name: String): Boolean = name in requiredPrefs || name == COVER

    /** Only v1 can declare these paths. None of them are ever used as filesystem paths. */
    private fun isLegacyThemeItem(name: String): Boolean {
        if (name.length !in 1..180 || name.startsWith('/') || name.contains('\\') || name.split('/').any { it.isEmpty() || it == "." || it == ".." }) return false
        if (name == "prefs/theme_meta.json") return true
        if (name.matches(Regex("assets/wechat-theme/[a-f0-9]{64}\\.zip"))) return true
        return (name.startsWith("assets/thememuse/imm_theme/") || name.startsWith("assets/thememuse/thememuse_saved/")) &&
            name.split('/').drop(2).all { it.length in 1..100 && it != "." && it != ".." && it.none(Char::isISOControl) }
    }

    private fun validHash(value: String): Boolean = value.matches(Regex("[a-f0-9]{64}"))

    private fun File.isSymbolicLink(): Boolean = runCatching { java.nio.file.Files.isSymbolicLink(toPath()) }.getOrDefault(false)

    private fun validateSources(sources: List<Source>) {
        val names = sources.map { it.name }.toSet()
        require(names.size == sources.size && names.all(::isBackupItem)) {
            "Backup source paths are invalid or duplicated"
        }
        require(names.containsAll(requiredPrefs)) { "Required module settings are missing from backup" }
    }

    private fun encodePrefs(values: Map<String, Any>): ByteArray {
        val rows = JSONArray()
        values.toSortedMap().forEach { (key, value) ->
            val row = JSONObject().put("key", key)
            when (value) {
                is Boolean -> row.put("type", "boolean").put("value", value)
                is String -> row.put("type", "string").put("value", value)
                is Int -> row.put("type", "int").put("value", value.toString())
                is Long -> row.put("type", "long").put("value", value.toString())
                is Float -> row.put("type", "float").put("value", value.toString())
                is Set<*> -> {
                    require(value.all { it is String }) { "Backup string set contains a non-string value for preference $key" }
                    row.put("type", "string_set").put("value", JSONArray(value.map { it as String }.sorted()))
                }
                else -> error("Unsupported preference type for key $key: ${value.javaClass.simpleName}")
            }
            rows.put(row)
        }
        val bytes = JSONObject().put("entries", rows).toString().toByteArray(Charsets.UTF_8)
        require(bytes.size.toLong() <= MAX_PREF_BYTES) { "Preferences file is too large" }
        return bytes
    }

    private fun decodePrefs(file: File): Map<String, Any> {
        val bytes = FileInputStream(file).use { readBounded(it, MAX_PREF_BYTES) }
        val rows = JSONObject(String(bytes, Charsets.UTF_8)).getJSONArray("entries")
        require(rows.length() <= 512)
        val result = linkedMapOf<String, Any>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i); val key = row.getString("key")
            require(key.length in 1..256 && !key.any(Char::isISOControl) && !result.containsKey(key))
            val value: Any = when (row.getString("type")) {
                "boolean" -> row.getBoolean("value")
                "string" -> row.getString("value").also { require(it.length <= 1_000_000) }
                "int" -> row.getString("value").toInt()
                "long" -> row.getString("value").toLong()
                "float" -> row.getString("value").toFloat().also { require(it.isFinite()) }
                "string_set" -> row.getJSONArray("value").let { array ->
                    require(array.length() <= 1024)
                    (0 until array.length()).map { array.getString(it).also { s -> require(s.length <= 4096) } }.toSet()
                }
                else -> error("Unknown preference type")
            }
            result[key] = value
        }
        return result
    }

    private fun writePrefs(prefs: SharedPreferences, values: Map<String, *>): Boolean = runCatching {
        val editor = prefs.edit().clear()
        for ((key, value) in values) when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is String -> editor.putString(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            else -> error("Unsupported preference type")
        }
        editor.commit()
    }.getOrDefault(false)

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192); var total = 0L
        while (true) { val count = input.read(buffer); if (count < 0) break; total += count; require(total <= limit); out.write(buffer, 0, count) }
        return out.toByteArray()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input -> val buffer = ByteArray(8192); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        return hex(digest.digest())
    }
    private fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
