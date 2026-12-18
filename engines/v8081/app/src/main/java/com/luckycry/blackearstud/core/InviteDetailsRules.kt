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
    fun id(value: String) = value.length in 1..256 && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@" }
    fun room(value: String) = id(value) && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"))
    private fun person(value: String) = id(value) && !room(value)

    /**
     * APK tp3.e maps link.$name to template variables; ln5.e reads link_profile's
     * memberlist.member.username separately from nickname. Only this exact, explicit
     * two-variable Chinese invitation sentence has unambiguous inviter/invitee roles.
     * Unknown templates, self pronouns and join-by-QR notices deliberately return null.
     */
    fun parse(xml: String): Invite? {
        if (xml.length !in 1..65_536 || xml.contains("<!DOCTYPE", true) || xml.contains("<!ENTITY", true)) return null
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                for (feature in listOf("http://xml.org/sax/features/external-general-entities",
                    "http://xml.org/sax/features/external-parameter-entities",
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd")) {
                    try { setFeature(feature, false) } catch (_: javax.xml.parsers.ParserConfigurationException) { }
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
            val root = builder.parse(InputSource(StringReader(xml))).documentElement
            if (root.tagName != "sysmsg" || root.getAttribute("type") != "sysmsgtemplate") return null
            val content = root.one("sysmsgtemplate")?.one("content_template") ?: return null
            val template = content.one("template")?.textContent ?: return null
            val variable = "[${'$'}]([A-Za-z0-9_]{1,40})[${'$'}]"
            val match = listOf("${variable}邀请${variable}加入(?:了)?群聊[。]?",
                "“$variable”邀请“$variable”加入(?:了)?群聊[。]?",
                "\"$variable\"邀请\"$variable\"加入(?:了)?群聊[。]?")
                .firstNotNullOfOrNull { Regex("^${it}${'$'}").matchEntire(template) } ?: return null
            val from = match.groupValues[1]; val to = match.groupValues[2]
            if (from == to) return null
            val list = content.one("link_list") ?: return null
            val links = list.elements("link")
            if (links.size != 2 || links.map { it.getAttribute("name") }.toSet() != setOf(from, to)) return null
            fun users(name: String): List<String>? {
                val link = links.singleOrNull { it.getAttribute("name") == name } ?: return null
                if (link.getAttribute("type") != "link_profile") return null
                val members = link.one("memberlist")?.elements("member") ?: return null
                if (members.size !in 1..MAX_INVITEES) return null
                val ids = members.map { it.one("username")?.textContent ?: return null }
                if (ids.any { !person(it) } || ids.distinct().size != ids.size) return null
                return ids
            }
            val inviter = users(from)?.singleOrNull() ?: return null
            val invitees = users(to) ?: return null
            if (inviter in invitees) return null
            Invite(inviter, invitees)
        } catch (_: Exception) { null }
    }
    private fun Element.elements(name: String): List<Element> {
        val result = ArrayList<Element>()
        for (i in 0 until childNodes.length) (childNodes.item(i) as? Element)?.takeIf { it.tagName == name }?.let(result::add)
        return result
    }
    private fun Element.one(name: String) = elements(name).singleOrNull()
}
