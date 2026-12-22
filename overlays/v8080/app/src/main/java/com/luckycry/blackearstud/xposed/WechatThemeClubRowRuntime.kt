package com.luckycry.blackearstud.xposed

import android.graphics.NinePatch
import android.graphics.Rect
import android.content.res.ColorStateList
import android.graphics.ColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Applies only explicitly typed red-packet/transfer assets after the native row binder. */
internal class WechatThemeClubRowRuntime(
    private val api: XposedInterface,
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit,
    private val wrapperName: String,
    private val payloadName: String,
    private val converterName: String,
    private val firstArgumentName: String,
    private val secondArgumentName: String
) {
    private data class Row(val direction: Int, val messageType: Int)
    private class Changed(
        beforeBackground: Drawable?,
        val beforeBackgroundState: Drawable.ConstantState?,
        beforePadding: IntArray,
        beforeImage: Drawable?,
        val beforeImageState: Drawable.ConstantState?,
        val beforeImageTint: ColorStateList?,
        val beforeImageFilter: ColorFilter?,
        val beforeTextColors: ColorStateList?
    ) {
        val beforeBackground = WeakReference(beforeBackground)
        var appliedBackground = WeakReference<Drawable>(null)
        val beforePadding = beforePadding.copyOf()
        val beforeImage = WeakReference(beforeImage)
        var appliedImage = WeakReference<Drawable>(null)
        var changedImageTint = false
        var changedImageFilter = false
        var appliedTextColors = WeakReference<ColorStateList>(null)
    }

    private val main = Handler(Looper.getMainLooper())
    private val rows = WeakHashMap<ViewGroup, Row>() // values do not retain the keyed row
    private val changed = WeakHashMap<View, Changed>()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private lateinit var native: Native
    private var installed = false
    private var hook: XposedInterface.HookHandle? = null

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        try {
            native = Native(loader, wrapperName, payloadName, converterName, firstArgumentName, secondArgumentName)
            hook = api.hook(native.bind).setId("blackearstud.wechat_theme.club_rows").intercept { chain ->
                if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
                val beforeOuter = native.outer(chain.args.getOrNull(0))
                val beforeHolder = beforeOuter?.let(native::findHolder)
                val beforeRoot = beforeHolder?.let(native::root)
                if (beforeRoot != null) safe("restore_before") { restoreRow(beforeRoot) }

                // Preserve the host binder's result and exception; it always runs exactly once.
                val result = try { chain.proceed() } catch (error: Throwable) {
                    failed("native_bind", error)
                    throw error
                }
                safe("bind") {
                    val outer = native.outer(chain.args.getOrNull(0)) ?: return@safe
                    val holder = native.findHolder(outer) ?: return@safe
                    val root = native.root(holder) ?: return@safe
                    if (beforeRoot != null && beforeRoot !== root) restoreRow(beforeRoot)
                    val active = theme()
                    if (active == null) {
                        restoreRow(root)
                        return@safe
                    }
                    val wrapper = chain.args.getOrNull(1)?.takeIf(native.wrapperClass::isInstance) ?: return@safe
                    val data = native.dataField.get(wrapper) ?: return@safe
                    val message = native.payloadField.get(data) ?: return@safe
                    val row = native.messageAccess.snapshot(message) ?: return@safe
                    if (row.direction !in 0..1 || !root.isAttachedToWindow) return@safe
                    if (row.type !in SUPPORTED_TYPES) return@safe
                    val binding = Row(row.direction, row.type)
                    rows[root] = binding
                    applyRow(root, binding, active)
                }
                result
            }
            installed = true
        } catch (error: Throwable) {
            runCatching { hook?.unhook() }
            hook = null
            failed("install", error)
        }
    }

    fun refreshVisible() {
        main.post {
            safe("refresh") {
                val active = theme()
                for ((root, binding) in rows.entries.toList()) {
                    restoreTargets(root)
                    if (active == null || !root.isAttachedToWindow) {
                        rows.remove(root)
                        continue
                    }
                    native.findHolder(root) ?: continue
                    applyRow(root, binding, active)
                }
            }
        }
    }

    private fun applyRow(root: ViewGroup, row: Row, snapshot: WechatThemeSnapshot) {
        val night = root.resources.configuration.uiMode and 0x30 == 0x20
        if (row.messageType == MESSAGE_VOICE) {
            // Shelby's type-34 branch only changes brp/brl backgrounds. Do not force
            // its 40dp height: the native row owns measurement and layout geometry.
            val side = if (row.direction == 1) "right" else "left"
            val bitmap = if (side == "right") {
                if (night) snapshot.rightBubbleDark ?: snapshot.rightBubble else snapshot.rightBubble
            } else {
                if (night) snapshot.leftBubbleDark ?: snapshot.leftBubble else snapshot.leftBubble
            }
            if (bitmap != null) {
                findById(root, "brp")?.let { apply(it, bitmap, "chat_bubble_$side.9.png") }
                findById(root, "brl")?.let { apply(it, bitmap, "chat_bubble_$side.9.png") }
            }
            return
        }

        // Exact native payment codes only. Type 49 is intentionally skipped because
        // message subtype==6 could not be verified; other type-49 cards stay native.
        if (row.messageType == MESSAGE_RED_PACKET || row.messageType == MESSAGE_TRANSFER) {
            val side = if (row.direction == 1) "right" else "left"
            val asset = "chat_hongbao_$side.9.png"
            findById(root, "bkg")?.let { target ->
                pickAsset(snapshot, asset, night)?.let { apply(target, it, asset) }
            }
            val redIcon = pickAsset(snapshot, "chat_red_small.png", night)
            (findById(root, "a3o") as? ImageView)?.let { if (redIcon != null) applyImage(it, redIcon) }
            val transferIcon = pickAsset(snapshot, "chat_trans_small.png", night)
            (findById(root, "a45") as? ImageView)?.let { if (transferIcon != null) applyImage(it, transferIcon) }
            applyHongbaoText(root, snapshot, night)
        }
    }

    private fun applyHongbaoText(root: ViewGroup, snapshot: WechatThemeSnapshot, night: Boolean) {
        val title = snapshot.clubColors[if (night) "RED_TITLE_COLOR_DARK" else "RED_TITLE_COLOR"]
            ?: if (night) snapshot.clubColors["RED_TITLE_COLOR"] else null
        val detail = snapshot.clubColors[if (night) "RED_DETAIL_COLOR_DARK" else "RED_DETAIL_COLOR"]
            ?: if (night) snapshot.clubColors["RED_DETAIL_COLOR"] else null
        if (title != null) for (name in arrayOf("a3y", "a3m")) {
            (findById(root, name) as? TextView)?.let { applyTextColor(it, title) }
        }
        if (detail != null) for (name in arrayOf("a46", "a44")) {
            (findById(root, name) as? TextView)?.let { applyTextColor(it, detail) }
        }
    }

    private fun change(view: View): Changed = changed[view] ?: Changed(
        beforeBackground = view.background,
        beforeBackgroundState = view.background?.constantState,
        beforePadding = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom),
        beforeImage = (view as? ImageView)?.drawable,
        beforeImageState = (view as? ImageView)?.drawable?.constantState,
        beforeImageTint = (view as? ImageView)?.imageTintList,
        beforeImageFilter = (view as? ImageView)?.colorFilter,
        beforeTextColors = (view as? TextView)?.textColors
    ).also { changed[view] = it }

    private fun pickAsset(snapshot: WechatThemeSnapshot, name: String, night: Boolean) : android.graphics.Bitmap? {
        val dark = if (name.endsWith(".9.png")) name.removeSuffix(".9.png") + "_dark.9.png"
            else name.removeSuffix(".png") + "_dark.png"
        return if (night) snapshot.chatAssets[dark] ?: snapshot.chatAssets[name]
            else snapshot.chatAssets[name] ?: snapshot.chatAssets[dark]
    }

    private fun findById(root: ViewGroup, name: String): View? {
        val id = runCatching { root.resources.getIdentifier(name, "id", HOST_PACKAGE) }.getOrDefault(0)
        if (id == 0) return null
        return runCatching { root.findViewById<View>(id) }.getOrNull()?.takeIf { within(root, it) }
    }

    private fun apply(view: View, bitmap: android.graphics.Bitmap, name: String) {
        val state = change(view)
        val before = view.background
        val factory = before?.constantState
        if (before != null && factory == null) return
        val chunk = bitmap.ninePatchChunk
        val drawable: Drawable = if (chunk != null && NinePatch.isNinePatchChunk(chunk))
            NinePatchDrawable(view.resources, bitmap, chunk.copyOf(), Rect(), name)
        else android.graphics.drawable.BitmapDrawable(view.resources, bitmap)
        state.appliedBackground = WeakReference(drawable)
        view.background = drawable
    }

    private fun applyImage(view: ImageView, bitmap: android.graphics.Bitmap) {
        val state = change(view)
        val before = view.drawable
        val factory = before?.constantState
        if (before != null && factory == null) return
        val drawable = android.graphics.drawable.BitmapDrawable(view.resources, bitmap)
        state.changedImageTint = true
        state.changedImageFilter = true
        state.appliedImage = WeakReference(drawable)
        view.imageTintList = null
        view.clearColorFilter()
        view.setImageDrawable(drawable)
    }

    private fun applyTextColor(view: TextView, color: Int) {
        val state = change(view)
        val applied = ColorStateList.valueOf(color)
        state.appliedTextColors = WeakReference(applied)
        view.setTextColor(applied)
    }

    private fun restoreRow(root: ViewGroup) {
        restoreTargets(root)
        rows.remove(root)
    }

    private fun restoreTargets(root: View) {
        for (view in changed.keys.toList()) if (within(root, view)) restore(view)
    }

    private fun restore(view: View) {
        val state = changed.remove(view) ?: return
        val appliedBackground = state.appliedBackground.get()
        if (appliedBackground != null && view.background === appliedBackground) {
            view.background = state.beforeBackground.get() ?: state.beforeBackgroundState?.newDrawable(view.resources)
            view.setPadding(state.beforePadding[0], state.beforePadding[1],
                state.beforePadding[2], state.beforePadding[3])
        }
        if (view is ImageView) {
            val appliedImage = state.appliedImage.get()
            if (appliedImage != null && view.drawable === appliedImage) {
                view.setImageDrawable(state.beforeImage.get() ?: state.beforeImageState?.newDrawable(view.resources))
            }
            // The native binder may have replaced the drawable since our change;
            // still undo our own cleared tint/filter, but don't overwrite host updates.
            if (state.changedImageTint && view.imageTintList == null) view.imageTintList = state.beforeImageTint
            if (state.changedImageFilter && view.colorFilter == null) {
                val beforeFilter = state.beforeImageFilter
                if (beforeFilter == null) view.clearColorFilter() else view.setColorFilter(beforeFilter)
            }
        }
        if (view is TextView) {
            val appliedColors = state.appliedTextColors.get()
            if (appliedColors != null && view.textColors === appliedColors) {
                state.beforeTextColors?.let(view::setTextColor)
            }
        }
    }

    private fun within(root: View, child: View): Boolean {
        var current: View? = child
        repeat(24) { if (current === root) return true; current = current?.parent as? View }
        return false
    }

    private inline fun safe(stage: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) { failed(stage, error) }
    }

    private fun failed(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching {
            report("wechat_theme.club_rows.$stage", IllegalStateException(error.javaClass.name))
        }
    }

    private class Native(
        loader: ClassLoader, wrapperName: String, payloadName: String, converterName: String,
        firstArgumentName: String, secondArgumentName: String
    ) {
        val wrapperClass = loader.loadClass(wrapperName)
        private val payloadClass = loader.loadClass(payloadName)
        private val recordClass = loader.loadClass(if (payloadName == "xn5.a") "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.i9")
        val dataField = wrapperClass.getDeclaredField("d").apply { check(type == payloadClass); isAccessible = true }
        val payloadField = payloadClass.getDeclaredField("b").apply { check(type == recordClass); isAccessible = true }
        val holderClass = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
        private val itemView = loader.loadClass("androidx.recyclerview.widget.k3").getDeclaredField("itemView")
            .apply { check(type == View::class.java); isAccessible = true }
        private val convertView = holderClass.getDeclaredField("convertView")
            .apply { check(type == View::class.java); isAccessible = true }
        val messageAccess = ChatMessageAccess(loader)
        val bind = loader.loadClass(converterName).getDeclaredMethod(
            "h", loader.loadClass(firstArgumentName), loader.loadClass(secondArgumentName),
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java
        ).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }

        fun outer(value: Any?): View? = runCatching { itemView.get(value) as? View }.getOrNull()
        fun root(holder: Any): ViewGroup? = runCatching { convertView.get(holder) as? ViewGroup }.getOrNull()
        fun findHolder(root: View): Any? {
            val queue = java.util.ArrayDeque<Pair<View, Int>>()
            queue.add(root to 0)
            var seen = 0
            while (queue.isNotEmpty() && seen++ < 256) {
                val (node, depth) = queue.removeFirst()
                if (node.tag?.let(holderClass::isInstance) == true) return node.tag
                if (node is ViewGroup && depth < 10) {
                    for (index in 0 until node.childCount) queue.add(node.getChildAt(index) to depth + 1)
                }
            }
            return null
        }
    }

    companion object {
        private const val HOST_PACKAGE = "com.tencent.mm"
        private const val MESSAGE_TRANSFER = 419430449
        private const val MESSAGE_RED_PACKET = 436207665
        private const val MESSAGE_VOICE = 34
        private val SUPPORTED_TYPES = setOf(MESSAGE_TRANSFER, MESSAGE_RED_PACKET, MESSAGE_VOICE)
    }
}
