package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Switch
import com.luckycry.blackearstud.config.LiquidGlassOptions
import io.github.libxposed.api.XposedInterface
import java.util.WeakHashMap

/**
 * WeKit-style "液态玻璃效果" surfaces: chat title bar, chat input bar, home title bar,
 * standard dialogs, standard pages and standard switches. All hooks fail closed and
 * restore the exact original drawable when a switch is turned off or the view detaches.
 */
internal class WechatLiquidGlassRuntime(
    private val api: XposedInterface,
    private val app: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit
) {
    private class Applied(val original: Drawable?, val applied: Drawable)

    private val main = Handler(Looper.getMainLooper())
    private val activities = WeakHashMap<Activity, Boolean>()
    private val titleBars = WeakHashMap<View, Applied>()
    private val inputs = WeakHashMap<View, Applied>()
    private val switches = WeakHashMap<View, Applied>()
    private val dialogWindows = WeakHashMap<Window, Boolean>()
    private val warned = HashSet<String>()
    private lateinit var footerType: Class<*>
    private lateinit var chatLayoutType: Class<*>
    private var installed = false

    private val settings = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in LiquidGlassOptions.allowedKeys) post("settings") {
            refreshVisible()
        }
    }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) { }
        override fun onActivityStarted(activity: Activity) { }
        override fun onActivityResumed(activity: Activity) {
            activities[activity] = true
            post("resume") { decorateActivity(activity) }
        }
        override fun onActivityPaused(activity: Activity) { }
        override fun onActivityStopped(activity: Activity) { }
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }
        override fun onActivityDestroyed(activity: Activity) {
            activities.remove(activity)
            safe("destroy") { releaseActivity(activity) }
        }
    }

    private fun enabled(): LiquidGlassOptions =
        runCatching { LiquidGlassOptions.fromPreferences(prefs) }.getOrDefault(LiquidGlassOptions())

    private fun mainThread() = Looper.myLooper() == Looper.getMainLooper()
    private fun post(stage: String, block: () -> Unit) {
        if (mainThread()) safe(stage, block) else main.post { safe(stage, block) }
    }
    private fun safe(stage: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) { report(stage, error) }
    }
    private fun warnOnce(key: String, stage: String) {
        if (warned.add(key)) report(stage, null)
    }

    @Synchronized
    fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        var registered = false
        fun hookGroup(stage: String, block: () -> Unit) {
            try { block() } catch (error: Throwable) { report(stage, error) }
        }
        try {
            check(app.packageName == "com.tencent.mm")
            hookGroup("chat_hooks") {
                footerType = loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
                chatLayoutType = loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
                for (name in listOf("onAttachedToWindow", "onDetachedFromWindow")) {
                    val method = footerType.getDeclaredMethod(name)
                    check(method.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(method.modifiers))
                    handles += api.hook(method).setId("blackearstud.liquid_glass.footer.$name").intercept { chain ->
                        val footer = (chain.thisObject as? View)?.takeIf { it.javaClass === footerType }
                        if (mainThread() && footer != null && name == "onDetachedFromWindow") {
                            safe("footer_detach") { detachChatChrome(footer) }
                        }
                        val result = chain.proceed()
                        if (mainThread() && footer != null && name == "onAttachedToWindow" && footer.isAttachedToWindow) {
                            safe("footer_attach") { decorateChat(footer) }
                        }
                        result
                    }
                }
            }
            hookGroup("home_hooks") {
                val launcher = loader.loadClass("com.tencent.mm.ui.LauncherUI")
                val resume = launcher.getDeclaredMethod("onResume")
                check(resume.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(resume.modifiers))
                handles += api.hook(resume).setId("blackearstud.liquid_glass.home_resume").intercept { chain ->
                    val result = chain.proceed()
                    if (mainThread()) {
                        val activity = chain.thisObject as? Activity
                        if (activity != null) safe("home_resume") { decorateActivity(activity) }
                    }
                    result
                }
            }
            hookGroup("dialog_hooks") {
                val dialogCreate = Dialog::class.java.getDeclaredMethod("onCreate")
                handles += api.hook(dialogCreate).setId("blackearstud.liquid_glass.dialog").intercept { chain ->
                    val result = chain.proceed()
                    if (mainThread()) {
                        val dialog = chain.thisObject as? Dialog
                        if (dialog != null) safe("dialog") { applyDialog(dialog) }
                    }
                    result
                }
            }
            hookGroup("lifecycle") {
                app.registerActivityLifecycleCallbacks(lifecycle)
                prefs.registerOnSharedPreferenceChangeListener(settings)
                registered = true
            }
            installed = true
        } catch (error: Throwable) {
            if (registered) {
                runCatching { app.unregisterActivityLifecycleCallbacks(lifecycle) }
                runCatching { prefs.unregisterOnSharedPreferenceChangeListener(settings) }
            }
            handles.asReversed().forEach { runCatching { it.unhook() } }
            report("install", error)
        }
    }

    private fun decorateChat(footer: View) {
        val options = enabled()
        if (!options.master) return
        if (options.titleBar) {
            findChatTitleBar(footer)?.let { applyGlass(it, titleBars, isNight(it)) }
        }
        if (options.inputBox) applyGlass(footer, inputs, isNight(footer))
    }

    private fun detachChatChrome(footer: View) {
        restore(footer, inputs)
        ancestorChatLayout(footer)?.let { findTopBar(it) }?.let { restore(it, titleBars) }
    }

    private fun decorateActivity(activity: Activity) {
        val options = enabled()
        if (!options.master) return
        val decor = activity.window?.decorView ?: return
        val night = isNight(decor)
        if (activity.javaClass.name == "com.tencent.mm.ui.LauncherUI" && options.home) {
            findTopBar(decor)?.let { applyGlass(it, titleBars, night) }
        }
        if (options.standardPage && isStandardPage(activity)) {
            findTopBar(decor)?.let { applyGlass(it, titleBars, night) }
            applyStandardPageWindow(activity)
        }
        if (options.standardSwitch) applySwitches(decor, night, IntArray(1) { 0 })
    }

    private fun isStandardPage(activity: Activity): Boolean {
        val name = activity.javaClass.name.lowercase()
        return name.contains("setting") || name.contains("preference") || name.contains("mmpreference")
    }

    private fun applyStandardPageWindow(activity: Activity) {
        val window = activity.window ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.setDecorFitsSystemWindows(false)
        }
    }

    private fun applyDialog(dialog: Dialog) {
        val options = enabled()
        if (!options.master || !options.standardDialog) return
        val window = dialog.window ?: return
        if (dialogWindows.containsKey(window)) return
        dialogWindows[window] = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = 20 }
        }
    }

    private fun applySwitches(view: View, night: Boolean, visited: IntArray) {
        if (visited[0] >= 512) return
        visited[0]++
        if (view is Switch) {
            applyGlass(view, switches, night)
            return
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) applySwitches(view.getChildAt(index), night, visited)
        }
    }

    private fun applyGlass(view: View, map: WeakHashMap<View, Applied>, night: Boolean) {
        if (map.containsKey(view)) return
        val original = view.background
        val drawable = LiquidGlassSurfaceDrawable(night, view.resources.displayMetrics.density)
        map[view] = Applied(original, drawable)
        view.background = drawable
    }

    private fun restore(view: View, map: WeakHashMap<View, Applied>) {
        val applied = map.remove(view) ?: return
        if (view.background === applied.applied) view.background = applied.original
    }

    private fun releaseActivity(activity: Activity) {
        val decor = activity.window?.decorView ?: return
        releaseTree(decor)
    }

    private fun releaseTree(view: View) {
        restore(view, titleBars)
        restore(view, inputs)
        restore(view, switches)
        if (view is ViewGroup) for (index in 0 until view.childCount) releaseTree(view.getChildAt(index))
    }

    private fun refreshVisible() {
        val options = enabled()
        if (!options.master) {
            for (view in titleBars.keys.toList()) restore(view, titleBars)
            for (view in inputs.keys.toList()) restore(view, inputs)
            for (view in switches.keys.toList()) restore(view, switches)
            return
        }
        if (!options.titleBar && !options.home && !options.standardPage) {
            for (view in titleBars.keys.toList()) restore(view, titleBars)
        }
        if (!options.inputBox) for (view in inputs.keys.toList()) restore(view, inputs)
        if (!options.standardSwitch) for (view in switches.keys.toList()) restore(view, switches)
        for (activity in activities.keys.toList()) {
            if (!activity.isFinishing && !activity.isDestroyed) decorateActivity(activity)
        }
    }

    private fun ancestorChatLayout(view: View): View? {
        var node: View? = view.parent as? View
        var depth = 0
        while (node != null && depth++ < 12) {
            if (node.javaClass === chatLayoutType) return node
            node = node.parent as? View
        }
        return null
    }

    private fun findChatTitleBar(footer: View): View? {
        val root = ancestorChatLayout(footer) ?: footer.rootView ?: return null
        return findTopBar(root) ?: footer.rootView?.let { findTopBar(it) }
    }

    private fun findTopBar(root: View): View? {
        val id = runCatching { root.resources.getIdentifier("ef", "id", "com.tencent.mm") }.getOrDefault(0)
        if (id != 0) runCatching { root.findViewById<View>(id) }.getOrNull()?.let { return it }
        return findActionBar(root)
    }

    private fun findActionBar(root: View): View? {
        var match: View? = null
        var visited = 0
        fun visit(node: View, depth: Int) {
            if (match != null || visited >= 512) return
            visited++
            if (node.visibility != View.VISIBLE) return
            if (node.javaClass.name.endsWith("ActionBarContainer")) { match = node; return }
            if (depth >= 12) return
            val group = node as? ViewGroup ?: return
            for (index in 0 until group.childCount) {
                visit(group.getChildAt(index), depth + 1)
                if (match != null || visited >= 512) break
            }
        }
        visit(root, 0)
        return match
    }

    private fun isNight(view: View): Boolean =
        view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

