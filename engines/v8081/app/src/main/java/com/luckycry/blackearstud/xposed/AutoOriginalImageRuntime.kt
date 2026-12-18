package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Native original-photo action only in a user-opened, resumed chat gallery. No background scan. */
internal class AutoOriginalImageRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val states = WeakHashMap<Activity, State>() // only touched on main; values do not capture owners
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private var installed = false
    private class State(val account: String) {
        var active = true
        var pending: Runnable? = null
        val attempted = HashSet<Identity>()
    }
    private data class Identity(val account: String, val talker: String, val localId: Long)
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val gallery = loader.loadClass("com.tencent.mm.ui.chatting.gallery.ImageGalleryUI")
        check(Activity::class.java.isAssignableFrom(gallery))
        val adapter = loader.loadClass("com.tencent.mm.ui.chatting.gallery.u1")
        val message = loader.loadClass("com.tencent.mm.storage.i9")
        val base = loader.loadClass("tm.d8")
        val getAdapter = gallery.getDeclaredField("g").apply { check(type == adapter); isAccessible = true }
        // G8 finds cnb (0x7f0a17ec) in N1 and stores O1. aa only shows it after native eligibility checks.
        val original = gallery.getDeclaredField("Q1").apply { check(type == Button::class.java); isAccessible = true }
        val current = adapter.getDeclaredMethod("v").apply { check(returnType == message); isAccessible = true }
        val type = base.getDeclaredMethod("getType").apply { check(returnType == Int::class.javaPrimitiveType) }
        val localId = base.getDeclaredMethod("getMsgId").apply { check(returnType == Long::class.javaPrimitiveType) }
        val talker = base.getDeclaredMethod("N0").apply { check(returnType == String::class.java) }
        val account = loader.loadClass("o61.z1").getDeclaredMethod("u").apply {
            check(returnType == String::class.java && Modifier.isStatic(modifiers)); isAccessible = true
        }
        val click = gallery.getDeclaredMethod("onClick", View::class.java).voidInstance()
        fun identity(activity: Activity): Identity? {
            val value = current.invoke(getAdapter.get(activity) ?: return null) ?: return null
            if (!message.isInstance(value) || type.invoke(value) != 3) return null // no videos, GIFs, files or Moments
            val id = localId.invoke(value) as Long
            val room = talker.invoke(value) as? String ?: return null
            val self = account.invoke(null) as? String ?: return null
            if (id <= 0L || room.isBlank() || self.isBlank() || room.length > 512 || self.length > 512) return null
            return Identity(self, room, id)
        }
        fun candidate(activity: Activity, state: State): Pair<Button, Identity>? {
            if (!state.active || !enabled() || activity.isFinishing || activity.isDestroyed ||
                !activity.hasWindowFocus() || activity.javaClass != gallery) return null
            val identity = identity(activity) ?: return null
            if (identity.account != state.account || identity in state.attempted || state.attempted.size >= 128) return null
            val button = original.get(activity) as? Button ?: return null
            if (button.id != ORIGINAL_ID || activity.findViewById<View>(ORIGINAL_ID) !== button ||
                !button.isAttachedToWindow || !button.isShown || !button.isEnabled ||
                !button.hasOnClickListeners() || button.width <= 0 || button.height <= 0 || button.alpha <= 0f) return null
            return button to identity
        }
        fun schedule(activity: Activity) {
            if (Looper.myLooper() != Looper.getMainLooper()) return
            val state = states[activity] ?: return
            if (!enabled()) { state.pending?.let(main::removeCallbacks); state.pending = null; return }
            if (state.pending != null) return
            val initial = candidate(activity, state) ?: return
            val owner = WeakReference(activity)
            val action = WeakReference(initial.first)
            val expected = initial.second
            val task = object : Runnable {
                override fun run() {
                    if (state.pending !== this) return
                    state.pending = null
                    val activity = owner.get() ?: return
                    if (states[activity] !== state) return
                    try {
                        val now = candidate(activity, state) ?: return
                        if (now.second != expected || now.first !== action.get()) return
                        // Mark before native dispatch; even a throwing/unknown native request is never replayed.
                        state.attempted.add(expected)
                        // This native button branch retains original availability/dialog/flow controls.
                        // It calls u1.b0(current page,true); no synthetic success, network queue or bypass.
                        click.invoke(activity, now.first)
                    } catch (error: Throwable) { failed("native_action_no_retry", error) }
                }
            }
            state.pending = task
            main.post(task)
        }
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val resume = gallery.getDeclaredMethod("onResume").voidInstance()
            handles += api.hook(resume).setId("blackearstud.chat.original.resume").intercept { chain ->
                val result = chain.proceed()
                val activity = chain.thisObject as? Activity
                if (activity != null && activity.javaClass == gallery && Looper.myLooper() == Looper.getMainLooper()) {
                    try {
                        val self = account.invoke(null) as? String ?: ""
                        val old = states[activity]
                        val state = if (old == null || old.account != self) {
                            old?.pending?.let(main::removeCallbacks)
                            State(self).also { states[activity] = it }
                        } else old.apply { active = true }
                        if (state.account.isNotBlank()) schedule(activity)
                    } catch (error: Throwable) { failed("resume", error) }
                }
                result
            }
            handles += api.hook(gallery.getDeclaredMethod("xa").voidInstance())
                .setId("blackearstud.chat.original.downloadable").intercept { chain ->
                    val result = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    if (activity != null) try { schedule(activity) } catch (error: Throwable) { failed("available", error) }
                    result
                }
            for (name in listOf("onPause", "onDestroy")) {
                handles += api.hook(gallery.getDeclaredMethod(name).voidInstance())
                    .setId("blackearstud.chat.original.$name").intercept { chain ->
                        val activity = chain.thisObject as? Activity
                        if (activity != null && Looper.myLooper() == Looper.getMainLooper()) {
                            states[activity]?.let { state ->
                                state.active = false; state.pending?.let(main::removeCallbacks); state.pending = null
                            }
                            if (name == "onDestroy") states.remove(activity)
                        }
                        chain.proceed()
                    }
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            throw error
        }
        installed = true
        runCatching { report("auto_original.installed.native_visible_photo_action_only", null) }
    }
    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun Method.voidInstance() = apply {
        check(returnType == Void.TYPE && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers)); isAccessible = true
    }
    private fun failed(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching { report("auto_original.$stage type=${error.javaClass.name}", null) }
    }
    companion object {
        private const val KEY = "auto_original_image_enabled"
        private const val ORIGINAL_ID = 0x7f0a17ec
    }
}
