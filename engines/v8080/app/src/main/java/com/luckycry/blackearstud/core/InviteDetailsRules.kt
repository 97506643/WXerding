package com.luckycry.blackearstud.core

import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Strict observed template grammar, not display-name extraction or historical reconstruction. */
internal object InviteDetailsRules {
    const val PREFIX = "[黑耳钉邀请详情] "
    const val MAX_INVITEES = 40
    data class Invite(val inviter: String, val invitees: List<String>) {
        fun text(total: Long) = "$PREFIX$inviter 邀请 ${invitees.joinToString("、")} 加入群聊，已观测累计邀请 $total 次"
        fun ids() = listOf(inviter) + invitees
    }
    data class RoomMember(
        val wxId: String,
        val displayName: String,
        val inviterWxId: String,
        val inviterDisplayName: String = "",
        val inviterGroupName: String = ""
    )
    data class ParseResult(val invite: Invite?, val failure: String?, val repaired: Boolean = false)
    fun id(value: String) = value.length in 1..256 && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@" }
    fun room(value: String) = id(value) && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"))
    private fun person(value: String) = id(value) && !room(value)
    private val bareAmpersand = Regex("&(?!(?:amp|lt|gt|quot|apos);|#(?:[0-9]+|x[0-9A-Fa-f]+);)")

    /**
     * APK tp3.e maps link.$name to template variables; ln5.e reads link_profile's
     * memberlist.member.username separately from nickname. Only this exact, explicit
     * two-variable Chinese invitation sentence has unambiguous inviter/invitee roles.
     * Unknown templates, self pronouns and join-by-QR notices deliberately return null.
     */
    fun parse(xml: String): Invite? = parseDetailed(xml).invite

