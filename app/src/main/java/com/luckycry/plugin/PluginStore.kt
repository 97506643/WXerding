package com.luckycry.plugin

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/** On-device Hchat/WA-style script plugin storage and metadata. */
object PluginStore {
    const val PLUGIN_ROOT_NAME = "BlackEarStud/脚本插件"
    private const val LEGACY_PLUGIN_ROOT_NAME = "Hchat/脚本插件"
    private const val PREFS = "blackearstud.plugins.v1"
    private const val KEY_MASTER = "script_plugin_enable"
    private const val KEY_ENABLED_PREFIX = "script_plugin_item_"
    private const val MAX_SCRIPT_BYTES = 4L * 1024L * 1024L
    private const val MAX_AUX_BYTES = 2L * 1024L * 1024L
    private const val MAX_TOTAL_IMPORT_BYTES = 16L * 1024L * 1024L
    private const val MAX_IMPORT_ENTRIES = 512
    private const val MAX_README_BYTES = 128L * 1024L
    private const val INFO_FILE = "info.prop"
    private const val MAIN_FILE = "main.java"
    private const val README_FILE = "README.md"
    private const val CONFIG_FILE = "config.prop"
    private const val LOG_FILE = "log.txt"

    data class PluginInfo(
        val id: String,
        val name: String,
        val author: String,
        val version: String,
        val updateTime: String,
        val process: String,
        val dir: File,
        val mainFile: File,
        val readme: String,
        val enabled: Boolean
    )

    private fun appContext(context: Context): Context = context.applicationContext ?: context

    private fun mediaBase(context: Context): File {
        val app = appContext(context)
        val mediaRoot = runCatching { app.externalMediaDirs?.firstOrNull { it != null } }.getOrNull()
        return mediaRoot ?: File("/storage/emulated/0/Android/media/${app.packageName}")
    }

    fun root(context: Context): File = File(mediaBase(context), PLUGIN_ROOT_NAME)

    private fun legacyRoot(context: Context): File = File(mediaBase(context), LEGACY_PLUGIN_ROOT_NAME)

    fun ensureRoot(context: Context): File = root(context).also { it.mkdirs() }

    /** Move existing Hchat plugins into the module-owned directory without deleting conflicting copies. */
    private fun migrateLegacy(context: Context): File {
        val current = root(context)
        val legacy = legacyRoot(context)
        if (legacy.canonicalFile == current.canonicalFile || !legacy.isDirectory) return current
        runCatching {
            current.mkdirs()
            legacy.listFiles().orEmpty().filter { it.isDirectory }.forEach { source ->
                val target = File(current, source.name)
                if (target.exists()) return@forEach
                if (source.renameTo(target)) return@forEach
                runCatching {
                    source.copyRecursively(target, overwrite = false)
                    source.deleteRecursively()
                }
            }
        }
        return current
    }

    fun prefs(context: Context) = appContext(context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun masterEnabled(context: Context): Boolean =
        runCatching { prefs(context).getBoolean(KEY_MASTER, false) }.getOrDefault(false)

    fun setMasterEnabled(context: Context, enabled: Boolean): Boolean {
        val p = prefs(context)
        // Keep plugin enablement fail-closed on write failure.
        var ok = false
        for (attempt in 0..1) {
            ok = runCatching { p.edit().putBoolean(KEY_MASTER, enabled).commit() }.getOrDefault(false)
            if (ok) break
        }
        return ok
    }

    fun isEnabled(context: Context, id: String): Boolean =
        runCatching { prefs(context).getBoolean(KEY_ENABLED_PREFIX + id, false) }.getOrDefault(false)

    fun setEnabled(context: Context, id: String, enabled: Boolean): Boolean {
        val p = prefs(context)
        var ok = false
        for (attempt in 0..1) {
            ok = runCatching { p.edit().putBoolean(KEY_ENABLED_PREFIX + id, enabled).commit() }.getOrDefault(false)
            if (ok) break
        }
        return ok
    }

    fun list(context: Context): List<PluginInfo> {
        val dir = migrateLegacy(context)
        val roots = listOf(dir, legacyRoot(context))
            .filter { it.isDirectory }
            .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
        val result = ArrayList<PluginInfo>()
        val seen = HashSet<String>()
        for (root in roots) {
            val children = runCatching { root.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (!child.isDirectory || child.isHidden || !seen.add(child.name)) continue
                val info = readInfo(context, child) ?: continue
                result += info
            }
        }
        return result.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    fun readInfo(context: Context, dir: File): PluginInfo? {
        return runCatching {
            if (!dir.isDirectory || dir.isHidden) return@runCatching null
            val main = File(dir, MAIN_FILE)
            if (!main.isFile || main.length() > MAX_SCRIPT_BYTES) return@runCatching null
            val info = File(dir, INFO_FILE)
            val props = readProperties(info, 256L * 1024L)
            val name = props.getProperty("name")?.trim()?.takeIf { it.isNotEmpty() } ?: dir.name
            val author = props.getProperty("author")?.trim().orEmpty()
            val version = props.getProperty("version")?.trim().orEmpty()
            val updateTime = props.getProperty("updateTime")?.trim().orEmpty()
            val process = props.getProperty("process")?.trim()?.takeIf { it.isNotEmpty() } ?: "main"
            val readme = runCatching {
                val f = File(dir, README_FILE)
                if (!f.isFile || f.length() > MAX_README_BYTES) "" else decodePluginText(f.readBytes())
            }.getOrDefault("")
            PluginInfo(dir.name, name, author, version, updateTime, process, dir, main, readme,
                isEnabled(context, dir.name))
        }.getOrNull()
    }

    fun mainFile(info: PluginInfo): File = File(info.dir, MAIN_FILE)
    fun configFile(info: PluginInfo): File = File(info.dir, CONFIG_FILE)
    fun logFile(info: PluginInfo): File = File(info.dir, LOG_FILE)

    fun readConfig(info: PluginInfo): Properties {
        return readProperties(configFile(info), MAX_AUX_BYTES)
    }

    /**
     * Hchat/WA plugins are usually authored on Windows and may ship UTF-8 (with or
     * without BOM), GBK/GB18030 or escaped ASCII properties. [Properties.load]
     * on an InputStream always decodes ISO-8859-1, which turns raw Chinese names
     * into mojibake, so decode the bytes first and let Properties parse a Reader.
     */
    private fun readProperties(file: File, maxBytes: Long): Properties {
        val props = Properties()
        runCatching {
            if (!file.isFile || file.length() > maxBytes) return@runCatching
            val text = decodePluginText(file.readBytes())
            if (text.isNotEmpty()) props.load(StringReader(text))
        }
        return props
    }

    private fun decodePluginText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val text = try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Throwable) {
            runCatching { String(bytes, Charset.forName("GB18030")) }
                .getOrElse { String(bytes, StandardCharsets.ISO_8859_1) }
        }
        return text.removePrefix("\uFEFF")
    }

