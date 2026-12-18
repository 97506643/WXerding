package com.luckycry.blackearstud.xposed

import android.os.Handler
import android.os.Looper
import java.lang.reflect.Modifier
import java.util.LinkedHashMap

/**
 * Bounded, display-only Improve timeline invalidation for official 8.0.80/3220.
 * No refresh request, storage write, persistent state, global adapter rebuild or retry.
 * Call request only after the native write/refresh scope has successfully completed.
 */
internal class MomentsRetentionUiRefresh(
    loader: ClassLoader,
    private val enabled: () -> Boolean,
    private val account: () -> String?,
    private val hit: (String) -> Unit,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Key(val account: String, val post: Long)
    private data class Request(val key: Key, val owner: String)
    private val native = Native(loader)
    private val mainLooper = Looper.getMainLooper()
    private val main = Handler(mainLooper)
    private val lock = Any()
    private val pending = LinkedHashMap<Key, Request>()
    private var scheduled = false
    // Main-thread only. Never copied into a persisted column.
    private var lastStamp = 0L
    private val task = Runnable { drain() }

    init { count("installed") }

    /** Enqueue only identity metadata. No native storage calls happen on this path. */
    fun request(account: String, post: Long, owner: String) {
        if (account.isBlank() || account.length > 512 || owner.isBlank() || owner.length > 512 ||
            account == owner || post == 0L) { count("stale"); return }
        if (!allowed(account)) return
        val key = Key(account, post)
        var postTask = false
        val stage = synchronized(lock) {
            // Never let an old account fill the new account's bounded queue.
            pending.entries.removeIf { it.key.account != account }
            when {
                pending.containsKey(key) -> { pending[key] = Request(key, owner); "coalesced" }
                pending.size >= MAX_PENDING -> "budget_skip"
                else -> {
                    pending[key] = Request(key, owner)
                    if (!scheduled) { scheduled = true; postTask = true }
                    "queued"
                }
            }
        }
        count(stage)
        if (postTask) post()
    }

    private fun allowed(expected: String): Boolean = try {
        when {
            !enabled() -> { count("off"); false }
            account() != expected -> { count("stale"); false }
            else -> true
        }
    } catch (error: Throwable) { failure("guard", error); false }

    private fun post() {
        val accepted = try { main.post(task) } catch (error: Throwable) {
            failure("post", error); false
        }
        if (accepted) count("posted") else {
            // A rejected/uncertain post is discarded; a future independent request may enqueue anew.
            synchronized(lock) { pending.clear(); scheduled = false }
            count("post_failed")
        }
    }

    private fun drain() {
        if (Looper.myLooper() !== mainLooper) {
            synchronized(lock) { pending.clear(); scheduled = false }
            failure("thread", IllegalStateException("NotMainLooper"))
            return
        }
        val batch = synchronized(lock) {
            val result = ArrayList<Request>(BATCH_SIZE)
            val iterator = pending.entries.iterator()
            while (iterator.hasNext() && result.size < BATCH_SIZE) {
                result.add(iterator.next().value); iterator.remove()
            }
            result
        }
        try {
            for (request in batch) {
                if (!allowed(request.key.account)) continue
                try { publish(request) } catch (error: Throwable) { failure("publish", error) }
                // Never retry: a native notifier can throw after it has already queued its event.
            }
        } finally {
            val again = synchronized(lock) {
                if (pending.isEmpty()) { scheduled = false; false } else true
            }
            if (again) post()
        }
    }

    private fun publish(request: Request) {
        val key = request.key
        // Resolve the current account's warehouse every time; retain no VM/repository reference.
        val repository = native.repository()
        if (!allowed(key.account)) return
        val fresh = native.find.invoke(repository, key.post)
        if (fresh == null) { count("missing"); return }
        if (!native.model.isInstance(fresh) || native.modelId.invoke(fresh) != key.post ||
            native.modelOwner.invoke(fresh) != request.owner || native.modelAd.invoke(fresh) == true) {
            count("stale"); return
        }
        val info = native.info.invoke(fresh)
        if (info == null || !native.record.isInstance(info) || native.recordId.getLong(info) != key.post ||
            native.recordOwner.get(info) != request.owner || native.recordAd.invoke(info) == true ||
            native.local.getInt(info) !in ORDINARY_LOCAL || native.source.getInt(info) and VISIBLE_SOURCES == 0) {
            count("stale"); return
        }
        val originalStamp = native.force.getLong(fresh)
        val previous = maxOf(originalStamp, lastStamp, 0L)
        if (previous == Long.MAX_VALUE) { count("budget_skip"); return }
        val stamp = previous + 1
        // d2 is a native presentation-only force-diff field on this newly queried model.
        native.force.setLong(fresh, stamp)
        if (!allowed(key.account)) return
        lastStamp = stamp
        native.publish.invoke(repository, fresh, native.update.get(null))
        count("published")
    }

    private fun count(stage: String) { runCatching { hit("ui_refresh_$stage") } }
    private fun failure(stage: String, error: Throwable) {
        count("error")
        // Identity, SQL, paths, native messages and content never enter diagnostics.
        runCatching { report("moments_retention.ui_refresh_$stage", IllegalStateException(error.javaClass.name)) }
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
        private val companion = base.getDeclaredField("h").apply {
            check(type == companionType && Modifier.isStatic(modifiers))
        }
        private val getWarehouse = companionType.getDeclaredMethod("a", Class::class.java).apply {
            check(returnType.name == "androidx.lifecycle.c1" && !Modifier.isStatic(modifiers))
        }
        private val getStorage = base.getDeclaredMethod("S7", Class::class.java).apply {
            check(returnType.name == "com.tencent.mm.sdk.storage.mvvm.MvvmStorage" && !Modifier.isStatic(modifiers))
        }
        val find = storage.getDeclaredMethod("b8", Long::class.javaPrimitiveType).apply {
            check(returnType == model && !Modifier.isStatic(modifiers))
        }
        val publish = storage.getDeclaredMethod("j8", model, event).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
        }
        val update = event.getDeclaredField("d").apply { check(type == event && Modifier.isStatic(modifiers)) }
        val force = model.getDeclaredField("e2").apply { check(type == Long::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
        val modelId = model.getMethod("y0").apply { check(returnType == Long::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
        val modelOwner = model.getMethod("getUserName").apply { check(returnType == String::class.java && !Modifier.isStatic(modifiers)) }
        val modelAd = model.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
        val info = model.getDeclaredMethod("X0").apply { check(returnType == record && !Modifier.isStatic(modifiers)) }
        val recordId = columns.getDeclaredField("field_snsId").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
        val recordOwner = columns.getDeclaredField("field_userName").apply { check(type == String::class.java); isAccessible = true }
        val local = columns.getDeclaredField("field_localFlag").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val source = columns.getDeclaredField("field_sourceType").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val recordAd = record.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }

        fun repository(): Any {
            val owner = getWarehouse.invoke(checkNotNull(companion.get(null)), warehouse)
            check(warehouse.isInstance(owner))
            return checkNotNull(getStorage.invoke(owner, storage)).also { check(storage.isInstance(it)) }
        }
    }

    companion object {
        private const val BATCH_SIZE = 16
        private const val MAX_PENDING = 512
        private const val VISIBLE_SOURCES = 2 or 4 or 8 or 128
        private val ORDINARY_LOCAL = setOf(0, 2)
    }
}
