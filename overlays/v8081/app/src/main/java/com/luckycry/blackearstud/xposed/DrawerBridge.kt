package com.luckycry.blackearstud.xposed

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.*
import android.os.Build
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ScrollView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/** Entry from the actual WeChat first-tab pager. No always-on touch blocker in the window. */
internal class DrawerBridge(
    private val api: XposedInterface,
    private val host: Application,
    private val enabled: () -> Boolean,
    private val report: (String, Throwable?) -> Unit
) {
    private var active: DrawerLayer? = null
    private val gesture = DrawerSwipe()
    private var tracked = WeakReference<View>(null)
    private lateinit var launcher: Class<*>
    private val instance by lazy { launcher.getMethod("getInstance") }
    private val index by lazy { launcher.getMethod("getCurrentTabIndex") }
    private val chatting by lazy { launcher.getMethod("getCurrentFragmet") }
    private val home by lazy { launcher.getMethod("getHomeUI") }
    private val tabs by lazy { home.returnType.getMethod("getMainTabUI") }
    private val pagerField by lazy { tabs.returnType.getDeclaredField("mViewPager").apply { isAccessible = true } }
    private val identity by lazy { DrawerIdentity(host, host.classLoader) }
    private val weather by lazy { DrawerWeather(host) }

    private fun owner(v: View): Activity? {
        var c: Context? = v.context
        repeat(14) {
            val ctx = c ?: return@repeat
            if (launcher.isInstance(ctx)) return ctx as Activity
            c = (ctx as? ContextWrapper)?.baseContext
        }
        return (v.rootView.context as? Activity)?.takeIf { launcher.isInstance(it) }
            ?: (instance.invoke(null) as? Activity)?.takeIf { it.window.decorView === v.rootView }
    }

    private fun valid(v: View, a: Activity): Boolean {
        if (a.isFinishing || a.isDestroyed || !v.isShown || !v.hasWindowFocus() || a.window.decorView !== v.rootView) return false
        if (index.invoke(null) != 0 || chatting.invoke(a) != null) return false
        val main = tabs.invoke(home.invoke(a) ?: return false) ?: return false
        return pagerField.get(main) === v && v.scrollX == 0
    }

    private fun open(a: Activity): DrawerLayer {
        active?.dispose()
        val root = a.window.decorView as ViewGroup
        val layer = DrawerLayer(a, identity, weather) { closed -> if (active === closed) active = null }
        active = layer
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        layer.attach()
        return layer
    }

    private fun touch(v: View, e: MotionEvent): DrawerSwipe.Result {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            gesture.stop(); tracked.clear()
            if (active == null && enabled()) {
                val a = owner(v) ?: return DrawerSwipe.Result.PASS
                if (valid(v, a)) {
                    tracked = WeakReference(v)
                    gesture.start(e.rawX, e.rawY, e.eventTime, DrawerSwipe.width(v.rootView.width), v.resources.displayMetrics.density, 0f)
                }
            }
            return DrawerSwipe.Result.PASS
        }
        if (tracked.get() !== v) return DrawerSwipe.Result.PASS
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val result = gesture.move(e.rawX, e.rawY, e.eventTime)
                if (result == DrawerSwipe.Result.TAKE) {
                    val a = owner(v)
                    if (a == null || !valid(v, a)) { gesture.stop(); return DrawerSwipe.Result.PASS }
                    open(a)
                }
                if (result != DrawerSwipe.Result.PASS) active?.progress(gesture.fraction)
                return result
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                tracked.clear()
                if (gesture.dragging) {
                    active?.settle(gesture.shouldOpen(e.eventTime, e.actionMasked != MotionEvent.ACTION_UP))
                    return DrawerSwipe.Result.DRAG
                }
                gesture.stop()
            }
        }
        return DrawerSwipe.Result.PASS
    }

    fun install(loader: ClassLoader) {
        launcher = loader.loadClass("com.tencent.mm.ui.LauncherUI")
        val pager = loader.loadClass("com.tencent.mm.ui.base.CustomViewPager")
        val dispatch = pager.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        val prefix = "blackearstud.wekit.home.drawer."
        api.hook(dispatch).setId(prefix + "touch").intercept { chain ->
            val e = chain.args[0] as MotionEvent
            val mode = try { touch(chain.thisObject as View, e) } catch (ex: Exception) {
                tracked.clear(); gesture.stop(); active?.dispose()
                report("wekit.home_panel.touch_failed", ex); DrawerSwipe.Result.PASS
            }
            when (mode) {
                DrawerSwipe.Result.PASS -> chain.proceed()
                DrawerSwipe.Result.DRAG -> true
                DrawerSwipe.Result.TAKE -> {
                    // The conversation list received DOWN. End it once, before it can open a chat.
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    try { chain.proceed(arrayOf<Any>(cancel)) } finally { cancel.recycle() }
                    true
                }
            }
        }
        val names = setOf("dispatchKeyEvent", "onBackPressed", "moveTaskToBack", "onDestroy", "onPause", "onResume", "startChatting", "onActivityResult")
        for (m in launcher.declaredMethods.filter { it.name in names }) {
            runCatching {
                api.hook(m).setId(prefix + m.name + m.parameterCount).intercept { chain ->
                    val layer = active?.takeIf { it.activity === chain.thisObject } ?: return@intercept chain.proceed()
                    when (m.name) {
                        "dispatchKeyEvent" -> {
                            val key = chain.args.firstOrNull() as? KeyEvent
                            if (key?.keyCode == KeyEvent.KEYCODE_BACK) {
                                if (key.action == KeyEvent.ACTION_UP && !key.isCanceled) layer.back()
                                return@intercept true
                            }
                        }
                        "onBackPressed" -> { layer.back(); return@intercept null }
                        "moveTaskToBack" -> { layer.back(); return@intercept true }
                        "onDestroy", "startChatting" -> layer.dispose()
                        "onPause" -> if (!layer.page.picking) layer.dispose()
                        "onResume" -> if (!enabled()) layer.dispose()
                        "onActivityResult" -> if (layer.page.picking && chain.args[0] == DrawerPage.IMAGE_REQUEST) {
                            layer.page.receiveImage(chain.args[1] as Int, chain.args[2] as? Intent)
                            return@intercept null
                        }
                    }
                    chain.proceed()
                }
            }.onFailure { report("wekit.home_panel.${m.name}_failed", it) }
        }
    }
}

