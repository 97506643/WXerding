/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * Host constructor independently inspected in official WeChat8.0.80/3220.
 */
package com.luckycry.blackearstud.payment

/** Explicitly opt-in result reply only. Never retries a constructor or a submitted native scene. */
internal class PaymentTextReply80(loader: ClassLoader) {
    private val services = PaymentServices80(loader)
    private val type = loader.loadClass("q61.s0")
    private val constructor = type.getDeclaredConstructor(String::class.java, String::class.java,
        Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Long::class.javaPrimitiveType,
        String::class.java)
    private val atConstructor = type.getDeclaredConstructor(String::class.java, String::class.java,
        Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Any::class.java, String::class.java)
    private val localId = type.getDeclaredField("f").apply {
        check(this.type == Long::class.javaPrimitiveType); isAccessible = true
    }
    init { check(loader.loadClass("com.tencent.mm.modelbase.n1").isAssignableFrom(type)) }

    /** true means native queue accepted the text, never a delivery/read acknowledgement. */
    fun send(talker: String, text: String): Boolean = submit(talker,text,null)
    fun sendAt(talker: String, sender: String, text: String): Boolean {
        if (!talker.endsWith("@chatroom") && !talker.endsWith("@im.chatroom")) return send(talker,text)
        require(sender.isNotBlank() && sender.length <= 256 && sender.matches(Regex("[A-Za-z0-9_@.:-]+")))
        val source = hashMapOf("atuserlist" to "<![CDATA[$sender]]>")
        return submit(talker,"@$sender\u2005$text",source)
    }
    private fun submit(talker: String, text: String, source: HashMap<String,String>?): Boolean {
        require(talker.isNotBlank() && talker.length <= 256 && !talker.any { it.isWhitespace() || it.isISOControl() })
        require(text.isNotBlank() && text.length <= 16_384)
        val account = services.account()
        if (account.isBlank()) return false
        // Native constructor makes its own outgoing local row. Do not manually insert or replay it.
        val request = if (source == null) constructor.newInstance(talker, text, 1, 0, 0L, null)
            else atConstructor.newInstance(talker,text,1,1,source,null)
        if (services.account() != account || localId.getLong(request) <= 0L) return false
        return services.send(request)
    }
}
