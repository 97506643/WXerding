package com.luckycry.blackearstud.xposed

import android.content.res.ColorStateList
import android.graphics.NinePatch
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Only ordinary type1 text rows. Never edits text, foreground, listeners or native records. */
internal class WechatThemeChatRuntime(
    private val api: XposedInterface,
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val rows = WeakHashMap<View, Binding>() // values never strongly reference a View or message
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private val signals = ConcurrentHashMap.newKeySet<String>()
    private lateinit var native: Native
    private var installed = false
    private data class Identity(val account: String, val id: Long, val talker: String, val direction: Int)
    private class Binding(val identity: Identity, message: Any) {
        val message = WeakReference(message)
        var originalBackground = WeakReference<Drawable>(null)
        var originalBackgroundState: Drawable.ConstantState? = null
        var appliedBackground = WeakReference<Drawable>(null)
        var originalColors: ColorStateList? = null
        var wrappedColors: ColorStateList? = null
        var appliedColors: ColorStateList? = null
        var appliedColor: Int? = null
        var pendingRetryScheduled = false
    }
    /** Keeps a non-recreatable native background restorable without retaining the View. */
    private class ThemedBubbleDrawable(
        resources: android.content.res.Resources, bitmap: android.graphics.Bitmap, chunk: ByteArray,
        padding: Rect, name: String, val originalForRestore: Drawable?
    ) : NinePatchDrawable(resources, bitmap, chunk, padding, name)

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            for ((owner, direction) in listOf("ce" to 0, "ne" to 1)) {
                val type = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.$owner")
                val target = type.getDeclaredMethod("n", native.holderBase, loader.loadClass("wk5.d"), native.wrapper, String::class.java)
                check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers))
                handles += api.hook(target).setId("blackearstud.wechat_theme.text.$owner").intercept { chain ->
                    if (Looper.myLooper() !== Looper.getMainLooper()) {
                        signal("binder_off_main_$owner")
                        return@intercept chain.proceed()
                    }
                    signal("binder_hit_$owner")
                    val before = try { label(chain.args.getOrNull(0)) } catch (error: Throwable) { failed("label", error); null }
                    if (before != null) safe("restore_before") { restore(before) }
                    val result = chain.proceed() // preserve result/exception; never replay native rendering
                    safe("bind") {
                        val holder = chain.args.getOrNull(0)
                        val label = label(holder) ?: run { signal("holder_label_missing_$owner"); return@safe }
                        if (before !== label) restore(label)
                        val wrapper = chain.args.getOrNull(2)?.takeIf(native.wrapper::isInstance)
                            ?: run { signal("wrapper_missing_$owner"); return@safe }
                        val data = native.data.get(wrapper) ?: run { signal("payload_missing_$owner"); return@safe }
                        val message = native.message.get(data) ?: run { signal("message_missing_$owner"); return@safe }
                        val identity = identity(message) ?: run { signal("identity_rejected_$owner"); return@safe }
                        if (identity.direction != direction) { signal("direction_mismatch_$owner"); return@safe }
                        if (account() != identity.account) { signal("account_mismatch"); return@safe }
                        val binding = Binding(identity, message)
                        rows[label] = binding
                        val snapshot = theme() ?: run { signal("theme_snapshot_missing"); signal("binding_waiting_for_theme"); return@safe }
                        apply(label, binding, snapshot)
                    }
                    result
                }
            }
            installed = true
            signal("hook_installed_ce")
            signal("hook_installed_ne")
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failed("install", error)
        }
    }

    /** Import/disable callback. Uses only predecoded snapshot; performs no file or DB access. */
    fun refreshVisible() {
        try { main.post {
            safe("refresh") {
                val snapshot = theme()
                for ((label, binding) in rows.entries.toList()) {
                    restore(label)
                    if (!label.isAttachedToWindow) continue
                    val message = binding.message.get() ?: continue
                    if (identity(message) != binding.identity) continue
                    rows[label] = binding
                    if (snapshot == null) { signal("binding_waiting_for_theme"); continue }
                    apply(label, binding, snapshot)
                }
            }
        } } catch (error: Throwable) { failed("post", error) }
    }

    private fun label(holder: Any?): View? = if (holder != null && native.holder.isInstance(holder))
        native.label.get(holder) as? View else null

    private fun identity(message: Any): Identity? {
        if (!native.record.isInstance(message) || native.type.invoke(message) != 1) return null
        val account = account() ?: return null
        val id = native.id.invoke(message) as? Long ?: return null
        val talker = native.talker.invoke(message) as? String ?: return null
        val direction = native.direction.invoke(message) as? Int ?: return null
        if (id <= 0L || talker.isBlank() || talker.length > 512 || direction !in 0..1) return null
        return Identity(account, id, talker, direction)
    }

    private fun currentIdentity(view: View): Identity? {
        val tag = view.tag?.takeIf(native.tag::isInstance) ?: return null
        val message = native.tagMessage.invoke(tag) ?: return null
        return identity(message)
    }

    private fun account(): String? = (native.self.invoke(null) as? String)?.takeIf { it.isNotBlank() && it.length <= 512 }

    private fun apply(view: View, binding: Binding, snapshot: WechatThemeSnapshot) {
        if (binding.message.get()?.let(::identity) != binding.identity || account() != binding.identity.account) {
            signal("apply_message_identity_mismatch")
            return
        }
        // Some host builds attach the ws tag after the item binder returns.  A
        // missing/unrelated tag at this exact point is therefore a pending
        // verification, not a reason to keep the native green bubble forever.
        // If a recognized tag is already present, however, it must match the
        // bound message or the recycled row is rejected fail-closed.
        val tag = view.tag
        val taggedIdentity = if (tag != null && native.tag.isInstance(tag)) currentIdentity(view) else null
        if (taggedIdentity != null && taggedIdentity != binding.identity) {
            signal("apply_view_tag_mismatch"); return
        }
        val tagPending = taggedIdentity == null
        if (tagPending) signal("apply_view_tag_pending")
        val night = (view.resources.configuration.uiMode and 0x30) == 0x20
        val side = if (binding.identity.direction == 0) "left" else "right"
        val bitmap = if (binding.identity.direction == 0) {
            if (night) snapshot.leftBubbleDark ?: snapshot.leftBubble else snapshot.leftBubble
        } else {
            if (night) snapshot.rightBubbleDark ?: snapshot.rightBubble else snapshot.rightBubble
        }
        val chunk = if (binding.identity.direction == 0) {
            if (night) snapshot.leftBubbleChunkDark ?: snapshot.leftBubbleChunk else snapshot.leftBubbleChunk
        } else {
            if (night) snapshot.rightBubbleChunkDark ?: snapshot.rightBubbleChunk else snapshot.rightBubbleChunk
        }
        if (bitmap == null || chunk == null || bitmap.isRecycled || !NinePatch.isNinePatchChunk(chunk)) {
            signal("bubble_asset_unavailable_$side")
        } else {
            val alreadyApplied = binding.appliedBackground.get()?.let { view.background === it } == true
            if (!alreadyApplied) {
                val original = view.background
                val state = original?.constantState
                // Non-recreatable native backgrounds are retained by the applied
                // drawable itself, so they remain safely restorable without
                // weakening row identity or losing them to GC.
                if (original != null && state == null) signal("bubble_native_background_unsupported_$side")
                val density = view.resources.displayMetrics.density
                val horizontal = snapshot.bubbleHorizontalDp?.let { (it * density + .5f).toInt() }
                val vertical = snapshot.bubbleVerticalDp?.let { (it * density + .5f).toInt() }
                val patchPadding = if (horizontal != null && vertical != null) Rect(horizontal, vertical, horizontal, vertical) else Rect()
                original?.callback = null
                val drawable = ThemedBubbleDrawable(view.resources, bitmap, chunk.copyOf(), patchPadding,
                    snapshot.name, original)
                binding.originalBackground = WeakReference(original)
                binding.originalBackgroundState = state
                binding.appliedBackground = WeakReference(drawable)
                view.background = drawable
                signal("bubble_assigned_$side")
            }
        }
        val color = if (binding.identity.direction == 0) {
            if (night) snapshot.clubColors["CHAT_TEXT_COLOR_DARK"] ?: snapshot.leftTextColorDark ?: snapshot.leftTextColor
            else snapshot.clubColors["CHAT_TEXT_COLOR"] ?: snapshot.leftTextColor
        } else {
            if (night) snapshot.clubColors["CHAT_TEXT_RIGHT_COLOR_DARK"] ?: snapshot.rightTextColorDark ?:
                snapshot.clubColors["CHAT_TEXT_RIGHT_COLOR"] ?: snapshot.rightTextColor
            else snapshot.clubColors["CHAT_TEXT_RIGHT_COLOR"] ?: snapshot.rightTextColor
        }
        if (color != null) {
            val wrapped = native.wrapped.invoke(view) as TextView
            val currentColor = native.currentColor.invoke(view)
            // A tag-pending retry must not capture our own themed color as the
            // native color to restore later.
            if (binding.appliedColor == null || currentColor != binding.appliedColor) {
                binding.originalColors = native.colors.get(view) as? ColorStateList
                binding.wrappedColors = wrapped.textColors
            }
            if (currentColor != color) native.setColor.invoke(view, color)
            binding.appliedColors = native.colors.get(view) as? ColorStateList
            binding.appliedColor = color
        }
        if (tagPending) schedulePendingApply(view, binding)
    }

    /** Re-check the row once the host has attached its message tag/layout. */
    private fun schedulePendingApply(view: View, binding: Binding) {
        if (binding.pendingRetryScheduled) return
        binding.pendingRetryScheduled = true
        val weakView = WeakReference(view)
        for ((index, delay) in longArrayOf(0L, 32L, 96L).withIndex()) main.postDelayed({
            val live = weakView.get() ?: return@postDelayed
            if (rows[live] !== binding || !live.isAttachedToWindow) {
                if (index == 2) binding.pendingRetryScheduled = false
                return@postDelayed
            }
            val message = binding.message.get() ?: return@postDelayed
            if (identity(message) != binding.identity || account() != binding.identity.account) {
                if (index == 2) binding.pendingRetryScheduled = false
                return@postDelayed
            }
            val currentTag = live.tag
            val tagged = if (currentTag != null && native.tag.isInstance(currentTag)) currentIdentity(live) else null
            if (tagged != null && tagged != binding.identity) {
                if (index == 2) binding.pendingRetryScheduled = false
                return@postDelayed
            }
            val snapshot = theme() ?: run {
                if (index == 2) binding.pendingRetryScheduled = false
                return@postDelayed
            }
            if (binding.appliedBackground.get() !== live.background) {
                binding.originalBackground = WeakReference(live.background)
                binding.originalBackgroundState = live.background?.constantState
                binding.appliedBackground = WeakReference(null)
            }
            safe("pending_bind") { apply(live, binding, snapshot) }
            if (index == 2) binding.pendingRetryScheduled = false
        }, delay)
    }

    private fun restore(view: View) {
        val binding = rows.remove(view) ?: return
        val applied = binding.appliedBackground.get()
        if (applied != null && view.background === applied) {
            val fallback = (applied as? ThemedBubbleDrawable)?.originalForRestore
            view.background = binding.originalBackground.get() ?: fallback ?: binding.originalBackgroundState?.newDrawable(view.resources)
        }
        if (binding.appliedColor != null && binding.appliedColors != null && native.colors.get(view) === binding.appliedColors &&
            native.currentColor.invoke(view) == binding.appliedColor) {
            val original = binding.originalColors
            val wrapped = binding.wrappedColors
            if (original != null && wrapped != null) {
                native.colors.set(view, original)
                (native.wrapped.invoke(view) as TextView).setTextColor(wrapped)
                native.refreshColor.invoke(view)
            }
        }
        binding.originalBackground.clear(); binding.originalBackgroundState = null; binding.appliedBackground.clear()
        binding.originalColors = null; binding.wrappedColors = null; binding.appliedColors = null; binding.appliedColor = null
    }

    private inline fun safe(stage: String, block: () -> Unit) { try { block() } catch (error: Throwable) { failed(stage, error) } }
    private fun signal(stage: String) {
        if (signals.add(stage)) runCatching { report("wechat_theme.chat.$stage", null) }
    }
    private fun failed(stage: String, error: Throwable) {
        if (warnings.add(stage)) runCatching { report("wechat_theme.chat.$stage", IllegalStateException(error.javaClass.name)) }
    }

    private class Native(loader: ClassLoader) {
        val holderBase = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
        val holder = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.be")
        private val neat = loader.loadClass("com.tencent.neattextview.textview.view.NeatTextView")
        val label = holder.getDeclaredField("b").apply { check(type.name == "com.tencent.mm.ui.widget.MMNeat7extView") }
        val wrapper = loader.loadClass("qm5.d")
        private val payload = loader.loadClass("xn5.a")
        val data = wrapper.getDeclaredField("d").apply { check(type == payload) }
        val record = loader.loadClass("com.tencent.mm.storage.f9")
        val tag = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.ws")
        val tagMessage = tag.getDeclaredMethod("c").apply { check(returnType == record) }
        val message = payload.getDeclaredField("b").apply { check(type == record) }
        val type = record.getMethod("getType").apply { check(returnType == Int::class.javaPrimitiveType) }
        val id = record.getMethod("getMsgId").apply { check(returnType == Long::class.javaPrimitiveType) }
        val talker = record.getMethod("O0").apply { check(returnType == String::class.java) }
        val direction = record.getMethod("A0").apply { check(returnType == Int::class.javaPrimitiveType) }
        val self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply { check(Modifier.isStatic(modifiers) && returnType == String::class.java) }
        val colors = neat.getDeclaredField("i").apply { check(type == ColorStateList::class.java) }
        val currentColor = neat.getDeclaredMethod("getCurrentTextColor").apply { check(returnType == Int::class.javaPrimitiveType) }
        val setColor = neat.getDeclaredMethod("setTextColor", Int::class.javaPrimitiveType).apply { check(returnType == Void.TYPE) }
        val wrapped = neat.getDeclaredMethod("getWrappedTextView").apply { check(returnType == TextView::class.java) }
        val refreshColor = neat.getDeclaredMethod("m").apply { check(returnType == Void.TYPE) }
    }
}
