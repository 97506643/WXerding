package com.luckycry.blackearstud.payment

import io.github.libxposed.api.XposedInterface

/** Official 8.0.80/3220 message accessors; no guessed field_content fallback. */
internal class PaymentMessageBridge80(
    private val api: XposedInterface,
    private val report: (String, Throwable?) -> Unit
) {
    data class Message(val host: Any, val content: String, val talker: String,
                       val sender: String, val outgoing: Boolean, val id: Long, val account: String)
    private val handles = ArrayList<XposedInterface.HookHandle>()
    fun install(loader: ClassLoader, id: String, accept: (Message) -> Unit) {
        val services = PaymentServices80(loader)
        val message = loader.loadClass("com.tencent.mm.storage.i9")
        val base = loader.loadClass("tm.d8")
        check(base.isAssignableFrom(message))
        val content = message.getDeclaredMethod("j")
        val talker = base.getDeclaredMethod("N0")
        // j9.Ec's issend log argument is d8.C0(), independently decoded.
        val outgoing = base.getDeclaredMethod("C0")
        val msgId = base.getDeclaredMethod("getMsgId")
        check(content.returnType == String::class.java && talker.returnType == String::class.java)
        check(outgoing.returnType == Int::class.javaPrimitiveType && msgId.returnType == Long::class.javaPrimitiveType)
        fun dispatch(host: Any) {
            try {
                val account = services.account()
                if (account.isBlank()) return
                val text = content.invoke(host) as? String ?: return
                val chat = talker.invoke(host) as? String ?: return
                if (chat.isBlank() || text.length > 1_048_576) return
                val sender = if (chat.endsWith("@chatroom") || chat.endsWith("@im.chatroom")) text.substringBefore(":\n", "") else chat
                val sent = outgoing.invoke(host) != 0
                val localId = msgId.invoke(host) as Long
                if (services.account() != account) return
                accept(Message(host, text, chat, sender, sent, localId, account))
            } catch (error: Throwable) { report("$id.message", error) }
        }
        try {
            val insert = loader.loadClass("com.tencent.mm.storage.j9").getDeclaredMethod(
                "Ec", message, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            check(insert.returnType == Long::class.javaPrimitiveType)
            handles += api.hook(insert).setId("blackearstud.payment.$id.insert").intercept { chain ->
                val result = chain.proceed()
                if (result is Long && result > 0L) dispatch(chain.args[0]!!)
                result
            }
            val notify = loader.loadClass("com.tencent.mm.booter.notification.x").getDeclaredMethod("o", message)
            check(notify.returnType == Int::class.javaPrimitiveType)
            handles += api.hook(notify).setId("blackearstud.payment.$id.notification").intercept { chain ->
                val result = chain.proceed()
                dispatch(chain.args[0]!!)
                result
            }
        } catch (error: Throwable) { dispose(); throw error }
    }
    fun dispose() { handles.asReversed().forEach { runCatching { it.unhook() } }; handles.clear() }
}
