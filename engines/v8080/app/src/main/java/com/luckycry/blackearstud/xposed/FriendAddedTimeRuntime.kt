package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.core.FriendAddedTimeRules as Rules
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Current ordinary contact only; displays the independently verified native contact time. */
internal class FriendAddedTimeRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        { task -> Thread(task, "BlackEarStud-contact-date").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private class PageState {
        @Volatile var generation = 0L
        @Volatile var active = false
        var screen = WeakReference<Any>(null)
        var row = WeakReference<Any>(null)
    }
    private data class Target(val account: String, val user: String)
    private data class Pending(val page: WeakReference<Activity>, val state: PageState, val generation: Long, val target: Target)
    private val pages = WeakHashMap<Activity, PageState>() // Values contain no strong Activity/adapter/row reference.
    private val warned = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var installed = false
    private lateinit var native: Native
    private lateinit var source: FriendAddedTimeSource
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == FeatureOptions.KEY_FRIEND_ADDED_TIME) post("settings") {
            if (!enabled()) for (state in pages.values.toList()) { invalidate(state); removeOwned(state) }
        }
    }

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            source = FriendAddedTimeSource(loader)
            for (name in listOf("initView", "onResume")) {
                val target = native.page.getDeclaredMethod(name).apply {
                    check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                }
                handles += api.hook(target).setId("blackearstud.friend_added_time.$name").intercept { chain ->
                    val result = chain.proceed() // Never suppress or replay the original lifecycle method.
                    if (Looper.myLooper() == Looper.getMainLooper()) try {
                        val page = chain.thisObject as? Activity
                        if (page != null && page.javaClass == native.page) bind(page)
                    } catch (error: Throwable) { failed("bind", error) }
                    result
                }
            }
            for (name in listOf("onPause", "onDestroy")) {
                val target = native.page.getDeclaredMethod(name).apply {
                    check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                }
                handles += api.hook(target).setId("blackearstud.friend_added_time.$name").intercept { chain ->
                    try { chain.proceed() } finally {
                        if (Looper.myLooper() == Looper.getMainLooper()) try {
                            val page = chain.thisObject as? Activity
                            if (page != null && page.javaClass == native.page) {
                                val state = if (name == "onDestroy") pages.remove(page) else pages[page]
                                if (state != null) { invalidate(state); removeOwned(state) }
                            }
                        } catch (error: Throwable) { failed("cleanup", error) }
                    }
                }
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            installed = true
            safeReport("friend_added_time.installed", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failed("install", error)
        }
    }

    private fun bind(page: Activity) {
        pages[page]?.let { invalidate(it); removeOwned(it) }
        // No account, contact lookup or date-source read when the independent feature is off.
        if (!enabled() || page.isFinishing || page.isDestroyed) return
        val target = target(page) ?: return
        val screen = native.getScreen.invoke(page)?.takeIf(native.adapter::isInstance) ?: return
        // A foreign row with the same key is not ours to replace or remove.
        if (native.find.invoke(screen, ROW_KEY) != null) return
        val state = pages.getOrPut(page) { PageState() }
        state.active = true
        val row = native.construct.newInstance(page)
        native.setKey.invoke(row, ROW_KEY)
        native.title.invoke(row, "添加好友时间")
        native.summary.invoke(row, UNKNOWN_RECORD)
        native.enabled.invoke(row, false)
        state.screen = WeakReference(screen)
        state.row = WeakReference(row)
        try { native.add.invoke(screen, row, (native.count.invoke(screen) as Int).coerceAtLeast(0)) }
        catch (error: Throwable) { invalidate(state); removeOwned(state); throw error }
        val pending = Pending(WeakReference(page), state, state.generation, target)
        try { worker.execute { try { read(pending) } catch (error: Throwable) { failed("worker", error) } } }
        catch (error: RuntimeException) { failed("queue", error) }
    }

    private fun read(pending: Pending) {
        // The worker carries only exact identity metadata and a weak page reference.
        if (!pending.state.active || pending.state.generation != pending.generation || !enabled() || account() != pending.target.account) return
        val seconds = try { source.read(pending.target.user) } catch (error: Throwable) { failed("read", error); null }
        if (!enabled() || account() != pending.target.account) return
        post("result") {
            val page = pending.page.get() ?: return@post
            val state = pages[page]
            if (state !== pending.state || !state.active || state.generation != pending.generation) return@post
            try {
                if (!enabled() || page.isFinishing || page.isDestroyed || target(page) != pending.target) {
                    invalidate(state); removeOwned(state); return@post
                }
                val screen = state.screen.get()
                val row = state.row.get()
                if (screen == null || row == null || native.getScreen.invoke(page) !== screen || native.find.invoke(screen, ROW_KEY) !== row) {
                    invalidate(state); removeOwned(state); return@post
                }
                val date = Rules.display(seconds)
                native.summary.invoke(row, if (date == Rules.UNKNOWN) UNKNOWN_RECORD else date)
                native.refresh.invoke(screen)
            } catch (error: Throwable) { failed("publish", error); invalidate(state); removeOwned(state) }
        }
    }

    private fun target(page: Activity): Target? {
        if (!enabled()) return null
        val user = page.intent?.getStringExtra("Contact_User")
        if (!Rules.ordinaryUsername(user)) return null
        val account = account() ?: return null
        if (account == user) return null
        val contact = native.contact.get(page)?.takeIf(native.contactType::isInstance) ?: return null
        if (native.username.invoke(contact) != user || native.friend.invoke(contact) != true ||
            native.biz.invoke(contact) == true || native.specialBiz.invoke(contact) == true) return null
        return Target(account, checkNotNull(user))
    }

    private fun invalidate(state: PageState) { state.active = false; state.generation++ }
    private fun removeOwned(state: PageState) {
        val screen = state.screen.get()
        val row = state.row.get()
        state.screen.clear(); state.row.clear()
        if (screen != null && row != null) try {
            if (native.find.invoke(screen, ROW_KEY) === row) native.remove.invoke(screen, row)
        } catch (error: Throwable) { failed("remove", error) }
    }
    private fun post(stage: String, action: () -> Unit) {
        try {
            main.post { try { action() } catch (error: Throwable) { failed(stage, error) } }
            // A rejected post is not retried; a later independent resume can bind anew.
        } catch (error: Throwable) { failed("${stage}_post", error) }
    }
    private fun account(): String? = runCatching { native.self.invoke(null) as? String }.getOrNull()
        ?.takeIf { it.isNotBlank() && it.length <= 512 }
    private fun enabled() = runCatching { prefs?.getBoolean(FeatureOptions.KEY_FRIEND_ADDED_TIME, false) == true }.getOrDefault(false)
    private fun failed(stage: String, error: Throwable) {
        if (!warned.add(stage)) return
        val cause = if (error is InvocationTargetException) error.targetException ?: error else error
        safeReport("friend_added_time.$stage.failed", IllegalStateException(cause.javaClass.name))
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }

    private class Native(loader: ClassLoader) {
        val page = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI").apply { check(Activity::class.java.isAssignableFrom(this)) }
        val contactType = loader.loadClass("com.tencent.mm.storage.z3")
        val contact = page.getDeclaredField("n").apply { check(type == contactType); isAccessible = true }
        private val contactBase = loader.loadClass("com.tencent.mm.contact.s")
        val username = loader.loadClass("lm.f2").getDeclaredMethod("a1").apply { check(returnType == String::class.java) }
        val friend = contactBase.getDeclaredMethod("r2").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val biz = contactBase.getDeclaredMethod("k2").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val specialBiz = contactBase.getDeclaredMethod("l2").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply { check(returnType == String::class.java && Modifier.isStatic(modifiers)) }
        private val screenType = loader.loadClass("com.tencent.mm.ui.base.preference.q")
        val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0").apply { check(screenType.isAssignableFrom(this)) }
        val getScreen = page.getMethod("getPreferenceScreen").apply { check(returnType == screenType) }
        private val preference = loader.loadClass("com.tencent.mm.ui.base.preference.Preference")
        val construct = preference.getConstructor(Context::class.java)
        val find = adapter.getDeclaredMethod("h", String::class.java).apply { check(returnType == preference) }
        val add = adapter.getDeclaredMethod("d", preference, Int::class.javaPrimitiveType).apply { check(returnType == Void.TYPE) }
        val count = adapter.getDeclaredMethod("getCount").apply { check(returnType == Int::class.javaPrimitiveType) }
        val refresh = adapter.getDeclaredMethod("notifyDataSetChanged").apply { check(returnType == Void.TYPE) }
        val remove = adapter.getDeclaredMethod("u", preference).apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val setKey = preference.getDeclaredMethod("H", String::class.java).apply { check(returnType == Void.TYPE) }
        val title = preference.getDeclaredMethod("R", CharSequence::class.java).apply { check(returnType == Void.TYPE) }
        val summary = preference.getDeclaredMethod("N", CharSequence::class.java).apply { check(returnType == Void.TYPE) }
        val enabled = preference.getDeclaredMethod("B", Boolean::class.javaPrimitiveType).apply { check(returnType == Void.TYPE) }
    }
    companion object {
        private const val ROW_KEY = "blackearstud.profile.friend_added_time.v1"
        private const val UNKNOWN_RECORD = "未知"
    }
}
