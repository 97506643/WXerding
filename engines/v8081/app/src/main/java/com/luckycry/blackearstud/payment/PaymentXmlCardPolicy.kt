package com.luckycry.blackearstud.payment

import java.io.StringReader
import java.net.URI
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** Data-only bounded allowlist for ordinary type5 webpage and type3 external-link music cards.
 * Not a general XML executor, music-video/small-program builder or attachment importer.
 */
internal object PaymentXmlCardPolicy {
    const val MAX_CHARS = 16_384
    data class Card(val xml: String, val appId: String, val title: String, val url: String,
        val type: Int, val lowUrl: String, val dataUrl: String, val lowDataUrl: String)

    fun parse(raw: String): Card? = runCatching {
        require(raw.length in 1..MAX_CHARS)
        var source = raw.trim()
        // No declarations, processing instructions, DTD, comments, namespaces or entity definitions.
        // Reject before the platform parser is instantiated, including providers with weak defaults.
        require(!source.contains("<?"))
        var p = 0
        while (true) {
            val next = source.indexOf("<!", p)
            if (next < 0) break
            require(source.startsWith("<![CDATA[", next))
            val end = source.indexOf("]]>", next + 9)
            require(end >= 0)
            p = end + 3
        }
        require(source.none { it == '\u0000' || (it.code < 32 && it !in "\t\r\n") })
        // Limit raw nesting before DOM allocation. Native parsing receives canonical reconstructed XML.
        var depth = 0; var count = 0; var index = 0
        while (index < source.length) {
            if (source.startsWith("<![CDATA[",index)) { index=source.indexOf("]]>",index+9)+3; continue }
            if (source[index]=='<') {
                val end=source.indexOf('>',index+1); require(end>index)
                if(source.getOrNull(index+1)=='/') depth-- else {
                    count++;require(count<=64)
                    if(source[end-1]!='/')depth++
                }
                require(depth in 0..5);index=end
            }
            index++
        }
        require(depth==0)
        if (source.startsWith("<appmsg") && !source.startsWith("<appmessage")) source="<msg>$source</msg>"
        val factory=DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware=true
            isExpandEntityReferences=false
            // Android's Harmony DOM does not implement all Xerces feature names. The
            // security boundary is the mandatory pre-parser declaration/PI rejection,
            // no namespaces, reject-all entity resolver, and fresh allowlisted output.
            // These platform-specific features are additional hardening, not that boundary.
            for((name,enabled) in listOf("http://apache.org/xml/features/disallow-doctype-decl" to true,
                "http://xml.org/sax/features/external-general-entities" to false,
                "http://xml.org/sax/features/external-parameter-entities" to false,
                "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false)) {
                try { setFeature(name,enabled) } catch (_:javax.xml.parsers.ParserConfigurationException) { }
            }
        }
        val builder=factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> throw SAXException("External entity forbidden") }
        builder.setErrorHandler(object:DefaultHandler() {
            override fun error(e:org.xml.sax.SAXParseException){throw e}
            override fun fatalError(e:org.xml.sax.SAXParseException){throw e}
        })
        val document=builder.parse(InputSource(StringReader(source)))
        val root=document.documentElement
        require(root.tagName=="msg");attributes(root,emptySet())
        val roots=children(root)
        require(roots.map{it.tagName}.toSet().size==roots.size)
        require(roots.all{it.tagName in setOf("appmsg","appinfo")})
        val app=roots.single{it.tagName=="appmsg"}
        attributes(app,setOf("appid","sdkver"))
        val appId=app.getAttribute("appid").trim()
        require(appId.isEmpty()||appId.matches(Regex("[A-Za-z0-9_]{1,64}")))
        val sdk=app.getAttribute("sdkver").trim();require(sdk.isEmpty()||sdk.matches(Regex("[0-9]{1,12}")))
        val items=children(app)
        require(items.map{it.tagName}.toSet().size==items.size)
        val allowed=setOf("title","des","type","action","showtype","content","url","lowurl","thumburl",
            "appattach","sourceusername","sourcedisplayname","commenturl","dataurl","lowdataurl")
        require(items.all{it.tagName in allowed})
        val values=linkedMapOf<String,String>()
        for(item in items) {
            attributes(item,emptySet())
            if(item.tagName=="appattach") {
                val attachments=children(item)
                require(attachments.map{it.tagName}.toSet().size==attachments.size)
                for(part in attachments) {
                    attributes(part,emptySet());val text=leaf(part)
                    require(part.tagName in setOf("totallen","attachid","fileext","emoticonmd5","cdnattachurl","aeskey"))
                    require(if(part.tagName=="totallen") text.isEmpty()||text=="0" else text.isEmpty())
                }
            } else values[item.tagName]=leaf(item)
        }
        val type=when(values["type"]) { "5"->5;"3"->3;else->error("Unsupported AppMsg type") }
        val title=values["title"].orEmpty();require(title.isNotBlank()&&title.length<=2048)
        val url=values["url"].orEmpty();require(publicWebUrl(url))
        val lowUrl=values["lowurl"].orEmpty()
        val dataUrl=values["dataurl"].orEmpty()
        val lowDataUrl=values["lowdataurl"].orEmpty()
        if(type==3)require(publicWebUrl(dataUrl))
        else require("dataurl" !in values && "lowdataurl" !in values)
        for(key in listOf("lowurl","thumburl","commenturl","dataurl","lowdataurl")) values[key]?.takeIf{it.isNotEmpty()}?.let{require(publicWebUrl(it))}
        require(values["action"].orEmpty() in setOf("","view"))
        require(values["showtype"].orEmpty() in setOf("","0"))
        require(values["content"].orEmpty().isEmpty())
        // Unknown appinfo metadata is rejected, never forwarded into a plugin-specific parser.
        val appInfo=roots.firstOrNull{it.tagName=="appinfo"}
        var appName="";var version=""
        if(appInfo!=null) {
            attributes(appInfo,emptySet());val info=children(appInfo)
            require(info.map{it.tagName}.toSet().size==info.size&&info.all{it.tagName in setOf("appname","version")})
            for(item in info){attributes(item,emptySet());val text=leaf(item)
                if(item.tagName=="appname"){require(text.length<=256);appName=text}
                else {require(text.isEmpty()||text.matches(Regex("[0-9]{1,12}")));version=text}
            }
        }
        // Build fresh allowlisted XML, preserving only verified webpage/music fields. No source
        // msgsource, attachment IDs, cached paths or native music-video extensions survive.
        val normalized=buildString {
            append("<msg><appmsg appid=\"").append(escape(appId)).append("\" sdkver=\"").append(escape(sdk)).append("\">")
            for((key,value)in values)append('<').append(key).append('>').append(escape(value)).append("</").append(key).append('>')
            append("</appmsg>")
            if(appInfo!=null)append("<appinfo><appname>").append(escape(appName)).append("</appname><version>").append(escape(version)).append("</version></appinfo>")
            append("</msg>")
        }
        require(normalized.length<=MAX_CHARS)
        Card(normalized,appId,title,url,type,lowUrl,dataUrl,lowDataUrl)
    }.getOrNull()

    private fun attributes(element:Element,allowed:Set<String>) {
        require(element.namespaceURI.isNullOrEmpty() && !element.tagName.contains(':'))
        for(i in 0 until element.attributes.length) {
            val attribute=element.attributes.item(i)
            require(attribute.nodeName in allowed && attribute.namespaceURI.isNullOrEmpty())
        }
    }
    private fun children(element:Element):List<Element> = buildList {
        val nodes=element.childNodes
        for(i in 0 until nodes.length)when(val node=nodes.item(i)) {
            is Element -> add(node)
            else -> require((node.nodeType==Node.TEXT_NODE||node.nodeType==Node.CDATA_SECTION_NODE) && node.nodeValue.orEmpty().isBlank())
        }
    }
    private fun leaf(element:Element):String {
        val nodes=element.childNodes;val out=StringBuilder()
        for(i in 0 until nodes.length) {
            val node=nodes.item(i)
            require(node.nodeType==Node.TEXT_NODE||node.nodeType==Node.CDATA_SECTION_NODE)
            out.append(node.nodeValue.orEmpty())
        }
        val text=out.toString().trim();require(text.length<=8192)
        // No path/URI may be smuggled into a field consumed as a local asset by host extensions.
        val lower=text.lowercase(Locale.ROOT)
        require(listOf("file:","content:","javascript:","data:","intent:","/data/","/sdcard/","/storage/","\\\\").none{lower.contains(it)})
        return text
    }
    fun publicWebUrl(value:String):Boolean = runCatching {
        require(value.length in 1..4096 && value.none{it.isWhitespace()||it.isISOControl()} && !value.contains('\\'))
        val uri=URI(value);val host=uri.host?.lowercase(Locale.ROOT)?:return false
        require(uri.scheme?.lowercase(Locale.ROOT) in setOf("http","https") && uri.rawUserInfo==null && uri.port in setOf(-1,80,443))
        require(host.contains('.') && !host.endsWith('.') && !host.contains(':') && host.none{it=='%'} )
        require(host !in setOf("localhost","localhost.localdomain") && !host.endsWith(".localhost") && !host.endsWith(".local") && !host.endsWith(".internal"))
        // No DNS or HTTP here. Reject numeric hosts conservatively, including legacy numeric spellings.
        require(!host.matches(Regex("[0-9.]+")) && !host.startsWith("0x"))
        true
    }.getOrDefault(false)
    private fun escape(value:String)=value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;")
}
