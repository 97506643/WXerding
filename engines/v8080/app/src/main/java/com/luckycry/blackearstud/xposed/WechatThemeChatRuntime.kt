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
    }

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
                    if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
                    val before = try { label(chain.args.getOrNull(0)) } catch (error: Throwable) { failed("label", error); null }
                    if (before != null) safe("restore_before") { restore(before) }
                    val result = chain.proceed() // preserve result/exception; never replay native rendering
                    safe("bind") {
                        val label = label(chain.args.getOrNull(0)) ?: return@safe
                        if (before !== label) restore(label)
                        val wrapper = chain.args.getOrNull(2)?.takeIf(native.wrapper::isInstance) ?: return@safe
                        val data = native.data.get(wrapper) ?: return@safe
                        val message = native.message.get(data) ?: return@safe
                        val identity = identity(message)?.takeIf { it.direction == direction } ?: return@safe
                        val snapshot = theme() ?: return@safe
                        if (account() != identity.account) return@safe
                        val binding = Binding(identity, message)
                        rows[label] = binding
                        apply(label, binding, snapshot)
                    }
                    result
                }
            }
            installed = true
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
                    if (snapshot == null || !label.isAttachedToWindow) continue
                    val message = binding.message.get() ?: continue
                    if (identity(message) != binding.identity) continue
                    rows[label] = binding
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
        if (binding.message.get()?.let(::identity) != binding.identity || account() != binding.identity.account ||
            currentIdentity(view) != binding.identity) return
        val bitmap = if (binding.identity.direction == 0) snapshot.leftBubble else snapshot.rightBubble
        val chunk = if (binding.identity.direction == 0) snapshot.leftBubbleChunk else snapshot.rightBubbleChunk
        if (bitmap != null && chunk != null && !bitmap.isRecycled && NinePatch.isNinePatchChunk(chunk)) {
            val original = view.background
            val state = original?.constantState
            // Keep a context-free recreation fallback if the weak original is collected.
            // Unknown non-recreatable drawables stay native rather than risk losing them.
            if (original == null || state != null) {
                val drawable = NinePatchDrawable(view.resources, bitmap, chunk.copyOf(), Rect(), snapshot.name)
                binding.originalBackground = WeakReference(original)
                binding.originalBackgroundState = state
                binding.appliedBackground = WeakReference(drawable)
                val left = view.paddingLeft; val top = view.paddingTop; val right = view.paddingRight; val bottom = view.paddingBottom
                view.background = drawable
                view.setPadding(left, top, right, bottom) // preserve native content metrics, not asset padding
            }
        }
        val color = if (binding.identity.direction == 0) snapshot.leftTextColor else snapshot.rightTextColor
        if (color != null) {
            val wrapped = native.wrapped.invoke(view) as TextView
            binding.originalColors = native.colors.get(view) as? ColorStateList
            binding.wrappedColors = wrapped.textColors
            native.setColor.invoke(view, color)
            binding.appliedColors = native.colors.get(view) as? ColorStateList
            binding.appliedColor = color
        }
    }

    private fun restore(view: View) {
        val binding = rows.remove(view) ?: return
        val applied = binding.appliedBackground.get()
        if (applied != null && view.background === applied) {
            val left = view.paddingLeft; val top = view.paddingTop; val right = view.paddingRight; val bottom = view.paddingBottom
            view.background = binding.originalBackground.get() ?: binding.originalBackgroundState?.newDrawable(view.resources)
            view.setPadding(left, top, right, bottom)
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
