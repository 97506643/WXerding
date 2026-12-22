package com.luckycry.blackearstud.xposed

import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.NinePatch
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Static ThemeClub chat artwork only; never changes composer dimensions, text or touch behavior. */
internal class WechatThemeClubSurfaceRuntime(
    private val api: XposedInterface,
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Identity(val account: String, val talker: String)
    private data class FooterScope(val root: View, val identity: Identity)
    private class BackgroundMutation(
        original: Drawable?, val originalState: Drawable.ConstantState?, applied: Drawable,
        val padding: IntArray, val asset: String, val revision: Long, val night: Boolean
    ) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }
    private class ImageMutation(
        original: Drawable?, val originalState: Drawable.ConstantState?, applied: Drawable,
        val asset: String, val revision: Long, val night: Boolean
    ) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }
    private class ChatImageMutation(
        val originalBitmap: Bitmap?, val applied: Bitmap, val asset: String, val revision: Long
    )
    private data class ChatAsset(val name: String, val bitmap: Bitmap)

    /** No intrinsic size: background changes cannot introduce a new wrap-content height. */
    private class NoMeasureBitmapDrawable(resources: Resources, bitmap: Bitmap) : BitmapDrawable(resources, bitmap) {
        override fun getIntrinsicWidth() = -1
        override fun getIntrinsicHeight() = -1
    }
    private class NoMeasureNinePatchDrawable(
        resources: Resources, bitmap: Bitmap, chunk: ByteArray, name: String
    ) : NinePatchDrawable(resources, bitmap, chunk, Rect(), name) {
        override fun getIntrinsicWidth() = -1
        override fun getIntrinsicHeight() = -1
    }

    private val main = Handler(Looper.getMainLooper())
    // Weak keys; every value holds only drawables/identity data, never the keyed View.
    private val backgrounds = WeakHashMap<View, BackgroundMutation>()
    private val images = WeakHashMap<ImageView, ImageMutation>()
    private val chatImages = WeakHashMap<ImageView, ChatImageMutation>()
    private val visibleChatImages = WeakHashMap<ImageView, Boolean>()
    private val applyingChatImages = WeakHashMap<ImageView, Boolean>()
    private val visibleFooters = WeakHashMap<View, Identity>()
    private val visiblePanels = WeakHashMap<View, Boolean>()
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private lateinit var footerType: Class<*>
    private var footerBottomType: Class<*>? = null
    private lateinit var scrollType: Class<*>
    private lateinit var rootType: Class<*>
    private var chatImageType: Class<*>? = null
    private lateinit var talkerField: Field
    private lateinit var accountMethod: Method
    private var installed = false

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            footerType = loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
            scrollType = loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout")
            rootType = loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
            check(footerType.superclass === FrameLayout::class.java)
            check(scrollType.superclass === LinearLayout::class.java)
            talkerField = footerType.getDeclaredField("d").apply {
                check(type === String::class.java && !Modifier.isStatic(modifiers)); isAccessible = true
            }
            accountMethod = loader.loadClass(ACCOUNT_CLASS).getDeclaredMethod("u").apply {
                check(returnType === String::class.java && Modifier.isStatic(modifiers)); isAccessible = true
            }
            chatImageType = runCatching { loader.loadClass("com.tencent.mm.ui.chatting.ChattingImageBGView") }.getOrNull()
            chatImageType?.let { type ->
                check(type.superclass === ImageView::class.java)
                val setBitmap = type.getDeclaredMethod("setImageBitmap", Bitmap::class.java).apply {
                    check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                }
                handles += api.hook(setBitmap).setId("blackearstud.wechat_theme.surface.chat_bitmap").intercept { chain ->
                    val image = chain.thisObject as? ImageView
                    val incoming = chain.args.getOrNull(0) as? Bitmap
                    if (image == null || incoming == null || image.javaClass !== chatImageType ||
                        runCatching { image.context.packageName != "com.tencent.mm" }.getOrDefault(true) ||
                        Looper.myLooper() !== Looper.getMainLooper() || applyingChatImages.containsKey(image)) {
                        return@intercept chain.proceed()
                    }
                    if (verifiedChatScope(image) == null) return@intercept chain.proceed()
                    visibleChatImages[image] = true
                    val snapshot = runCatching(theme).getOrNull()
                    val selected = snapshot?.let { chatAsset(it, image) }
                    if (snapshot == null || selected == null) {
                        val result = chain.proceed()
                        val previous = chatImages[image]
                        if (previous != null && (image.drawable as? BitmapDrawable)?.bitmap === previous.applied) {
                            restoreChatImage(image)
                        } else chatImages.remove(image)
                        return@intercept result
                    }
                    val previous = chatImages[image]
                    val displayed = (image.drawable as? BitmapDrawable)?.bitmap
                    val original = if (previous != null && displayed === previous.applied && incoming === previous.applied) {
                        previous.originalBitmap
                    } else incoming
                    val result = chain.proceedWith(chain.thisObject, arrayOf<Any>(selected.bitmap))
                    chatImages[image] = ChatImageMutation(original, selected.bitmap, selected.name, snapshot.revision)
                    result
                }
                val layout = type.getDeclaredMethod("onLayout", Boolean::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!).apply {
                    check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                }
                handles += api.hook(layout).setId("blackearstud.wechat_theme.surface.chat_layout").intercept { chain ->
                    val result = chain.proceed()
                    val image = chain.thisObject as? ImageView
                    if (mainThread() && image != null && image.javaClass === chatImageType &&
                        runCatching { image.context.packageName == "com.tencent.mm" }.getOrDefault(false) &&
                        verifiedChatScope(image) != null) safe("chat_layout") {
                        visibleChatImages[image] = true
                        val snapshot = theme()
                        if (snapshot == null) restoreChatImage(image) else applyChatImage(image, snapshot)
                    }
                    result
                }
            }

            val measure = footerType.getDeclaredMethod("onMeasure", Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            handles += api.hook(measure).setId("blackearstud.wechat_theme.surface.footer_measure").intercept { chain ->
                val result = chain.proceed()
                val footer = chain.thisObject as? View
                if (mainThread() && footer != null && footer.javaClass === footerType) {
                    safe("footer") { onFooterMeasured(footer) }
                }
                result
            }

            val detached = footerType.getDeclaredMethod("onDetachedFromWindow").apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            handles += api.hook(detached).setId("blackearstud.wechat_theme.surface.footer_detach").intercept { chain ->
                val footer = chain.thisObject as? View
                val root = if (mainThread() && footer != null && footer.javaClass === footerType) {
                    structuralRootForFooter(footer)
                } else null
                val result = chain.proceed()
                if (mainThread() && footer != null && footer.javaClass === footerType) safe("detach") {
                    restoreWithin(root ?: footer)
                    visibleFooters.remove(footer)
                }
                result
            }

            // The exact WeChat class and onLayout signature match ThemeApply's panel hook.
            val panelType = runCatching {
                loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom")
            }.getOrNull()
            if (panelType != null) {
                footerBottomType = panelType
                val layout = runCatching {
                    panelType.getDeclaredMethod("onLayout", Boolean::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!).apply {
                        check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                    }
                }.getOrNull()
                if (layout != null) {
                    handles += api.hook(layout).setId("blackearstud.wechat_theme.surface.panel_layout").intercept { chain ->
                        val result = chain.proceed()
                        val panel = chain.thisObject as? View
                        if (mainThread() && panel != null && panel.javaClass === footerBottomType) safe("panel") {
                            onPanelLayout(panel)
                        }
                        result
                    }
                }
            }
            installed = true
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failed("install", error)
        }
    }

    /** Theme import/disable callback. Uses only already-decoded snapshot bitmaps. */
    fun refreshVisible() {
        try {
            main.post {
                safe("refresh") {
                    restoreAll()
                    val snapshot = theme() ?: return@safe
                    for (image in visibleChatImages.keys.toList()) {
                        if (verifiedChatScope(image) == null) {
                            visibleChatImages.remove(image)
                            restoreChatImage(image)
                        } else applyChatImage(image, snapshot)
                    }
                    for (footer in visibleFooters.keys.toList()) {
                        val scope = footerScope(footer) ?: continue
                        visibleFooters[footer] = scope.identity
                        applyFooter(footer, snapshot)
                        applyChatBackground(scope.root, snapshot)
                    }
                    for (panel in visiblePanels.keys.toList()) {
                        panelScope(panel)?.let { applyPanelBackgrounds(panel, it, snapshot) }
                    }
                }
            }
        } catch (error: Throwable) { failed("post", error) }
    }

    private fun onFooterMeasured(footer: View) {
        val scope = footerScope(footer) ?: return
        visibleFooters[footer] = scope.identity
        val snapshot = theme()
        if (snapshot == null) {
            restoreChangesWithin(scope.root)
            return
        }
        applyFooter(footer, snapshot)
        applyChatBackground(scope.root, snapshot)
    }

    private fun onPanelLayout(panel: View) {
        val root = panelScope(panel) ?: return
        visiblePanels[panel] = true
        val snapshot = theme()
        if (snapshot == null) {
            restoreChangesWithin(root)
            return
        }
        applyPanelBackgrounds(panel, root, snapshot)
    }

    private fun applyPanelBackgrounds(panel: View, root: View, snapshot: WechatThemeSnapshot) {
        val asset = "chat_bottom_small_bg.png"
        val namedParentId = resourceId(panel, "bl8")
        var parent = panel.parent as? View
        var target: View? = null
        if (namedParentId != 0) {
            var node = parent
            var depth = 0
            while (node != null && depth < 16) {
                if (node.id == namedParentId) { target = node; break }
                node = node.parent as? View
                depth++
            }
        }
        if (target == null) target = parent
        if (target != null && isWithin(target, root)) applyBackground(target, asset, snapshot)
        applyBackground(panel, asset, snapshot)
    }

    private fun footerScope(footer: View): FooterScope? {
        val root = structuralRootForFooter(footer) ?: return null
        return FooterScope(root, identity(footer) ?: return null)
    }

    /** Teardown must still find the owner root when account/talker identity is transiently unreadable. */
    private fun structuralRootForFooter(footer: View): View? {
        if (footer.javaClass !== footerType || footer.id != FOOTER_ID || !footer.isAttachedToWindow ||
            runCatching { footer.context.packageName != "com.tencent.mm" }.getOrDefault(true)) return null
        val parent = footer.parent as? View
        if (parent == null || parent.javaClass !== scrollType || parent.id != CHAT_LAYOUT_ID ||
            (parent as? LinearLayout)?.orientation != LinearLayout.VERTICAL) return null
        var node: View? = parent
        repeat(8) {
            val current = node ?: return null
            if (current.javaClass === rootType && current.id == CHAT_ROOT_ID) return current
            node = current.parent as? View
        }
        return null
    }

    private fun panelScope(panel: View): View? {
        val type = footerBottomType ?: return null
        if (panel.javaClass !== type || !panel.isAttachedToWindow ||
            runCatching { panel.context.packageName != "com.tencent.mm" }.getOrDefault(true)) return null
        val root = rootAncestor(panel) ?: return null
        val footer = root.findViewById<View>(FOOTER_ID) ?: return null
        return root.takeIf { footerScope(footer)?.root === root }
    }

    private fun rootAncestor(view: View): View? {
        var node: View? = view
        repeat(12) {
            val current = node ?: return null
            if (current.javaClass === rootType && current.id == CHAT_ROOT_ID) return current
            node = current.parent as? View
        }
        return null
    }

    private fun identity(footer: View): Identity? {
        val account = accountMethod.invoke(null) as? String
        val talker = talkerField.get(footer) as? String
        if (account.isNullOrBlank() || account.length > 512 || talker.isNullOrBlank() || talker.length > 512) return null
        return Identity(account, talker)
    }

    private fun applyFooter(footer: View, snapshot: WechatThemeSnapshot) {
        val night = isNight(footer)
        for ((idName, asset) in FOOTER_ICONS) {
            val id = resourceId(footer, idName)
            val image = if (id == 0) null else footer.findViewById<View>(id) as? ImageView
            if (image == null || !isWithin(image, footer) || !fixedImageBounds(image)) continue
            applyImage(image, asset, snapshot, night)
        }
        for ((idName, asset) in FOOTER_BACKGROUNDS) {
            val id = resourceId(footer, idName)
            val target = if (id == 0) null else footer.findViewById<View>(id)
            if (target == null || !isWithin(target, footer)) continue
            applyBackground(target, asset, snapshot, night)
        }
        // chat_bottom_send.png is intentionally not used: ThemeApply pairs it with
        // clearing the button label and changing its width to its height.
    }

    private fun applyChatBackground(root: View, snapshot: WechatThemeSnapshot) {
        val type = chatImageType ?: return
        val target = findUnique(root, type) ?: return
        if (target is ImageView) applyChatImage(target, snapshot)
    }

    private fun chatAsset(snapshot: WechatThemeSnapshot, view: View): ChatAsset? {
        val night = isNight(view)
        val names = if (night) listOf("full_chat_bg_dark.png", "full_chat_bg.png", "full_common_bg_dark.png", "full_common_bg.png")
            else listOf("full_chat_bg.png", "full_common_bg.png")
        for (name in names) snapshot.surfaceAssets[name]?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }?.let {
            return ChatAsset(name, it)
        }
        val fallback = if (night) snapshot.backgroundsDark["main"] ?: snapshot.backgrounds["main"]
            else snapshot.backgrounds["main"]
        return fallback?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { ChatAsset("background:main", it) }
    }

    private fun applyChatImage(view: ImageView, snapshot: WechatThemeSnapshot) {
        val type = chatImageType ?: return
        if (view.javaClass !== type || runCatching { view.context.packageName != "com.tencent.mm" }.getOrDefault(true)) return
        if (verifiedChatScope(view) == null) return
        val selected = chatAsset(snapshot, view) ?: run { restoreChatImage(view); return }
        val asset = selected.name
        val bitmap = selected.bitmap
        if (bitmap.isRecycled || bitmap.width !in 1..8192 || bitmap.height !in 1..8192) {
            restoreChatImage(view); return
        }
        val previous = chatImages[view]
        val displayed = (view.drawable as? BitmapDrawable)?.bitmap
        if (previous != null && displayed === previous.applied && previous.asset == asset && previous.revision == snapshot.revision) return
        val original = if (previous != null && displayed === previous.applied) previous.originalBitmap else displayed
        if (displayed != null && original == null) return
        applyingChatImages[view] = true
        try {
            view.setImageBitmap(bitmap)
            chatImages[view] = ChatImageMutation(original, bitmap, asset, snapshot.revision)
            visibleChatImages[view] = true
        } catch (error: Throwable) {
            safe("chat_bitmap_apply") { restoreChatImage(view) }
            throw error
        } finally { applyingChatImages.remove(view) }
    }

    private fun restoreChatImage(view: ImageView) {
        val change = chatImages.remove(view) ?: return
        val current = (view.drawable as? BitmapDrawable)?.bitmap
        if (current !== change.applied) return
        applyingChatImages[view] = true
        try {
            // Use the host setter even for null so its private bitmap cache and matrix
            // recomputation remain in sync; the guard prevents a second theme pass.
            view.setImageBitmap(change.originalBitmap)
        } catch (error: Throwable) { failed("chat_bitmap_restore", error) }
        finally { applyingChatImages.remove(view) }
    }

    private fun verifiedChatScope(image: View): FooterScope? {
        for ((footer, expected) in visibleFooters.entries.toList()) {
            val scope = footerScope(footer)
            if (scope == null || scope.identity != expected) {
                visibleFooters.remove(footer)
                continue
            }
            if (scope.root === rootAncestor(image) && isWithin(image, scope.root)) return scope
        }
        return null
    }

    private fun findUnique(root: View, targetType: Class<*>): View? {
        var match: View? = null
        var ambiguous = false
        var visited = 0
        fun visit(node: View, depth: Int) {
            if (ambiguous || visited >= MAX_CHAT_SCAN_NODES) return
            visited++
            if (node.javaClass === targetType) {
                if (match != null) ambiguous = true else match = node
                return
            }
            if (depth >= MAX_CHAT_SCAN_DEPTH) return
            val group = node as? ViewGroup ?: return
            for (index in 0 until group.childCount) {
                if (ambiguous || visited >= MAX_CHAT_SCAN_NODES) break
                visit(group.getChildAt(index), depth + 1)
            }
        }
        visit(root, 0)
        return if (ambiguous) null else match
    }

    private fun applyImage(view: ImageView, asset: String, snapshot: WechatThemeSnapshot, night: Boolean) {
        val bitmap = bitmap(snapshot, asset, night)
        if (bitmap == null) { restoreImage(view); return }
        val previous = images[view]
        if (previous != null && previous.asset == asset && previous.revision == snapshot.revision &&
            previous.night == night && previous.applied.get() === view.drawable) return
        restoreImage(view)
        val original = view.drawable
        val state = original?.constantState
        // Do not replace a native non-recreatable image that could not be restored.
        if (original != null && state == null) return
        val drawable = BitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        val change = ImageMutation(original, state, drawable, asset, snapshot.revision, night)
        images[view] = change
        try { view.setImageDrawable(drawable) }
        catch (error: Throwable) { restoreImage(view); throw error }
    }

    private fun applyBackground(
        view: View, asset: String, snapshot: WechatThemeSnapshot, night: Boolean = isNight(view)
    ) {
        val bitmap = bitmap(snapshot, asset, night)
        if (bitmap == null) { restoreBackground(view); return }
        val previous = backgrounds[view]
        if (previous != null && previous.asset == asset && previous.revision == snapshot.revision &&
            previous.night == night && previous.applied.get() === view.background) return
        restoreBackground(view)
        val original = view.background
        val state = original?.constantState
        // Unknown non-recreatable drawables stay native instead of becoming unrestorable.
        if (original != null && state == null) return
        val drawable: Drawable = if (asset.endsWith(".9.png")) {
            val chunk = bitmap.getNinePatchChunk()
            if (chunk == null || !NinePatch.isNinePatchChunk(chunk)) return
            NoMeasureNinePatchDrawable(view.resources, bitmap, chunk.copyOf(), snapshot.name)
        } else {
            NoMeasureBitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        }
        val padding = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        val change = BackgroundMutation(original, state, drawable, padding, asset, snapshot.revision, night)
        backgrounds[view] = change
        try {
            view.background = drawable
            restorePadding(view, padding)
        } catch (error: Throwable) { restoreBackground(view); throw error }
    }

    private fun bitmap(snapshot: WechatThemeSnapshot, asset: String, night: Boolean): Bitmap? {
        val dark = when {
            asset.endsWith(".9.png") -> asset.removeSuffix(".9.png") + "_dark.9.png"
            asset.endsWith(".png") -> asset.removeSuffix(".png") + "_dark.png"
            else -> null
        }
        val selected = (if (night && dark != null) snapshot.surfaceAssets[dark] else null)
            ?: snapshot.surfaceAssets[asset]
        return selected?.takeIf { !it.isRecycled && it.width in 1..8192 && it.height in 1..8192 }
    }

    private fun restoreAll() {
        for (view in backgrounds.keys.toList()) restoreBackground(view)
        for (view in images.keys.toList()) restoreImage(view)
        for (view in chatImages.keys.toList()) restoreChatImage(view)
    }

    private fun restoreWithin(ancestor: View) {
        restoreChangesWithin(ancestor)
        for (view in visibleFooters.keys.toList()) if (isWithin(view, ancestor)) visibleFooters.remove(view)
        for (view in visiblePanels.keys.toList()) if (isWithin(view, ancestor)) visiblePanels.remove(view)
        for (view in visibleChatImages.keys.toList()) if (isWithin(view, ancestor)) visibleChatImages.remove(view)
    }

    private fun restoreChangesWithin(ancestor: View) {
        for (view in backgrounds.keys.toList()) if (isWithin(view, ancestor)) restoreBackground(view)
        for (view in images.keys.toList()) if (isWithin(view, ancestor)) restoreImage(view)
        for (view in chatImages.keys.toList()) if (isWithin(view, ancestor)) restoreChatImage(view)
    }

    private fun restoreBackground(view: View) {
        val change = backgrounds.remove(view) ?: return
        if (change.applied.get() !== view.background) return
        view.background = change.original.get() ?: change.originalState?.newDrawable(view.resources)?.mutate()
        restorePadding(view, change.padding)
    }

    private fun restoreImage(view: ImageView) {
        val change = images.remove(view) ?: return
        if (change.applied.get() !== view.drawable) return
        view.setImageDrawable(change.original.get() ?: change.originalState?.newDrawable(view.resources)?.mutate())
    }

    private fun restorePadding(view: View, padding: IntArray) {
        if (view.paddingLeft != padding[0] || view.paddingTop != padding[1] ||
            view.paddingRight != padding[2] || view.paddingBottom != padding[3]) {
            view.setPadding(padding[0], padding[1], padding[2], padding[3])
        }
    }

    private fun fixedImageBounds(view: ImageView): Boolean {
        val params = view.layoutParams ?: return false
        return params.width > 0 && params.height > 0
    }

    private fun resourceId(view: View, name: String): Int =
        view.resources.getIdentifier(name, "id", "com.tencent.mm")

    private fun isWithin(view: View, ancestor: View): Boolean {
        var node: View? = view
        repeat(32) {
            val current = node ?: return false
            if (current === ancestor) return true
            node = current.parent as? View
        }
        return false
    }

    private fun isNight(view: View): Boolean =
        (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private inline fun safe(stage: String, action: () -> Unit) {
        try { action() } catch (error: Throwable) { failed(stage, error) }
    }
    private fun failed(stage: String, error: Throwable) {
        if (warnings.add(stage)) runCatching {
            report("wechat_theme.surface.$stage", IllegalStateException(error.javaClass.name))
        }
    }

    private companion object {
        const val ACCOUNT_CLASS = "w41.z1"
        const val FOOTER_ID = 0x7f0a4be6
        const val CHAT_LAYOUT_ID = 0x7f0a109a
        const val CHAT_ROOT_ID = 0x7f0a0f6e
        const val MAX_CHAT_SCAN_NODES = 768
        const val MAX_CHAT_SCAN_DEPTH = 12
        val FOOTER_ICONS = listOf(
            "bpe" to "chat_bottom_left_voice.png",
            "bqr" to "chat_bottom_right_emoji.png",
            "bjz" to "chat_bottom_right_add.png"
        )
        val FOOTER_BACKGROUNDS = listOf(
            "qhl" to "chat_text_big_bg.png",
            "d9e" to "chat_text_small_bg.9.png",
            "p6x" to "chat_voice_small.png"
        )
    }
}