/** Rounded-rect translucent glass used on chrome, dialogs, pages and switches. */
private class LiquidGlassSurfaceDrawable(
    private val night: Boolean,
    private val density: Float
) : Drawable() {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var alpha = 255

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val radius = (b.height().coerceAtMost(b.width()) * 0.5f).coerceAtMost(24f * density)
        rect.set(b)
        body.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
            if (night) intArrayOf(0xCC2A2E36.toInt(), 0xB81E2229.toInt())
            else intArrayOf(0xCCFFFFFF.toInt(), 0xB8EEF2F7.toInt()), null, Shader.TileMode.CLAMP)
        body.alpha = alpha
        edge.color = if (night) 0x99FFFFFF.toInt() else 0xE8FFFFFF.toInt()
        edge.alpha = alpha
        edge.strokeWidth = density
        gloss.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.top + b.height() * 0.55f,
            if (night) intArrayOf(0x33FFFFFF, 0x00FFFFFF) else intArrayOf(0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        gloss.alpha = alpha
        canvas.drawRoundRect(rect, radius, radius, body)
        canvas.drawRoundRect(rect, radius, radius, edge)
        val glossRect = RectF(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.55f)
        canvas.drawRoundRect(glossRect, radius, radius, gloss)
    }

    override fun setAlpha(value: Int) { alpha = value.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        body.colorFilter = colorFilter; edge.colorFilter = colorFilter; gloss.colorFilter = colorFilter; invalidateSelf()
    }
    @Deprecated("Deprecated by Android Drawable API") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
