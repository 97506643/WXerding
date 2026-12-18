package com.luckycry.blackearstud.core

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Bounded data-only legacy archive reader. Never extracts entry paths or executes content. */
internal object WechatThemeArchive {
    const val MAX_ARCHIVE_BYTES = 20L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 40L * 1024 * 1024
    const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ENTRIES = 256
    private const val MAX_CONFIG_BYTES = 128 * 1024
    data class Data(val name: String, val settings: String, val assets: Map<String, ByteArray>) {
        /** Legacy exporters sometimes append the extension twice. Ambiguity is rejected. */
        fun image(folder: String, name: String): ByteArray? {
            require(folder == "images" || folder == "icons")
            require(name.length in 1..160 && '/' !in name && '\\' !in name && ':' !in name &&
                name != "." && name != ".." && name.none(Char::isISOControl)) { "Invalid asset name" }
            val extension = name.substringAfterLast('.', "")
            val exact = assets["$folder/$name"]?.takeIf { it.isNotEmpty() }
            val alias = if (extension.isNotEmpty()) assets["$folder/$name.$extension"]?.takeIf { it.isNotEmpty() } else null
            require(exact == null || alias == null || exact.contentEquals(alias)) { "Ambiguous asset alias" }
            return exact ?: alias
        }
    }

    fun read(file: File): Data {
        require(file.isFile && file.length() in 1..MAX_ARCHIVE_BYTES) { "Archive size rejected" }
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList()
            require(entries.size in 1..MAX_ENTRIES) { "Archive entry count rejected" }
            val names = HashSet<String>()
            for (entry in entries) {
                val path = entry.name
                require(path.length in 1..512 && !path.startsWith('/') && '\\' !in path && ':' !in path &&
                    path.none(Char::isISOControl) && !path.endsWith("//") && path.removeSuffix("/").split('/').all { it.isNotEmpty() && it != "." && it != ".." } &&
                    path.count { it == '/' } <= 4 && names.add(path)) { "Archive path rejected" }
                require(entry.size in 0..MAX_ENTRY_BYTES.toLong() && entry.compressedSize >= 0) { "Archive entry size rejected" }
            }
            val configs = entries.filter { !it.isDirectory && (it.name == "settings.json" || it.name.endsWith("/settings.json")) }
            require(configs.size == 1) { "Expected one settings.json" }
            val config = configs.single()
            val prefix = config.name.removeSuffix("settings.json")
            require(prefix.isEmpty() || prefix.count { it == '/' } == 1) { "Unsupported theme root" }
            val assets = LinkedHashMap<String, ByteArray>()
            var total = 0L
            var configBytes: ByteArray? = null
            var configAlias: ByteArray? = null
            for (entry in entries) {
                if (entry.isDirectory) continue
                require(entry.name.startsWith(prefix)) { "Mixed archive roots" }
                val relative = entry.name.removePrefix(prefix)
                val limit = if (relative == "settings.json" || relative == "settings.json.json") MAX_CONFIG_BYTES else MAX_ENTRY_BYTES
                val bytes = zip.getInputStream(entry).use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(output.size().toLong() + n <= limit && total + n <= MAX_TOTAL_BYTES) { "Expanded archive rejected" }
                        output.write(buffer, 0, n); total += n
                    }
                    output.toByteArray()
                }
                require(bytes.size.toLong() == entry.size && CRC32().apply { update(bytes) }.value == entry.crc) { "Archive integrity rejected" }
                when {
                    relative == "settings.json" -> configBytes = bytes
                    relative == "settings.json.json" -> configAlias = bytes
                    relative.startsWith("images/") || relative.startsWith("icons/") -> {
                        require(relative.count { it == '/' } == 1) { "Nested assets rejected" }
                        assets[relative] = bytes
                    }
                    // Other data is bounded and never interpreted, copied or executed.
                }
            }
            val bytes = requireNotNull(configBytes)
            require(configAlias == null || bytes.contentEquals(configAlias)) { "Conflicting configuration copies" }
            val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            val name = prefix.removeSuffix("/").takeIf { it.isNotEmpty() } ?: "导入主题"
            return Data(name.take(64), text, assets.toMap())
        }
    }
}