    /** Reads only bounded member fields from the current chatroom.roomdata protobuf blob. */
    fun roomMembers(bytes: ByteArray): List<RoomMember>? {
        if (bytes.isEmpty() || bytes.size > 2_000_000) return null
        val input = ProtoReader(bytes)
        val result = ArrayList<RoomMember>()
        while (!input.done()) {
            val tag = input.varint() ?: return null
            if (tag <= 0 || tag > Int.MAX_VALUE) return null
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7).toInt()
            if (field == 0) return null
            if (field == 1 && wire == 2) {
                if (result.size >= 5_000) return null
                val nested = input.bytes() ?: return null
                val member = roomMember(nested) ?: return null
                if (result.any { it.wxId == member.wxId }) return null
                result += member
            } else if (!input.skip(wire)) return null
        }
        return result
    }

    private fun roomMember(bytes: ByteArray): RoomMember? {
        val input = ProtoReader(bytes)
        var wxId = ""
        var displayName = ""
        var inviter = ""
        while (!input.done()) {
            val tag = input.varint() ?: return null
            if (tag <= 0 || tag > Int.MAX_VALUE) return null
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7).toInt()
            if (field == 0) return null
            if (wire == 2 && field in setOf(1, 2, 4)) {
                val value = input.bytes()?.toString(Charsets.UTF_8) ?: return null
                when (field) {
                    1 -> wxId = value
                    2 -> displayName = value.take(160)
                    4 -> inviter = value
                }
            } else if (!input.skip(wire)) return null
        }
        if (!person(wxId) || inviter.isNotEmpty() && !person(inviter)) return null
        return RoomMember(wxId, displayName, inviter)
    }

    private class ProtoReader(private val data: ByteArray) {
        private var position = 0
        fun done() = position == data.size
        fun varint(): Long? {
            var value = 0L
            for (index in 0 until 10) {
                if (position >= data.size) return null
                val byte = data[position++].toInt() and 0xff
                if (index == 9 && byte > 1) return null
                value = value or ((byte and 0x7f).toLong() shl (index * 7))
                if (byte and 0x80 == 0) return value
            }
            return null
        }
        fun bytes(): ByteArray? {
            val length = varint() ?: return null
            if (length < 0 || length > data.size - position) return null
            val end = position + length.toInt()
            return data.copyOfRange(position, end).also { position = end }
        }
        fun skip(wire: Int): Boolean = when (wire) {
            0 -> varint() != null
            1 -> advance(8)
            2 -> bytes() != null
            5 -> advance(4)
            else -> false
        }
        private fun advance(amount: Int): Boolean {
            if (amount > data.size - position) return false
            position += amount
            return true
        }
    }

    /**
     * WeChat can persist user-supplied nickname text with a bare ampersand or an XML 1.0
     * control character. Normalize only those text-safety defects, then keep the same
     * strict document/template/member validation. DTD/entity declarations are rejected
     * before normalization and are never expanded.
     */
    fun parseDetailed(xml: String): ParseResult {
        if (xml.length !in 1..65_536) return ParseResult(null, "xml_size")
        if (xml.contains("<!DOCTYPE", true) || xml.contains("<!ENTITY", true)) return ParseResult(null, "xml_blocked")
        val safeXml = normalizeXml10(xml)
        val repaired = safeXml != xml
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                for (feature in listOf("http://xml.org/sax/features/external-general-entities",
                    "http://xml.org/sax/features/external-parameter-entities",
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd")) {
                    // Android XML providers may report an unsupported optional feature as
                    // SAXNotRecognized/NotSupported rather than ParserConfigurationException.
                    try { setFeature(feature, false) } catch (_: Exception) { }
                }
                // Android/JVM implementations differ on optional ACCESS_EXTERNAL_* properties;
                // explicit entity rejection plus disabled SAX entities is authoritative here.
                try { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") } catch (_: IllegalArgumentException) { }
                try { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") } catch (_: IllegalArgumentException) { }
            }
            val builder = factory.newDocumentBuilder().apply {
                setErrorHandler(DefaultHandler())
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            val root = builder.parse(InputSource(StringReader(safeXml))).documentElement
            if (root.tagName != "sysmsg" || root.getAttribute("type") != "sysmsgtemplate") return ParseResult(null, "structure", repaired)
            val content = root.one("sysmsgtemplate")?.one("content_template") ?: return ParseResult(null, "structure", repaired)
            val template = content.one("template")?.textContent ?: return ParseResult(null, "structure", repaired)
            val variable = "(?:[$]\\{[$]|[$])([A-Za-z0-9_]{1,40})[$](?:\\})?"
            val match = listOf("${variable}邀请${variable}加入(?:了)?群聊[。]?",
                "“$variable”邀请“$variable”加入(?:了)?群聊[。]?",
                "\"$variable\"邀请\"$variable\"加入(?:了)?群聊[。]?")
                .firstNotNullOfOrNull { Regex("^${it}${'$'}").matchEntire(template) } ?: return ParseResult(null, "sentence", repaired)
            val from = match.groupValues[1]; val to = match.groupValues[2]
            if (from == to) return ParseResult(null, "variables", repaired)
            val list = content.one("link_list") ?: return ParseResult(null, "links", repaired)
            val links = list.elements("link")
            if (links.size != 2 || links.map { it.getAttribute("name") }.toSet() != setOf(from, to)) return ParseResult(null, "links", repaired)
            fun users(name: String): List<String>? {
                val link = links.singleOrNull { it.getAttribute("name") == name } ?: return null
                if (link.getAttribute("type") != "link_profile") return null
                val members = link.one("memberlist")?.elements("member") ?: return null
                if (members.size !in 1..MAX_INVITEES) return null
                val ids = members.map { it.one("username")?.textContent ?: return null }
                if (ids.any { !person(it) } || ids.distinct().size != ids.size) return null
                return ids
            }
            val inviterIds = users(from) ?: return ParseResult(null, "members", repaired)
            val inviter = inviterIds.singleOrNull() ?: return ParseResult(null, "members", repaired)
            val invitees = users(to) ?: return ParseResult(null, "members", repaired)
            if (inviter in invitees) return ParseResult(null, "members", repaired)
            ParseResult(Invite(inviter, invitees), null, repaired)
        } catch (_: javax.xml.parsers.ParserConfigurationException) { ParseResult(null, "xml_parser", repaired) }
          catch (_: org.xml.sax.SAXException) { ParseResult(null, "xml_sax", repaired) }
          catch (_: java.io.IOException) { ParseResult(null, "xml_io", repaired) }
          catch (_: Exception) { ParseResult(null, "xml_other", repaired) }
    }
    private fun normalizeXml10(xml: String): String {
        val escaped = bareAmpersand.replace(xml, "&amp;")
        val out = StringBuilder(escaped.length)
        var index = 0
        while (index < escaped.length) {
            val first = escaped[index]
            val width = if (Character.isHighSurrogate(first) && index + 1 < escaped.length &&
                Character.isLowSurrogate(escaped[index + 1])) 2 else 1
            val codePoint = if (width == 2) Character.toCodePoint(first, escaped[index + 1]) else first.code
            if (codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD ||
                codePoint in 0x20..0xD7FF || codePoint in 0xE000..0xFFFD || codePoint in 0x10000..0x10FFFF) {
                out.appendCodePoint(codePoint)
            } else {
                out.append('\uFFFD')
            }
            index += width
        }
        return out.toString()
    }
    private fun Element.elements(name: String): List<Element> {
        val result = ArrayList<Element>()
        for (i in 0 until childNodes.length) (childNodes.item(i) as? Element)?.takeIf { it.tagName == name }?.let(result::add)
        return result
    }
    private fun Element.one(name: String) = elements(name).singleOrNull()
}