    fun writeConfig(info: PluginInfo, props: Properties): Boolean = runCatching {
        val f = configFile(info)
        val tmp = File(f.parentFile, "$CONFIG_FILE.tmp")
        tmp.outputStream().use { out -> props.store(out, "BlackEarStud plugin config") }
        if (!tmp.renameTo(f)) {
            f.outputStream().use { out -> tmp.inputStream().use { it.copyTo(out) } }
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    private fun safeName(raw: String): String {
        val name = raw.trim().removeSuffix(".java").removeSuffix(".zip")
            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").trim('.', ' ')
        return name.ifBlank { "插件_${System.currentTimeMillis()}" }.take(80)
    }

    private fun isInside(root: File, target: File): Boolean = runCatching {
        val rootPath = root.canonicalFile.toPath()
        val targetPath = target.canonicalFile.toPath()
        targetPath.startsWith(rootPath) && targetPath != rootPath
    }.getOrDefault(false)

    private fun copyBounded(input: InputStream, output: File, maxBytes: Long): Boolean {
        output.parentFile?.mkdirs()
        var total = 0L
        input.use { source ->
            output.outputStream().use { sink ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return false
                    sink.write(buffer, 0, read)
                }
            }
        }
        return true
    }

    /** Safe import of one selected document: .java / .bsh single script or .zip plugin bundle. */
    fun importUri(context: Context, uri: Uri): Result<List<String>> {
        val app = appContext(context)
        val resolver = app.contentResolver
        val display = runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val root = ensureRoot(app)
        val tempDir = File(app.cacheDir, "blackearstud-plugin-import-${System.nanoTime()}").apply { mkdirs() }
        return try {
            val temp = File(tempDir, "input.bin")
            val input = resolver.openInputStream(uri) ?: error("无法读取所选文件")
            runCatching {
                input.use { source ->
                    var total = 0L
                    temp.outputStream().use { sink ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = source.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > MAX_TOTAL_IMPORT_BYTES) error("文件过大，超过 16MB 限制")
                            sink.write(buffer, 0, n)
                        }
                    }
                }
            }.getOrElse { error("读取所选文件失败：${it.message ?: "未知错误"}") }
            val bytes = ByteArray(4)
            val count = temp.inputStream().use { it.read(bytes) }
            val isZip = count >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() ||
                display?.lowercase()?.endsWith(".zip") == true
            val imported = if (isZip) importZip(app, root, temp, display) else importSingleScript(app, root, temp, display)
            imported
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private fun importSingleScript(app: Context, root: File, temp: File, display: String?): Result<List<String>> {
        if (temp.length() > MAX_SCRIPT_BYTES) return Result.failure(IllegalArgumentException("脚本超过 4MB 限制"))
        val name = safeName(display ?: "未命名插件")
        var id = name
        var index = 1
        while (File(root, id).exists()) { id = "${name}_${index++}"; if (index > 999) return Result.failure(IllegalStateException("同名插件过多")) }
        val target = File(root, id)
        return runCatching {
            if (!target.mkdirs()) error("无法创建插件目录")
            if (!copyBounded(temp.inputStream(), File(target, MAIN_FILE), MAX_SCRIPT_BYTES)) error("写入脚本失败")
            val props = Properties()
            props.setProperty("name", name); props.setProperty("author", ""); props.setProperty("version", "")
            props.setProperty("process", "main")
            props.store(File(target, INFO_FILE).outputStream(), "BlackEarStud plugin info")
            listOf(id)
        }
    }

    private fun importZip(app: Context, root: File, temp: File, display: String?): Result<List<String>> {
        val entries = ArrayList<Pair<String, ByteArray>>()
        var total = 0L
        var count = 0
        try {
            ZipInputStream(temp.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val raw = entry.name.replace('\\', '/')
                    if (raw.startsWith("__MACOSX/") || raw.endsWith("/.DS_Store") || raw == ".DS_Store") continue
                    if (raw.startsWith("/") || raw.split('/').any { it == ".." }) {
                        error("ZIP 包含不安全路径：$raw")
                    }
                    count++
                    if (count > MAX_IMPORT_ENTRIES) error("ZIP 文件数量过多")
                    val data = zip.readBytes()
                    total += data.size
                    if (total > MAX_TOTAL_IMPORT_BYTES) error("ZIP 解压后超过 16MB 限制")
                    entries += raw to data
                }
            }
        } catch (e: Throwable) {
            return Result.failure(IllegalArgumentException("ZIP 读取失败：${e.message ?: "格式错误"}"))
        }
        val pluginPrefixes = entries.mapNotNull { (path, _) ->
            if (path == "main.java") "" else if (path.endsWith("/main.java")) path.removeSuffix("/main.java") else null
        }.distinct().sortedByDescending { it.length }
        if (pluginPrefixes.isEmpty()) return Result.failure(IllegalArgumentException("ZIP 中没有 main.java"))
        val imported = ArrayList<String>()
        for (prefix in pluginPrefixes) {
            val baseName = if (prefix.isEmpty()) (display?.removeSuffix(".zip") ?: "ZIP插件")
                else prefix.substringAfterLast('/')
            val name = safeName(baseName)
            val id = uniqueId(root, name)
            val target = File(root, id)
            val owned = entries.filter { (path, _) ->
                if (prefix.isEmpty()) {
                    pluginPrefixes.none { it.isNotEmpty() && (path == "$it/main.java" || path.startsWith("$it/")) }
                } else path == "$prefix/main.java" || path.startsWith("$prefix/")
            }
            try {
                if (!target.mkdirs()) error("无法创建插件目录")
                var writtenMain = false
                for ((path, data) in owned) {
                    val relative = if (prefix.isEmpty()) path else path.removePrefix("$prefix/")
                    if (relative.isEmpty() || relative.startsWith("/") || relative.split('/').any { it == ".." }) error("非法插件文件")
                    if (relative == "main.java") writtenMain = true
                    writeZipFile(target, relative, data)
                }
                if (!writtenMain) error("插件缺少 main.java")
                imported += id
            } catch (e: Throwable) {
                runCatching { target.deleteRecursively() }
                return Result.failure(IllegalArgumentException("导入失败：${e.message ?: "文件错误"}"))
            }
        }
        return if (imported.isEmpty()) Result.failure(IllegalArgumentException("ZIP 导入失败")) else Result.success(imported)
    }

