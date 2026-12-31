package com.luckycry.blackearstud.core

import java.io.StringReader
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Local DISPLAY overrides only. Payment/transfer/system/media payloads are never editable. */
internal object LocalMessageEditRules {
    const val MARK = "[本机已修改] "
    const val MAX_TEXT = 16_384
    const val MAX_ENTRIES = 256
    const val MAX_TOTAL = 1_048_576
    const val TTL = 90L * 24 * 60 * 60 * 1000
    data class Source(val key: String, val text: String, val created: Long)
    data class Entry(val at: Long, val text: String)
    data class TimeEntry(val at: Long, val millis: Long)
    private val keyPattern = Regex("[0-9a-f]{64}")
    private val timeFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    fun timeText(millis: Long, zone: ZoneId): String = timeFormat.format(Instant.ofEpochMilli(millis).atZone(zone))

    /** A strict wall time, never roll an invalid date or a skipped DST hour forward. */
    fun parseTime(text: String, zone: ZoneId, initial: Long): Long? = runCatching {
        val local = LocalDateTime.parse(text.trim(), timeFormat)
        if (local.year !in 1970..9999) return null
        val offsets = zone.rules.getValidOffsets(local)
        val original = Instant.ofEpochMilli(initial).atZone(zone)
        val offset = original.offset.takeIf { it in offsets } ?: offsets.firstOrNull() ?: return null
        local.toInstant(offset).toEpochMilli().takeIf { it > 0 }
    }.getOrNull()

    fun boundedTimes(input: Map<String, TimeEntry>, now: Long): Map<String, TimeEntry> = input.entries
        .filter { (key, entry) -> keyPattern.matches(key) && entry.at in (now - TTL)..now &&
            entry.millis in 1L..253402300799999L }
        .sortedByDescending { it.value.at }.take(MAX_ENTRIES).associate { it.key to it.value }

    fun decodeTimes(values: Map<String, *>, now: Long): Map<String, TimeEntry> {
        val entries = linkedMapOf<String, TimeEntry>()
        for ((key, raw) in values.entries.take(MAX_ENTRIES * 2)) {
            if (raw !is String || raw.length !in 3..40) continue
            val parts = raw.split(':', limit = 2)
            if (parts.size != 2) continue
            entries[key] = TimeEntry(parts[0].toLongOrNull() ?: continue, parts[1].toLongOrNull() ?: continue)
        }
        return boundedTimes(entries, now)
    }
    fun source(account: String, talker: String, id: Long, server: Long, created: Long, type: Int, raw: String): Source? {
        if (account.isBlank() || talker.isBlank() || id <= 0 || server < 0 || created <= 0 || raw.length > 131_072) return null
        val body = if ((talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")) && raw.indexOf(":\n") in 1..256)
            raw.substring(raw.indexOf(":\n") + 2) else raw
        val text = when (type) {
            1 -> body
            49 -> quoteTitle(body) ?: return null
            else -> return null
        }
        if (!validText(text)) return null
        return Source(hash(listOf(account, talker, id.toString(), server.toString(), created.toString(), type.toString(), hash(raw)).joinToString("\u0000")), text, created)
    }
    fun validText(text: String): Boolean = text.length in 1..MAX_TEXT && text.none { it == '\u0000' || (it.isISOControl() && it !in "\n\r\t") }
    private const val HEX = "0123456789abcdef"
    fun hash(value: String): String = buildString(64) {
        for (byte in MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))) {
            append(HEX[(byte.toInt() ushr 4) and 15]); append(HEX[byte.toInt() and 15])
        }
    }
    fun bounded(values: Map<String, Entry>, now: Long): LinkedHashMap<String, Entry> {
        val result = LinkedHashMap<String, Entry>()
        var used = 0
        for ((key, entry) in values.entries.sortedByDescending { it.value.at }) {
            if (!keyPattern.matches(key) || now - entry.at !in 0..TTL || !validText(entry.text)) continue
            val size = entry.text.toByteArray(Charsets.UTF_8).size
            if (result.size >= MAX_ENTRIES || used + size > MAX_TOTAL) continue
            result[key] = entry; used += size
        }
        return result
    }
    private fun quoteTitle(xml: String): String? {
        // Reject external entities/DOCTYPE before constructing any parser, even on old Android implementations.
        if (xml.contains("<!DOCTYPE", true) || xml.contains("<!ENTITY", true) || xml.length > 131_072) return null
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false; isNamespaceAware = false }
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            builder.setErrorHandler(object : org.xml.sax.helpers.DefaultHandler() {
                override fun error(error: org.xml.sax.SAXParseException) { throw error }
                override fun fatalError(error: org.xml.sax.SAXParseException) { throw error }
            })
            val root = builder.parse(InputSource(StringReader(xml))).documentElement
            val app = if (root.tagName == "appmsg") root else if (root.tagName == "msg") child(root, "appmsg") else null
            if (app == null || child(app, "type")?.textContent?.trim() != "57") null
            else child(app, "title")?.textContent
        } catch (_: Exception) { null }
    }
    private fun child(parent: Element, name: String): Element? {
        var item = parent.firstChild
        while (item != null) { if (item is Element && item.tagName == name) return item; item = item.nextSibling }
        return null
    }
}
