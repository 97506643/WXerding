package com.luckycry.blackearstud.xposed

import java.lang.reflect.Field
import java.security.MessageDigest

/** Exact 8.0.80/3220 native message ABI, verified against the official APK. */
class ChatMessageAccess(loader: ClassLoader) {
    private val messageClass = loader.loadClass("com.tencent.mm.storage.i9")
    private val base = loader.loadClass("tm.d8")
    private val localId = base.getDeclaredMethod("getMsgId")
    private val serverId = base.getDeclaredMethod("G0")
    private val talker = base.getDeclaredMethod("N0")
    private val direction = base.getDeclaredMethod("C0")
    private val type = base.getDeclaredMethod("getType")
    private val account = loader.loadClass("o61.z1").getDeclaredMethod("u")
    // f9 overrides getCreateTime for shared messages. Read the real row column
    // rather than accidentally showing a shared source message's original time.
    private val created: Field = base.getDeclaredField("field_createTime").apply { isAccessible = true }

    data class Snapshot(val localId: Long, val serverId: Long, val createTime: Long,
                        val talker: String, val direction: Int, val type: Int)

    init {
        check(localId.returnType == Long::class.javaPrimitiveType)
        check(serverId.returnType == Long::class.javaPrimitiveType)
        check(created.type == Long::class.javaPrimitiveType)
        check(talker.returnType == String::class.java)
        check(account.returnType == String::class.java)
        check(direction.returnType == Int::class.javaPrimitiveType && type.returnType == Int::class.javaPrimitiveType)
    }

    fun snapshot(message: Any): Snapshot? {
        if (!messageClass.isInstance(message)) return null
        return runCatching {
            Snapshot((localId.invoke(message) as Number).toLong(), (serverId.invoke(message) as Number).toLong(),
                created.getLong(message), talker.invoke(message) as? String ?: "",
                (direction.invoke(message) as Number).toInt(), (type.invoke(message) as Number).toInt())
        }.getOrNull()
    }

    /** Stable content-free key. Pending sends without positive server ID have no recall key. */
    fun keyOf(message: Any): String? {
        val value = snapshot(message) ?: return null
        if (value.serverId <= 0L || value.talker.isBlank()) return null
        val bytes = "${value.talker}\u0000${value.serverId}".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    /** Current account scope for module-private display overrides; never persisted in clear text. */
    fun localTimeKey(message: Any): String? {
        val value = snapshot(message) ?: return null
        val owner = runCatching { account.invoke(null) as? String }.getOrNull()?.takeIf(String::isNotBlank) ?: return null
        return com.luckycry.blackearstud.core.LocalMessageEditRules.timeKey(owner, value.talker, value.localId,
            value.serverId, value.createTime, value.type)
    }
}