    private fun writeZipFile(target: File, relative: String, data: ByteArray) {
        val file = File(target, relative)
        if (!isInside(target, file)) error("非法插件文件")
        val max = if (relative.endsWith("/main.java") || relative == "main.java") MAX_SCRIPT_BYTES else MAX_AUX_BYTES
        if (data.size > max) error("文件超过大小限制：$relative")
        file.parentFile?.mkdirs()
        file.outputStream().use { it.write(data) }
    }

    private fun uniqueId(root: File, base: String): String {
        var id = base
        var i = 1
        while (File(root, id).exists()) id = "${base}_${i++}"
        return id
    }

    fun delete(context: Context, id: String): Boolean = runCatching {
        migrateLegacy(context)
        for (root in listOf(root(context), legacyRoot(context))) {
            val dir = File(root, id)
            if (isInside(root, dir) && dir.isDirectory && dir.deleteRecursively()) return true
        }
        false
    }.getOrDefault(false)

    fun readme(info: PluginInfo): String = info.readme

    fun appendLog(info: PluginInfo, text: String) {
        runCatching {
            val f = logFile(info)
            if (f.length() > 512L * 1024L) {
                // Keep the newest half; never grow without bound.
                val bytes = f.readBytes()
                val keep = bytes.copyOfRange(bytes.size / 2, bytes.size)
                f.writeBytes(keep)
            }
            f.appendText("[${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())}] $text\n", StandardCharsets.UTF_8)
        }
    }
}
