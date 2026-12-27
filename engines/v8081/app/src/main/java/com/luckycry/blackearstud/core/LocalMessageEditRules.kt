package com.luckycry.blackearstud.core

import java.io.StringReader
import java.security.MessageDigest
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
    data class Source(val key: String, val timeKey: String, val text: String, val created: Long)
    data class Entry(val at: Long, val text: String)
    data class TimeEntry(val at: Long, val millis: Long)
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
        val identity = listOf(account, talker, id.toString(), server.toString(), created.toString(), type.toString())
        return Source(hash((identity + hash(raw)).joinToString("\u0000")), timeKey(account, talker, id, server, created, type), text, created)
    }
    fun timeKey(account: String, talker: String, id: Long, server: Long, created: Long, type: Int): String =
        hash(listOf(account, talker, id.toString(), server.toString(), created.toString(), type.toString()).joinToString("\u0000"))
    fun validText(text: String): Boolean = text.length in 1..MAX_TEXT && text.none { it == '\u0000' || (it.isISOControl() && it !in "\n\r\t") }
    fun hash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    fun bounded(values: Map<String, Entry>, now: Long): LinkedHashMap<String, Entry> {
        val result = LinkedHashMap<String, Entry>()
        var used = 0
        for ((key, entry) in values.entries.sortedByDescending { it.value.at }) {
            if (!key.matches(Regex("[0-9a-f]{64}")) || now - entry.at !in 0..TTL || !validText(entry.text)) continue
            val size = entry.text.toByteArray(Charsets.UTF_8).size
            if (result.size >= MAX_ENTRIES || used + size > MAX_TOTAL) continue
            result[key] = entry; used += size
        }
        return result
    }
    fun validTime(millis: Long): Boolean = millis in 0L..4_102_444_800_000L
    fun boundedTimes(values: Map<String, TimeEntry>, now: Long): LinkedHashMap<String, TimeEntry> {
        val result = LinkedHashMap<String, TimeEntry>()
        for ((key, entry) in values.entries.sortedByDescending { it.value.at }) {
            if (!key.matches(Regex("[0-9a-f]{64}")) || now - entry.at !in 0..TTL || !validTime(entry.millis)) continue
            if (result.size >= MAX_ENTRIES) continue
            result[key] = entry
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
