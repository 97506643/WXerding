package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RelativeLayout
import com.luckycry.blackearstud.config.WechatThemeOptions
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * Opt-in launcher-only glass appearance. The native four tab children, their labels,
 * badges, listeners and selected state remain native. Optional local pager replay is separately off by default.
 */
internal class WechatLiquidBottomBarRuntime(
    private val api: XposedInterface,
    private val app: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Paint(val color: Int, val drawable: WeakReference<Drawable>, val expectedColor: Int?)
    private class Binding(bar: View, panel: LinearLayout, val listener: View.OnLayoutChangeListener) {
        val bar = WeakReference(bar)
        val panel = WeakReference(panel)
        var beforeLayout: RelativeLayout.LayoutParams? = null
        var ownLayout: RelativeLayout.LayoutParams? = null
        var sampler:LiquidBackdropSampler?=null
    }

    private val main = Handler(Looper.getMainLooper())
    private val launchers = WeakHashMap<Activity, Boolean>()
    private val active = WeakHashMap<Activity, Binding>()
    private val paints = WeakHashMap<View, Paint>()
    private val pending = WeakHashMap<Activity, Boolean>()
    private val warned = HashSet<String>()
    private lateinit var tabClass: Class<*>
    private lateinit var panelField: Field
    private lateinit var currentIndex: Method
    private var installed = false
    private var pagerType:Class<*>?=null
    private var launcherHome:Field?=null
    private var homeTabs:Field?=null
    private var tabsPager:Field?=null

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR || key == WechatThemeOptions.KEY_LIQUID_REFRACTION) post("settings") {
            for (activity in launchers.keys.toList()) refresh(activity)
        }
    }
    private val configurationListener = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            post("configuration") { for (activity in launchers.keys.toList()) schedule(activity) }
        }
        override fun onLowMemory() { }
    }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
        override fun onActivityStarted(activity: Activity) { }
        override fun onActivityResumed(activity: Activity) {
            if (isLauncher(activity)) { launchers[activity] = true; schedule(activity) }
        }
        override fun onActivityPaused(activity: Activity) {
            if (isLauncher(activity)) {
                launchers[activity]=false
                pending.remove(activity)
                active[activity]?.panel?.get()?.let { (it.background as? LiquidGlassBottomBarDrawable)?.stop() }
            }
        }
        override fun onActivityStopped(activity: Activity) {
            if(isLauncher(activity))safe("stop"){release(activity)}
        }
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }
        override fun onActivityDestroyed(activity: Activity) {
            if (isLauncher(activity)) {
                launchers.remove(activity); pending.remove(activity)
                safe("destroy") { release(activity) }
            }
        }
    }

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        var settingsRegistered = false
        var lifecycleRegistered = false
        var configurationRegistered = false
        try {
            check(app.packageName == "com.tencent.mm")
            tabClass = loader.loadClass("com.tencent.mm.ui.LauncherUIBottomTabView")
            check(tabClass.superclass == RelativeLayout::class.java)
            panelField = tabClass.getDeclaredField("E").apply {
                check(type == LinearLayout::class.java); isAccessible = true
            }
            currentIndex = tabClass.getDeclaredMethod("getCurIdx").apply {
                check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
            }
            val build = tabClass.getDeclaredMethod("c")
            val select = tabClass.getDeclaredMethod("setTo", Int::class.javaPrimitiveType)
            val resume = loader.loadClass(LAUNCHER).getDeclaredMethod("onResume")
            for ((id, method) in listOf("build" to build, "selection" to select, "resume" to resume)) {
                check(method.returnType == Void.TYPE && !Modifier.isStatic(method.modifiers))
                handles += api.hook(method).setId("blackearstud.beauty.liquid_bottom_bar.$id").intercept { chain ->
                    val result = chain.proceed() // Preserve native return/failure; never replay.
                    if (mainThread()) safe(id) {
                        val activity = if (id == "resume") (chain.thisObject as? Activity)?.takeIf(::isLauncher)
                            else (chain.thisObject as? View)?.takeIf { it.javaClass === tabClass }?.let(::launcherContext)
                        if (activity != null) {
                            // A delayed native selection must not reactivate an already paused Activity.
                            if(id=="resume"||!launchers.containsKey(activity))launchers[activity]=true
                            if (enabled()&&launchers[activity]!=false) schedule(activity)
                        }
                    }
                    result
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(settingsListener); settingsRegistered = true
            app.registerActivityLifecycleCallbacks(lifecycle); lifecycleRegistered = true
            app.registerComponentCallbacks(configurationListener); configurationRegistered = true
            installed = true
            installPagerHooks(loader)
        } catch (error: Throwable) {
            if (configurationRegistered) runCatching { app.unregisterComponentCallbacks(configurationListener) }
            if (lifecycleRegistered) runCatching { app.unregisterActivityLifecycleCallbacks(lifecycle) }
            if (settingsRegistered) runCatching { prefs.unregisterOnSharedPreferenceChangeListener(settingsListener) }
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failure("install", error)
        }
    }

    private fun installPagerHooks(loader:ClassLoader){
        val handles=ArrayList<XposedInterface.HookHandle>()
        try {
            val type=loader.loadClass("com.tencent.mm.ui.base.CustomViewPager")
            val base=loader.loadClass("com.tencent.mm.ui.mogic.WxViewPager")
            check(type.superclass===base&&base.superclass===ViewGroup::class.java)
            launcherHome=loader.loadClass(LAUNCHER).getDeclaredField("i").apply{isAccessible=true}
            homeTabs=launcherHome!!.type.getDeclaredField("t").apply{isAccessible=true}
            tabsPager=homeTabs!!.type.getDeclaredField("mViewPager").apply{check(this.type===type);isAccessible=true}
            pagerType=type
            val scroll=base.getDeclaredMethod("onPageScrolled",Int::class.javaPrimitiveType,Float::class.javaPrimitiveType,Int::class.javaPrimitiveType)
            handles+=api.hook(scroll).setId("blackearstud.beauty.liquid_bottom_bar.page_scroll").intercept{chain->
                val result=chain.proceed()
                if(mainThread()&&enabled())safe("page_scroll"){
                    val pager=chain.thisObject as? View
                    val activity=pager?.let(::launcherContext)
                    if(activity!=null&&launchers[activity]!=false&&pager===exactPager(activity)){
                        val binding=active[activity]
                        val bar=binding?.bar?.get();val panel=binding?.panel?.get()
                        if(bar!=null&&panel!=null&&pager.parent===bar.parent){
                            val position=chain.args[0] as? Int;val offset=chain.args[1] as? Float
                            if(position!=null&&offset!=null)(panel.background as? LiquidGlassBottomBarDrawable)?.followPage(position,offset)
                        }
                    }
                }
                result
            }
            val draw=base.getDeclaredMethod("draw",Canvas::class.java)
            handles+=api.hook(draw).setId("blackearstud.beauty.liquid_bottom_bar.page_backdrop").intercept{chain->
                val result=chain.proceed()
                if(mainThread()&&enabled()&&refractionEnabled()&&(chain.args[0] as? Canvas)?.isHardwareAccelerated==true)safe("page_backdrop"){
                    val pager=chain.thisObject as? View
                    val activity=pager?.let(::launcherContext)
                    if(activity!=null&&launchers[activity]==true&&pager===exactPager(activity)){
                        val binding=active[activity];val bar=binding?.bar?.get();val panel=binding?.panel?.get()
                        val lens=panel?.background as? LiquidGlassBottomBarDrawable
                        if(bar!=null&&panel!=null&&lens!=null&&pager.parent===bar.parent){
                            if(binding.sampler==null){
                                val sampler=LiquidBackdropSampler(activity,bar,panel);binding.sampler=sampler
                                val weakLens=WeakReference(lens)
                                lens.onMotionFinished={sampler.clear(weakLens.get())}
                            }
                            binding.sampler?.capture(pager,lens)
                        }
                    }
                }
                result
            }
        }catch(error:Throwable){handles.asReversed().forEach{runCatching{it.unhook()}};pagerType=null;failure("pager_optional",error)}
    }
    private fun exactPager(activity:Activity):View?=runCatching{
        val home=launcherHome?.get(activity)?:return@runCatching null
        val tabs=homeTabs?.get(home)?:return@runCatching null
        (tabsPager?.get(tabs) as? View)?.takeIf{it.javaClass===pagerType&&it.id==0x7f0a5083}
    }.getOrNull()
    private fun refractionEnabled()=runCatching{prefs.getBoolean(WechatThemeOptions.KEY_LIQUID_REFRACTION,false)}.getOrDefault(false)

    private fun schedule(activity: Activity) {
        if (pending.put(activity, true) == true) return
        val weak = WeakReference(activity)
        main.post {
            weak.get()?.let { owner ->
                if (pending.remove(owner) == true) safe("refresh") { refresh(owner) }
            }
        }
    }

    private fun refresh(activity: Activity) {
        try { refreshChecked(activity) }
        catch (error: Throwable) {
            // A failed style attempt must not leave a partially compacted/transparent bar.
            runCatching { release(activity) }
            failure("refresh", error)
        }
    }

    private fun refreshChecked(activity: Activity) {
        if (!mainThread() || !isLauncher(activity)) return
        if (!enabled() || launchers[activity]==false || activity.isFinishing || activity.isDestroyed) { release(activity); return }
        val decor = activity.window?.decorView ?: return
        val bar = findBar(decor) ?: run { release(activity); return }
        val panel = panelField.get(bar) as? LinearLayout
        if (launcherContext(bar) !== activity || panel == null || panel.parent !== bar ||
            panel.childCount != 4 || panel.layoutParams !is RelativeLayout.LayoutParams) {
            release(activity); return
        }
        val color = nativeColor(panel)
        val outer = nativeColor(bar)
        if (color == null || (bar.background != null && outer == null) ||
            (outer != null && Color.alpha(outer) != 0 && outer != color)) {
            release(activity); return
        }
        // Replace/release the old binding before styling the new one. Never restore a newly applied layer.
        var binding = active[activity]
        if (binding?.panel?.get() !== panel || binding.bar.get() !== bar) {
            release(activity)
            val weak = WeakReference(activity)
            val callback = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (r - l != or - ol || b - t != ob - ot) weak.get()?.let(::schedule)
            }
            binding = Binding(bar, panel, callback)
            active[activity] = binding
            panel.addOnLayoutChangeListener(callback)
        }
        if (bar.width <= 0 || panel.height <= 0) return // The installed layout listener retries after native measure.
        val index = (currentIndex.invoke(bar) as? Int)?.takeIf { it in 0..3 }
        if (index == null) { release(activity); return }

        // Compact the existing strip inside its existing outer container; keep all four native tab nodes.
        val layout = panel.layoutParams as RelativeLayout.LayoutParams
        if (binding.ownLayout != null && layout !== binding.ownLayout) {
            // Another owner changed layout while active. Preserve it and restore only our own paints.
            release(activity); return
        }
        if (binding.ownLayout == null) {
            binding.beforeLayout = layout
            binding.ownLayout = RelativeLayout.LayoutParams(layout)
        }
        val compact = binding.ownLayout!!
        val density = panel.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + .5f).toInt()
        // Keep at least a 44dp touch target for every native tab on narrow/split windows.
        val inset = (bar.width * .10f).toInt().coerceAtMost(dp(48))
            .coerceAtMost(((bar.width - dp(44) * 4) / 2).coerceAtLeast(0))
        compact.width = ViewGroup.LayoutParams.MATCH_PARENT
        val different = compact.leftMargin != inset || compact.rightMargin != inset || panel.layoutParams !== compact
        compact.leftMargin = inset; compact.rightMargin = inset
        if (different) { panel.layoutParams = compact; schedule(activity) }

        val outerPaint = paints[bar]
        val outerAlreadyOurs = outerPaint != null && bar.background === outerPaint.drawable.get()
        if (outer != null && Color.alpha(outer) != 0 && !outerAlreadyOurs)
            replace(bar, ColorDrawable(Color.TRANSPARENT), expectedColor = Color.TRANSPARENT)
        val lensLefts=FloatArray(4);val lensRights=FloatArray(4)
        for(i in 0..3){
            val item=panel.getChildAt(i)
            lensLefts[i]=if(item.width>0)item.left.toFloat() else panel.width*i/4f
            lensRights[i]=if(item.width>0)item.right.toFloat() else panel.width*(i+1)/4f
        }
        val night=panel.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
        val existing=paints[panel]?.drawable?.get() as? LiquidGlassBottomBarDrawable
        val lens=if(existing!=null && panel.background===existing) existing else {
            binding.sampler?.clear(existing);binding.sampler=null
            existing?.stop()
            val fresh=LiquidGlassBottomBarDrawable()
            replace(panel,fresh)
            fresh
        }
        lens.configure(panel.width,panel.height,density,night,lensLefts,lensRights,index)
        if(!refractionEnabled())binding.sampler?.clear(lens)
    }

    /** One verified package resource ID plus exact class guard; no BFS through chat content. */
    private fun findBar(root: View): View? = root.findViewById<View>(BOTTOM_TAB_ID)
        ?.takeIf { it.javaClass === tabClass }

    private fun nativeColor(view: View): Int? {
        val saved = paints[view]
        if (saved != null && view.background === saved.drawable.get()) {
            val drawable = view.background as? ColorDrawable
            if (saved.expectedColor != null && drawable?.color != saved.expectedColor) return null
            return saved.color
        }
        return (view.background as? ColorDrawable)?.color
    }

    private fun replace(view: View, drawable: Drawable, expectedColor: Int? = null) {
        val original = nativeColor(view) ?: return
        val p = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        paints[view] = Paint(original, WeakReference(drawable), expectedColor)
        view.background = drawable
        // Android background assignment can copy LayerDrawable padding into the View.
        view.setPadding(p[0], p[1], p[2], p[3])
    }

    private fun restore(view: View) {
        val paint = paints.remove(view) ?: return
        (paint.drawable.get() as? LiquidGlassBottomBarDrawable)?.stop()
        val isOwn = view.background === paint.drawable.get()
        val stillExpected = paint.expectedColor == null || (view.background as? ColorDrawable)?.color == paint.expectedColor
        if (isOwn && stillExpected) {
            val p = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
            view.background = ColorDrawable(paint.color)
            view.setPadding(p[0], p[1], p[2], p[3])
        }
    }
    private fun release(activity: Activity) {
        val binding = active.remove(activity)
        binding?.panel?.get()?.let { panel ->
            binding.sampler?.clear(panel.background as? LiquidGlassBottomBarDrawable)
            panel.removeOnLayoutChangeListener(binding.listener)
            (panel.background as? LiquidGlassBottomBarDrawable)?.stop()
            restore(panel)
            if (panel.layoutParams === binding.ownLayout) binding.beforeLayout?.let { panel.layoutParams = it }
        }
        binding?.bar?.get()?.let(::restore)
        val decor = activity.window?.decorView
        if (decor != null) for (view in paints.keys.toList()) if (within(view, decor)) restore(view)
    }
    private fun within(view: View, root: View): Boolean {
        var current: Any? = view
        repeat(24) { if (current === root) return true; current = (current as? View)?.parent }
        return false
    }
    private fun launcherContext(view: View): Activity? {
        var context: Context? = view.context
        repeat(8) {
            when (val c = context) {
                is Activity -> return c.takeIf(::isLauncher)
                is ContextWrapper -> context = c.baseContext
                else -> return null
            }
        }
        return null
    }
    private fun enabled() = runCatching { prefs.getBoolean(WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, false) }.getOrDefault(false)
    private fun isLauncher(activity: Activity) = activity.javaClass.name == LAUNCHER
    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private fun post(stage: String, action: () -> Unit) { main.post { safe(stage, action) } }
    private fun safe(stage: String, action: () -> Unit) { try { action() } catch (error: Throwable) { failure(stage, error) } }
    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching { report("liquid_bottom_bar.$stage", IllegalStateException(error.javaClass.name)) }
    }
    companion object {
        private const val LAUNCHER = "com.tencent.mm.ui.LauncherUI"
        private const val BOTTOM_TAB_ID = 0x7f0a3e8e
    }
}
