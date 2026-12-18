package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Official 8.0.80/3220 voice-item bind -> native sq.c conversion gate, not a fake UI click.
 * The native gate keeps voice-download/revoke/rights/network checks and owns completion/rendering.
 * This can request WeChat's network transcription service after the user explicitly enables it.
 * No playback, forwarding, speech recognition implementation, database scan or manual-action hook.
 */
internal class AutoVoiceTextRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val generation = AtomicLong()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val main = Handler(Looper.getMainLooper())
    // Main-thread maps: no strong View/Activity/message references in weak-key values.
    private val bound = WeakHashMap<View, Binding>()
    private val attempted = LinkedHashMap<Key, Long>(16, .75f, true)
    private data class Key(val account: String, val talker: String, val id: Long)
    private class Binding(holder: Any, page: Any, message: Any, wrapper: Any, val key: Key, val generation: Long) {
        val holder = WeakReference(holder)
        val page = WeakReference(page)
        val message = WeakReference(message)
        val wrapper = WeakReference(wrapper)
    }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) generation.incrementAndGet()
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val msg = loader.loadClass("com.tencent.mm.storage.f9")
            val base = loader.loadClass("lm.d8")
            val holderClass = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
            val pageClass = loader.loadClass("wk5.d")
            val wrapper = loader.loadClass("qm5.d")
            val dataClass = loader.loadClass("xn5.a")
            val transformInterface = loader.loadClass("qk5.n2")
            val transformClass = loader.loadClass("com.tencent.mm.ui.chatting.component.gp")
            val manager = loader.loadClass("com.tencent.mm.ui.chatting.manager.c")
            val pageManager = pageClass.getDeclaredField("c").apply { check(type == manager); isAccessible = true }
            val getComponent = manager.getDeclaredMethod("a", Class::class.java).apply {
                check(returnType.name == "ho.e" && !Modifier.isStatic(modifiers)); isAccessible = true
            }
            val getActivity = pageClass.getDeclaredMethod("g").apply { check(returnType == Activity::class.java) }
            val pageTalker = pageClass.getDeclaredMethod("x").apply { check(returnType == String::class.java) }
            val convertView = holderClass.getDeclaredField("convertView").apply { isAccessible = true }
            val position = holderClass.getDeclaredMethod("getAdapterPosition").apply { check(returnType == Int::class.javaPrimitiveType) }
            val data = wrapper.getDeclaredField("d").apply { check(type == dataClass); isAccessible = true }
            val message = dataClass.getDeclaredField("b").apply { check(type == msg); isAccessible = true }
            val id = base.getDeclaredMethod("getMsgId").apply { check(returnType == Long::class.javaPrimitiveType) }
            val talker = base.getDeclaredMethod("O0").apply { check(returnType == String::class.java) }
            val type = base.getDeclaredMethod("getType").apply { check(returnType == Int::class.javaPrimitiveType) }
            val showing = msg.getDeclaredMethod("a2").boolInstance()
            val revoked = msg.getDeclaredMethod("U2").boolInstance()
            val queued = transformClass.getDeclaredMethod("y0", Long::class.javaPrimitiveType).boolInstance()
            val voice = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.sq")
            val ready = voice.getDeclaredMethod("p", msg).apply { check(returnType == Boolean::class.javaPrimitiveType && Modifier.isStatic(modifiers)) }
            val request = voice.getDeclaredMethod("c", Int::class.javaPrimitiveType, pageClass, msg, transformInterface,
                Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply {
                check(returnType == Boolean::class.javaPrimitiveType && Modifier.isStatic(modifiers))
            }
            val account = loader.loadClass("w41.z1").getDeclaredMethod("u").apply {
                check(returnType == String::class.java && Modifier.isStatic(modifiers))
            }
            for (owner in listOf("com.tencent.mm.ui.chatting.viewitems.gq", "com.tencent.mm.ui.chatting.viewitems.nq")) {
                val bind = loader.loadClass(owner).getDeclaredMethod("n", holderClass, pageClass, wrapper, String::class.java)
                check(bind.returnType == Void.TYPE && !Modifier.isStatic(bind.modifiers))
                handles += api.hook(bind).setId("blackearstud.voice.auto_text.${owner.substringAfterLast('.')}").intercept { chain ->
                    // Never swallow/repeat native binding failures.
                    val result = chain.proceed()
                    if (!enabled() || Looper.myLooper() != Looper.getMainLooper()) return@intercept result
                    try {
                        val h = chain.args.getOrNull(0)?.takeIf(holderClass::isInstance) ?: return@intercept result
                        val page = chain.args.getOrNull(1)?.takeIf(pageClass::isInstance) ?: return@intercept result
                        val row = convertView.get(h) as? View ?: return@intercept result
                        // Invalidate any previous scheduled request for this recycled row, even for a non-voice replacement.
                        bound.remove(row)
                        val w = chain.args.getOrNull(2)?.takeIf(wrapper::isInstance) ?: return@intercept result
                        val m = data.get(w)?.let(message::get)?.takeIf(msg::isInstance) ?: return@intercept result
                        if (type.invoke(m) != 34 || showing.invoke(m) == true || revoked.invoke(m) == true) return@intercept result
                        val local = id.invoke(m) as Long
                        val room = talker.invoke(m) as? String ?: return@intercept result
                        val self = account.invoke(null) as? String ?: return@intercept result
                        if (local <= 0 || self.isBlank() || room.isBlank() || pageTalker.invoke(page) != room) return@intercept result
                        val activity = getActivity.invoke(page) as? Activity ?: return@intercept result
                        // Binding can precede attachment, visibility and window focus.
                        // Do not discard that row before the one deferred foreground check.
                        if (activity.isFinishing || activity.isDestroyed) return@intercept result
                        val key = Key(self, room, local)
                        val now = System.currentTimeMillis()
                        attempted.entries.removeIf { now - it.value !in 0..TTL }
                        if (key in attempted || bound.size >= MAX_ATTEMPTS) return@intercept result
                        val token = Binding(h, page, m, w, key, generation.get())
                        bound[row] = token
                        val weakRow = WeakReference(row)
                        // One deferred check lets native bind finish; no loops, service retry or polling.
                        main.postDelayed({
                            val live = weakRow.get()
                            if (live != null && bound[live] === token) {
                                bound.remove(live)
                                try {
                                    val currentHolder = token.holder.get()
                                    val currentPage = token.page.get()
                                    val currentMessage = token.message.get()
                                    val currentWrapper = token.wrapper.get()
                                    if (currentHolder != null && currentPage != null && currentMessage != null && currentWrapper != null && enabled() &&
                                        data.get(currentWrapper)?.let(message::get) === currentMessage &&
                                        token.generation == generation.get() && convertView.get(currentHolder) === live &&
                                        account.invoke(null) == key.account && pageTalker.invoke(currentPage) == key.talker &&
                                        id.invoke(currentMessage) == key.id && talker.invoke(currentMessage) == key.talker &&
                                        type.invoke(currentMessage) == 34 && showing.invoke(currentMessage) == false && revoked.invoke(currentMessage) == false) {
                                        val ownerActivity = getActivity.invoke(currentPage) as? Activity
                                        val at = position.invoke(currentHolder) as Int
                                        val component = pageManager.get(currentPage)?.let { getComponent.invoke(it, transformInterface) }
                                        if (ownerActivity != null && foreground(ownerActivity, live) && at >= 0 &&
                                            component != null && transformClass.isInstance(component) &&
                                            queued.invoke(component, key.id) == false && ready.invoke(null, currentMessage) == true) {
                                            val now = System.currentTimeMillis()
                                            attempted.entries.removeIf { now - it.value !in 0..TTL }
                                            if (key !in attempted) {
                                                // Reserve before invoking: success/failure/unknown native result cannot cause an automatic replay.
                                                attempted[key] = now
                                                while (attempted.size > MAX_ATTEMPTS) attempted.remove(attempted.keys.first())
                                                // Exact producer: bq.onClick uses h0.getAdapterPosition(), true, source 2 for ordinary voice.
                                                // sq.c then owns download/rights checks, cached result and native async UI refresh.
                                                request.invoke(null, at, currentPage, currentMessage, component, true, 2)
                                                safeReport("auto_voice_text.native_gate_requested", null)
                                            }
                                        }
                                    }
                                } catch (error: Throwable) { failed("request", error) }
                            }
                        }, 180L)
                    } catch (error: Throwable) { failed("bind", error) }
                    result
                }
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            safeReport("auto_voice_text.installed.voice_bind_and_native_gate", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
    }

    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun foreground(activity: Activity, row: View) = !activity.isFinishing && !activity.isDestroyed &&
        activity.hasWindowFocus() && row.isAttachedToWindow && row.isShown
    private fun Method.boolInstance() = apply { check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
    private fun failed(stage: String, error: Throwable) {
        val cause = if (error is InvocationTargetException) error.targetException ?: error else error
        if (warned.add(stage)) safeReport("auto_voice_text.$stage.failed", IllegalStateException(cause.javaClass.name))
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }
    companion object {
        private const val KEY = "auto_voice_text_enabled"
        private const val MAX_ATTEMPTS = 128
        private const val TTL = 24 * 60 * 60 * 1000L
    }
}