internal class DrawerLayer(
    val activity: Activity,
    identity: DrawerIdentity,
    weather: DrawerWeather,
    private val removed: (DrawerLayer) -> Unit
) : FrameLayout(activity) {
    private val d = resources.displayMetrics.density
    private val scrim = View(activity).apply { setBackgroundColor(Color.BLACK) }
    private val sheet = FrameLayout(activity)
    private val scroll = ScrollView(activity).apply {
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; clipToPadding = false
    }
    private val swipe = DrawerSwipe()
    private val under = activity.findViewById<View>(android.R.id.content)
    private val sx = under?.scaleX ?: 1f; private val sy = under?.scaleY ?: 1f
    private val tx = under?.translationX ?: 0f; private val ty = under?.translationY ?: 0f
    private val access = under?.importantForAccessibility ?: IMPORTANT_FOR_ACCESSIBILITY_AUTO
    private var anim: ValueAnimator? = null
    private var shown = 0f
    private var gone = false
    private var removeBack: (() -> Unit)? = null
    val page = DrawerPage(activity, identity, weather, scroll, ::close)

    init {
        elevation = 48 * d; isClickable = true
        addView(scrim, LayoutParams(-1, -1))
        scrim.setOnClickListener { back() }
        sheet.isClickable = true
        sheet.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(page.surface)
            val r = 28 * d; cornerRadii = floatArrayOf(0f,0f,r,r,r,r,0f,0f)
        }
        sheet.clipToOutline = true
        sheet.addView(scroll, LayoutParams(-1, -1))
        addView(sheet, LayoutParams(DrawerSwipe.width(activity.window.decorView.width), -1, Gravity.LEFT))
        // Unequal corner radii cannot use outline clipping on older Android versions.
        scroll.setOnApplyWindowInsetsListener { _, insets -> pad(insets); insets }
        setOnApplyWindowInsetsListener { _, insets -> pad(insets); insets }
        progress(0f)
    }

    @Suppress("DEPRECATION")
    private fun pad(i: WindowInsets?) {
        val full = rootWindowInsets ?: i
        val top = if (Build.VERSION.SDK_INT >= 30) full?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())?.top else full?.stableInsetTop
        val bottom = if (Build.VERSION.SDK_INT >= 30) full?.getInsets(WindowInsets.Type.navigationBars())?.bottom else full?.stableInsetBottom
        scroll.setPadding(0, top ?: (26 * d).roundToInt(), 0, bottom ?: 0)
    }
    fun attach() {
        pad(rootWindowInsets); requestApplyInsets()
        under?.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 33) runCatching { removeBack = registerBack() }
        page.start()
    }
    @android.annotation.TargetApi(33)
    private fun registerBack(): () -> Unit {
        val dispatcher = activity.onBackInvokedDispatcher
        val callback = android.window.OnBackInvokedCallback { back() }
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && sheet.layoutParams.width != DrawerSwipe.width(w)) {
            sheet.layoutParams = sheet.layoutParams.apply { width = DrawerSwipe.width(w) }; progress(shown)
        }
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (gone || anim != null) return true
        if (page.dragging) { swipe.stop(); return super.dispatchTouchEvent(event) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> swipe.start(event.rawX, event.rawY, event.eventTime, sheet.width, d, shown)
            MotionEvent.ACTION_MOVE -> {
                val result = swipe.move(event.rawX, event.rawY, event.eventTime)
                if (result == DrawerSwipe.Result.TAKE) {
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    try { super.dispatchTouchEvent(cancel) } finally { cancel.recycle() }
                }
                if (result != DrawerSwipe.Result.PASS) { progress(swipe.fraction); return true }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (swipe.dragging) {
                    val stay = swipe.shouldOpen(event.eventTime, event.actionMasked != MotionEvent.ACTION_UP)
                    if (!stay && page.editing) { settle(true); page.discardPrompt() } else settle(stay)
                    return true
                }
                swipe.stop()
            }
        }
        return super.dispatchTouchEvent(event)
    }
    fun progress(value: Float) {
        shown = value.coerceIn(0f, 1f)
        sheet.translationX = (shown - 1f) * sheet.layoutParams.width
        val ease = 1f - Math.pow((1f - shown).toDouble(), 1.35).toFloat()
        scrim.alpha = .52f * ease
        under?.let {
            it.scaleX = sx * (1f - .05f * ease); it.scaleY = sy * (1f - .05f * ease)
            it.translationX = tx + 7 * d * ease; it.translationY = ty + 8 * d * ease
        }
    }
    fun back() { if (page.editing) page.discardPrompt() else if (!page.back()) settle(false) }
    private fun close(after: () -> Unit) = settle(false, after)
    fun settle(open: Boolean, after: (() -> Unit)? = null) {
        if (gone) return
        anim?.removeAllListeners(); anim?.cancel()
        val target = if (open) 1f else 0f
        val motion = ValueAnimator.ofFloat(shown, target)
        anim = motion
        motion.duration = 130L + (100 * kotlin.math.abs(target - shown)).toLong()
        motion.interpolator = DecelerateInterpolator(1.5f)
        motion.addUpdateListener { progress(it.animatedValue as Float) }
        motion.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                anim = null
                if (!open) {
                    dispose()
                    if (!activity.isFinishing && !activity.isDestroyed) after?.invoke()
                } else page.opened()
            }
        })
        motion.start()
    }
    fun dispose() {
        if (gone) return
        gone = true; anim?.removeAllListeners(); anim?.cancel(); anim = null
        runCatching { removeBack?.invoke() }; removeBack = null
        page.release(); progress(0f); under?.importantForAccessibility = access
        removed(this); (parent as? ViewGroup)?.removeView(this)
    }
}
