package com.luckycry.blackearstud.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Bounded data-only ThemeClub flat archive reader. Entry names never become filesystem paths. */
internal object WechatThemeClubArchive {
    const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 40L * 1024 * 1024
    const val MAX_ENTRY_BYTES = 8L * 1024 * 1024
    private const val MAX_ENTRIES = 512
    private const val MAX_CONFIG_BYTES = 128 * 1024
    private const val MAX_CONFIG_FIELDS = 128
    private const val MAX_NAME_LENGTH = 255

    data class Info(val name: String, val fields: Map<String, String>, val names: Set<String>)

    fun isClub(file: File): Boolean {
        require(file.isFile && file.length() in 1..MAX_ARCHIVE_BYTES) { "Archive size rejected" }
        ZipFile(file).use { zip ->
            var club = false
            var legacy = false
            var count = 0
            val names = HashSet<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                require(++count <= MAX_ENTRIES) { "Archive entry count rejected" }
                val entry = entries.nextElement()
                val name = if (entry.isDirectory) validateDirectoryName(entry.name) else {
                    validateName(entry.name)
                    entry.name
                }
                require(names.add(name)) { "Archive path rejected: duplicate entry" }
                if (entry.isDirectory) {
                    require(entry.size == 0L) { "Archive path rejected: directory entry contains data" }
                    continue
                }
                if (name == "info.json") club = true
                if (name == "settings.json" || name.endsWith("/settings.json")) legacy = true
            }
            require(!(club && legacy)) { "Ambiguous archive type" }
            return club && !legacy
        }
    }

    fun readInfo(file: File): Info {
        require(file.isFile && file.length() in 1..MAX_ARCHIVE_BYTES) { "Archive size rejected" }
        ZipFile(file).use { zip ->
            val entries = collectEntries(zip)
            val names = validateEntries(entries)
            val config = entries.singleOrNull { !it.isDirectory && it.name == "info.json" }
                ?: error("Expected one info.json")
            val bytes = readEntry(zip, config, MAX_CONFIG_BYTES.toLong(), 0L, MAX_CONFIG_BYTES.toLong())
            val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            val fields = parseConfig(text)
            val display = fields["themeId"]?.trim()?.takeIf { it.isNotEmpty() }
                ?: fields["name"]?.trim().orEmpty()
            return Info(sanitizeName(display), fields, names)
        }
    }

    fun readAssets(file: File, wanted: Set<String>): Map<String, ByteArray> {
        require(file.isFile && file.length() in 1..MAX_ARCHIVE_BYTES) { "Archive size rejected" }
        ZipFile(file).use { zip ->
            val entries = collectEntries(zip)
            validateEntries(entries)
            val byName = HashMap<String, ZipEntry>()
            for (entry in entries) if (!entry.isDirectory) byName[entry.name] = entry
            require(byName.containsKey("info.json")) { "Expected one info.json" }
            val result = LinkedHashMap<String, ByteArray>()
            var total = 0L
            for (name in wanted) {
                validateName(name)
                val entry = byName[name] ?: continue
                val bytes = readEntry(zip, entry, MAX_ENTRY_BYTES, total, MAX_TOTAL_BYTES)
                total += bytes.size
                require(total <= MAX_TOTAL_BYTES) { "Expanded archive rejected" }
                result[name] = bytes
            }
            return result
        }
    }

    private fun validateEntries(entries: List<ZipEntry>): Set<String> {
        require(entries.size in 1..MAX_ENTRIES) { "Archive entry count rejected" }
        val allNames = HashSet<String>()
        val fileNames = LinkedHashSet<String>()
        var total = 0L
        for (entry in entries) {
            val path = if (entry.isDirectory) validateDirectoryName(entry.name) else {
                validateName(entry.name)
                entry.name
            }
            require(allNames.add(path)) { "Archive path rejected: duplicate entry" }
            require(entry.size in 0..MAX_ENTRY_BYTES && entry.compressedSize >= 0) { "Archive entry size rejected" }
            if (entry.isDirectory) {
                require(entry.size == 0L) { "Archive path rejected: directory entry contains data" }
            } else {
                fileNames += path
                total += entry.size
                require(total <= MAX_TOTAL_BYTES) { "Expanded archive rejected" }
            }
        }
        return fileNames
    }

    /** Stops at the count limit before materializing an attacker-controlled central directory. */
    private fun collectEntries(zip: ZipFile): List<ZipEntry> {
        val result = ArrayList<ZipEntry>(MAX_ENTRIES)
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            require(result.size < MAX_ENTRIES) { "Archive entry count rejected" }
            result += entries.nextElement()
        }
        return result
    }

    private fun validateName(name: String) {
        require(name.length in 1..MAX_NAME_LENGTH && name != "." && name != ".." &&
            '/' !in name && '\\' !in name && ':' !in name && name.none(Char::isISOControl)) {
            "Archive path rejected: invalid file entry name"
        }
    }

    /** Directory records are metadata only; accept only canonical relative components. */
    private fun validateDirectoryName(name: String): String {
        require(name.length in 2..MAX_NAME_LENGTH && name.endsWith('/') && !name.startsWith('/') &&
            '\\' !in name && ':' !in name && name.none(Char::isISOControl)) {
            "Archive path rejected: invalid directory entry name"
        }
        val path = name.dropLast(1)
        val components = path.split('/')
        require(components.size <= 4 && components.all { it.isNotEmpty() && it != "." && it != ".." }) {
            "Archive path rejected: invalid directory entry name"
        }
        return path
    }

    private fun readEntry(zip: ZipFile, entry: ZipEntry, limit: Long, spent: Long, totalLimit: Long): ByteArray {
        require(entry.size in 0..limit) { "Archive entry size rejected" }
        val output = ByteArrayOutputStream()
        var count = 0L
        zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                require(count <= limit && spent + count <= totalLimit) { "Expanded archive rejected" }
                output.write(buffer, 0, read)
            }
        }
        require(count == entry.size) { "Archive entry size mismatch" }
        val bytes = output.toByteArray()
        require(CRC32().apply { update(bytes) }.value == entry.crc) { "Archive integrity rejected" }
        return bytes
    }

    private fun sanitizeName(value: String): String =
        value.filterNot(Char::isISOControl).trim().take(64).ifEmpty { "导入主题" }

    private fun parseConfig(source: String): Map<String, String> {
        var index = 0
        fun skipWs() {
            while (index < source.length && source[index].isWhitespace()) index++
        }
        fun readString(limit: Int): String {
            require(index < source.length && source[index] == '"') { "Invalid info.json string" }
            index++
            val value = StringBuilder()
            while (index < source.length) {
                val ch = source[index++]
                if (ch == '"') return value.toString()
                if (ch == '\\') {
                    require(index < source.length) { "Invalid info.json escape" }
                    when (val escaped = source[index++]) {
                        '"' -> value.append('"')
                        '\\' -> value.append('\\')
                        '/' -> value.append('/')
                        'b' -> value.append('\b')
                        'f' -> value.append('\u000C')
                        'n' -> value.append('\n')
                        'r' -> value.append('\r')
                        't' -> value.append('\t')
                        'u' -> {
                            require(index + 4 <= source.length) { "Invalid info.json unicode escape" }
                            val code = source.substring(index, index + 4).toIntOrNull(16)
                                ?: error("Invalid info.json unicode escape")
                            index += 4
                            value.append(code.toChar())
                        }
                        else -> error("Invalid info.json escape")
                    }
                } else {
                    require(ch >= ' ') { "Invalid info.json string" }
                    value.append(ch)
                }
                require(value.length <= limit) { "info.json value rejected" }
            }
            error("Unterminated info.json string")
        }
        skipWs()
        require(index < source.length && source[index] == '{') { "Invalid info.json" }
        index++
        val fields = LinkedHashMap<String, String>()
        skipWs()
        if (index < source.length && source[index] == '}') {
            index++
        } else {
            while (true) {
                skipWs()
                require(index < source.length) { "Invalid info.json" }
                if (source[index] == '}') { index++; break }
                require(index < source.length && source[index] == '"') { "Invalid info.json key" }
                val key = readString(64)
                require(key.isNotEmpty() && key.none(Char::isISOControl)) { "Invalid info.json key" }
                skipWs()
                require(index < source.length && source[index] == ':') { "Invalid info.json separator" }
                index++
                skipWs()
                require(index < source.length) { "Invalid info.json value" }
                val value = if (source[index] == '"') {
                    readString(4096)
                } else {
                    val start = index
                    require(source[index] != '{' && source[index] != '[') { "Unsupported info.json value" }
                    while (index < source.length && source[index] !in charArrayOf(',', '}', ']') &&
                        !source[index].isWhitespace()) index++
                    require(index > start && index - start <= 256) { "Invalid info.json value" }
                    source.substring(start, index)
                }
                require(fields.size < MAX_CONFIG_FIELDS && !fields.containsKey(key)) { "Invalid info.json field" }
                fields[key] = value
                skipWs()
                require(index < source.length) { "Invalid info.json" }
                when (source[index]) {
                    ',' -> index++ // A trailing comma before '}' is tolerated.
                    '}' -> { index++; break }
                    else -> error("Invalid info.json separator")
                }
            }
        }
        skipWs()
        require(index == source.length) { "Invalid info.json tail" }
        return fields
    }
}
