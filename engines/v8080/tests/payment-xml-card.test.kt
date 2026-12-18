package com.luckycry.blackearstud.payment

fun main() {
    var checks=0
    fun case(ok:Boolean){check(ok){"XML policy case $checks"};checks++}
    fun xml(title:String="Hello",url:String="https://example.com/path?q=one&amp;b=two")="<msg><appmsg appid=\"\" sdkver=\"0\"><title>$title</title><des>Summary</des><type>5</type><url>$url</url></appmsg></msg>"
    val valid=PaymentXmlCardPolicy.parse(xml())
    case(valid!=null&&valid.url=="https://example.com/path?q=one&b=two")
    case(PaymentXmlCardPolicy.parse(valid!!.xml)==valid)
    case(PaymentXmlCardPolicy.parse(xml("A &amp; B &lt; C"))?.title=="A & B < C")
    case(PaymentXmlCardPolicy.parse(xml("<![CDATA[A < B & C]]>"))?.title=="A < B & C")
    case(PaymentXmlCardPolicy.parse("<appmsg><title>bare</title><type>5</type><url>https://example.org</url></appmsg>")!=null)
    case(PaymentXmlCardPolicy.parse(xml().replace("</appmsg>","<appattach><totallen>0</totallen><attachid></attachid></appattach></appmsg>"))!=null)
    for (bad in listOf("", "<", "x".repeat(16385),xml().replace("<type>5","<type>6"),
        xml().replace("<type>5</type>",""),xml().replace("<des>","<unknown>"),
        xml().replace("</appmsg>","<url>https://example.org/other</url></appmsg>"),
        xml().replace("<title>Hello</title>","<title></title>"),
        xml().replace("</appmsg>","<appattach><totallen>1</totallen></appattach></appmsg>"),
        xml().replace("</appmsg>","<appattach><attachid>private-id</attachid></appattach></appmsg>"),
        xml().replace("<msg>","<msg xmlns=\"https://example.org\">"),
        xml().replace("<title>","<title unexpected=\"1\">"),
        "<?xml version=\"1.0\"?>"+xml(),"<!DOCTYPE msg SYSTEM \"file:///sensitive\">"+xml(),
        "<!DOCTYPE msg [<!ENTITY leak SYSTEM \"https://example.org\">]>"+xml("&leak;"),
        xml("&#0;"),xml("file:///data/private"),xml("<x>nested</x>"),
        xml().replace("<msg>","<msg><!-- hidden -->"),
        xml().replace("</appmsg>","<refermsg><content>not allowed</content></refermsg></appmsg>")))
        case(PaymentXmlCardPolicy.parse(bad)==null)
    for(url in listOf("file:///sdcard/secret","content://private/doc","javascript:alert(1)","data:text/plain,test",
        "http://localhost/a","http://localhost.localdomain/a","http://example.local/a","http://127.0.0.1/a",
        "http://2130706433/a","http://0x7f000001/a","https://user:password@example.com/a","https://example.com:444/a",
        "https://example.com./a","http://[::1]/","https://example.com\\x","https://example.com/a b")) {
        case(!PaymentXmlCardPolicy.publicWebUrl(url))
        case(PaymentXmlCardPolicy.parse(xml(url=url))==null)
    }
    for(url in listOf("https://example.com","http://example.org:80/a","https://sub.example.net/path#anchor"))case(PaymentXmlCardPolicy.publicWebUrl(url))
    case(PaymentXmlCardPolicy.parse(xml("x".repeat(2049)))==null)
    case(PaymentXmlCardPolicy.parse(xml().replace("</appmsg>","<content>scriptless but unsupported</content></appmsg>"))==null)
    // Exact80 ordinary external-link music, not music-video or arbitrary AppMsg extensions.
    fun music(extra:String="",type:String="3",data:String="https://audio.example.com/track.mp3")=
        "<msg><appmsg appid=\"wx_music\" sdkver=\"0\"><title>Song &amp; Artist</title><des>Album</des><type>$type</type><url>https://music.example.com/song</url><dataurl>$data</dataurl>$extra</appmsg></msg>"
    val song=PaymentXmlCardPolicy.parse(music())
    case(song!=null&&song.type==3&&song.dataUrl=="https://audio.example.com/track.mp3"&&song.lowUrl.isEmpty()&&song.lowDataUrl.isEmpty())
    case(PaymentXmlCardPolicy.parse(song!!.xml)==song)
    case(PaymentXmlCardPolicy.parse(xml())?.type==5)
    val variants=PaymentXmlCardPolicy.parse(music("<lowurl>https://music.example.com/low</lowurl><lowdataurl>https://audio.example.com/low.aac</lowdataurl>"))
    case(variants!=null&&variants.lowUrl.endsWith("/low")&&variants.lowDataUrl.endsWith("/low.aac"))
    case(PaymentXmlCardPolicy.parse(variants!!.xml)==variants)
    case(PaymentXmlCardPolicy.parse(music().replace("<dataurl>https://audio.example.com/track.mp3</dataurl>","<dataurl><![CDATA[https://audio.example.com/a?q=1&b=2]]></dataurl>"))?.dataUrl=="https://audio.example.com/a?q=1&b=2")
    case(PaymentXmlCardPolicy.parse(music("<appattach><totallen>0</totallen><attachid></attachid></appattach>"))!=null)
    for(type in listOf("0","1","4","6","33","36","76","92","93","03","3.0"," 3 ")) {
        // Whitespace is trimmed in all leaves, like the existing webpage parser.
        case((PaymentXmlCardPolicy.parse(music(type=type))!=null)==(type==" 3 "))
    }
    for(data in listOf("","file:///data/private","content://private/doc","javascript:alert(1)","http://127.0.0.1/x","http://localhost/a","https://user:secret@example.com/a","https://example.com:444/a","https://example.com/a b","//example.com/a")) {
        case(PaymentXmlCardPolicy.parse(music(data=data))==null)
        for(key in listOf("lowurl","lowdataurl")) if(data.isNotEmpty())case(PaymentXmlCardPolicy.parse(music("<$key>$data</$key>"))==null)
    }
    for(extra in listOf("<dataurl>https://other.example.com/a</dataurl>","<lowdataurl>https://audio.example.com/a</lowdataurl><lowdataurl>https://audio.example.com/b</lowdataurl>",
        "<appattach><totallen>4</totallen></appattach>","<appattach><fileext>mp3</fileext></appattach>","<appattach><aeskey>secret</aeskey></appattach>",
        "<musicurl>https://audio.example.com/a</musicurl>","<musicvideodata><file>private</file></musicvideodata>","<weappinfo><appid>wx_other</appid></weappinfo>",
        "<dataurl unexpected=\"1\">https://audio.example.com/a</dataurl>","<refermsg><content>old message</content></refermsg>"))case(PaymentXmlCardPolicy.parse(music(extra))==null)
    case(PaymentXmlCardPolicy.parse(music().replace("<dataurl>https://audio.example.com/track.mp3</dataurl>",""))==null)
    case(PaymentXmlCardPolicy.parse(music().replace("<url>https://music.example.com/song</url>",""))==null)
    case(PaymentXmlCardPolicy.parse(xml().replace("</appmsg>","<dataurl>https://audio.example.com/a</dataurl></appmsg>"))==null)
    case(PaymentXmlCardPolicy.parse(xml().replace("</appmsg>","<lowdataurl></lowdataurl></appmsg>"))==null)
    case(PaymentXmlCardPolicy.parse(music("<content>file:///data/not-allowed</content>"))==null)
    case(PaymentXmlCardPolicy.parse(music("<thumburl>content://private/thumbnail</thumburl>"))==null)
    println("PASS $checks real XML webpage/music-card data policy checks; no network, host or native execution")
}
