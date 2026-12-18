package com.luckycry.blackearstud.payment

import java.lang.reflect.Modifier

/** Exact official 8.0.80/3220 ABI, independently checked offline. No retries on unknown send outcome. */
internal class PaymentServices80(loader: ClassLoader) {
    private val queueType = loader.loadClass("com.tencent.mm.modelbase.s1")
    private val scene = loader.loadClass("com.tencent.mm.modelbase.n1")
    private val getter = loader.loadClass("zp0.j1").getDeclaredMethod("e").apply {
        check(Modifier.isStatic(modifiers) && returnType == queueType); isAccessible = true
    }
    private val sender = queueType.getDeclaredMethod("g", scene).apply {
        check(!Modifier.isStatic(modifiers) && returnType == Boolean::class.javaPrimitiveType); isAccessible = true
    }
    private val self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply {
        check(Modifier.isStatic(modifiers) && returnType == String::class.java); isAccessible = true
    }
    fun account(): String = runCatching { self.invoke(null) as? String ?: "" }.getOrDefault("")
    /** true means accepted by native queue, NOT a server acknowledgement or an amount received. */
    fun send(request: Any): Boolean {
        require(scene.isInstance(request)) { "Unexpected payment request ABI" }
        val queue = getter.invoke(null) ?: return false
        check(queueType.isInstance(queue))
        return sender.invoke(queue, request) == true
    }
}
