package com.luckycry.blackearstud.xposed

import android.os.Handler
import android.os.Looper
import java.lang.reflect.Modifier

/** Local Improve item notifications, including one's own published posts. Never writes native storage. */
internal class MomentsFakeLikeUiRefresh(
    loader: ClassLoader,
    private val enabled: () -> Boolean,
    private val account: () -> String?,
    private val hit: (String) -> Unit,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Key(val account: String, val post: Long)
    private val native = Native(loader)
    private val looper = Looper.getMainLooper()
    private val main = Handler(looper)
    private val lock = Any()
    private val pending = LinkedHashSet<Key>()
    private var scheduled = false
    private var stamp = 0L // main only; presentation field, never persisted
    private val task = Runnable { drain() }

    init { count("installed") }

    fun request(account: String, post: Long) {
        if (account.isBlank() || account.length > 512 || post == 0L || !allowed(account)) return
        var needsPost = false
        val stage = synchronized(lock) {
            pending.removeIf { it.account != account }
            val key = Key(account, post)
            when {
                key in pending -> "coalesced"
                pending.size >= 128 -> "budget_skip"
                else -> {
                    pending.add(key)
                    if (!scheduled) { scheduled = true; needsPost = true }
                    "queued"
                }
            }
        }
        count(stage)
        if (needsPost) post()
    }

    private fun allowed(expected: String): Boolean = try {
        enabled() && account() == expected
    } catch (error: Throwable) { fail("guard", error); false }

    private fun post() {
        val accepted = try { main.post(task) } catch (error: Throwable) { fail("post", error); false }
        if (!accepted) {
            synchronized(lock) { pending.clear(); scheduled = false }
            count("post_failed")
        }
    }

    private fun drain() {
        if (Looper.myLooper() !== looper) {
            synchronized(lock) { pending.clear(); scheduled = false }
            fail("thread", IllegalStateException("NotMainLooper")); return
        }
        val batch = synchronized(lock) {
            val result = ArrayList<Key>(16)
            val iterator = pending.iterator()
            while (iterator.hasNext() && result.size < 16) { result.add(iterator.next()); iterator.remove() }
            result
        }
        try {
            for (key in batch) if (allowed(key.account)) try { publish(key) }
                catch (error: Throwable) { fail("publish", error) } // native event may already be queued; never retry
        } finally {
            val again = synchronized(lock) { if (pending.isEmpty()) { scheduled = false; false } else true }
            if (again) post()
        }
    }

    private fun publish(key: Key) {
        val repository = native.repository()
        if (!allowed(key.account)) return
        val model = native.find.invoke(repository, key.post)
        if (model == null) { count("missing"); return }
        if (!native.model.isInstance(model) || native.id.invoke(model) != key.post || native.ad.invoke(model) == true) return
        val owner = native.owner.invoke(model) as? String ?: return
        if (owner.isBlank() || owner.length > 512) return
        val record = native.info.invoke(model) ?: return
        if (!native.record.isInstance(record) || native.post.getLong(record) != key.post || native.user.get(record) != owner ||
            native.recordAd.invoke(record) == true || native.local.getInt(record) !in setOf(0, 2) ||
            native.source.getInt(record) and (2 or 4 or 8 or 128) == 0) return
        // Use the native clock-style stamp as well as our monotonic sequence, so
        // this independent notifier does not restart at another notifier's 1/2/3.
        val previous = maxOf(stamp, native.force.getLong(model), System.currentTimeMillis(), 0L)
        if (previous == Long.MAX_VALUE) { count("budget_skip"); return }
        native.force.setLong(model, previous + 1)
        if (!allowed(key.account)) return
        stamp = previous + 1
        native.publish.invoke(repository, model, native.update.get(null))
        count("published")
    }

    private fun count(stage: String) { runCatching { hit("fake_like_ui_$stage") } }
    private fun fail(stage: String, error: Throwable) {
        count("error")
        runCatching { report("moments_fake_like.ui_$stage", IllegalStateException(error.javaClass.name)) }
    }

    private class Native(loader: ClassLoader) {
        private val base = loader.loadClass("mr0.k")
        private val companionType = loader.loadClass("mr0.i")
        private val warehouse = loader.loadClass("lp4.h")
        private val storage = loader.loadClass("lp4.g")
        private val event = loader.loadClass("hl5.b")
        val model = loader.loadClass("jp4.p")
        val record = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
        private val columns = loader.loadClass("tm.ua")
        private val companion = base.getDeclaredField("h").apply { check(type == companionType && Modifier.isStatic(modifiers)) }
        private val getWarehouse = companionType.getDeclaredMethod("a", Class::class.java).apply {
            check(returnType.name == "androidx.lifecycle.c1" && !Modifier.isStatic(modifiers))
        }
        private val getStorage = base.getDeclaredMethod("S7", Class::class.java).apply {
            check(returnType.name == "com.tencent.mm.sdk.storage.mvvm.MvvmStorage" && !Modifier.isStatic(modifiers))
        }
        val find = storage.getDeclaredMethod("b8", Long::class.javaPrimitiveType).apply { check(returnType == model && !Modifier.isStatic(modifiers)) }
        val publish = storage.getDeclaredMethod("j8", model, event).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
        val update = event.getDeclaredField("d").apply { check(type == event && Modifier.isStatic(modifiers)) }
        val force = model.getDeclaredField("e2").apply { check(type == Long::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
        val id = model.getMethod("y0").apply { check(returnType == Long::class.javaPrimitiveType) }
        val owner = model.getMethod("getUserName").apply { check(returnType == String::class.java) }
        val ad = model.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val info = model.getDeclaredMethod("X0").apply { check(returnType == record) }
        val post = columns.getDeclaredField("field_snsId").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
        val user = columns.getDeclaredField("field_userName").apply { check(type == String::class.java); isAccessible = true }
        val local = columns.getDeclaredField("field_localFlag").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val source = columns.getDeclaredField("field_sourceType").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val recordAd = record.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        fun repository(): Any {
            val owner = getWarehouse.invoke(checkNotNull(companion.get(null)), warehouse)
            check(warehouse.isInstance(owner))
            return checkNotNull(getStorage.invoke(owner, storage)).also { check(storage.isInstance(it)) }
        }
    }
}
