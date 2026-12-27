package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.ImageView
import com.luckycry.blackearstud.config.LiquidGlassOptions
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
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Paint(val color: Int, val drawable: WeakReference<Drawable>, val expectedColor: Int?)
    private class ThemeBarPaint(original: Drawable?, val state: Drawable.ConstantState?, applied: Drawable,
        val padding: IntArray, val revision: Long, val night: Boolean) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }
    private class ThemeIconPaint(original: Drawable?, val state: Drawable.ConstantState?, applied: Drawable,
        val tint: ColorStateList?, val tintMode: PorterDuff.Mode?, val colorFilter: android.graphics.ColorFilter?,
        val revision: Long, val bitmap: Bitmap, val night: Boolean, val nativeBitmaps: Array<Bitmap?>) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }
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
    private val themeBars = WeakHashMap<View, ThemeBarPaint>()
    private val themeIcons = WeakHashMap<ImageView, ThemeIconPaint>()
    private val pending = WeakHashMap<Activity, Boolean>()
    private val warned = HashSet<String>()
    private lateinit var tabClass: Class<*>
    private lateinit var tabIconClass: Class<*>
    private lateinit var tabIconBitmapFields: List<Field>
    private lateinit var panelField: Field
    private lateinit var currentIndex: Method
    private var installed = false
    private var pagerType:Class<*>?=null
    private var launcherHome:Field?=null
    private var homeTabs:Field?=null
    private var tabsPager:Field?=null

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR || key == WechatThemeOptions.KEY_LIQUID_REFRACTION ||
            key == LiquidGlassOptions.KEY_BOTTOM_BAR_IOS ||
            key == "wechat_theme_enabled" || key == "wechat_theme_current") post("settings") {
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
                releaseTheme(activity)
            }
        }
        override fun onActivityStopped(activity: Activity) {
            if(isLauncher(activity))safe("stop"){release(activity); releaseTheme(activity)}
        }
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }
        override fun onActivityDestroyed(activity: Activity) {
            if (isLauncher(activity)) {
                launchers.remove(activity); pending.remove(activity)
                safe("destroy") { release(activity); releaseTheme(activity) }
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
            tabIconClass = loader.loadClass(TAB_ICON_CLASS)
            check(ImageView::class.java.isAssignableFrom(tabIconClass))
            tabIconBitmapFields = listOf("d", "e", "f").map { name ->
                tabIconClass.getDeclaredField(name).apply {
                    check(type == Bitmap::class.java && !Modifier.isStatic(modifiers)); isAccessible = true
                }
            }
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
                             if ((enabled() || runCatching(theme).getOrNull() != null) && launchers[activity] != false) schedule(activity)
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
        (tabsPager?.get(tabs) as? View)?.takeIf{it.javaClass===pagerType&&it.id==0x7f0a4faf}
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
            runCatching { release(activity); releaseTheme(activity) }
            failure("refresh", error)
        }
    }

    private fun refreshChecked(activity: Activity) {
        if (!mainThread() || !isLauncher(activity)) return
        if (launchers[activity] == false || activity.isFinishing || activity.isDestroyed) {
            release(activity); releaseTheme(activity); return
        }
        val decor = activity.window?.decorView ?: return
        if (!enabled()) {
            release(activity)
            if (applyThemeBottomBar(activity, decor)) return
            releaseTheme(activity)
            return
        }
        releaseTheme(activity) // Explicit liquid-glass setting takes precedence over ThemeClub artwork.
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
        lens.setIosStyle(LiquidGlassOptions.fromPreferences(prefs).bottomBarIos)
        lens.configure(panel.width,panel.height,density,night,lensLefts,lensRights,index)
        if(!refractionEnabled())binding.sampler?.clear(lens)
    }

    /** Exact LauncherUI bottom-tab class + four native children; preserves native listeners and labels. */
    private fun applyThemeBottomBar(activity: Activity, decor: View): Boolean {
        val snapshot = runCatching(theme).getOrNull() ?: return false
        val bar = findBar(decor) ?: return false
        if (launcherContext(bar) !== activity || bar.parent !is ViewGroup) return false
        val panel = runCatching { panelField.get(bar) as? LinearLayout }.getOrNull() ?: return false
        if (panel.parent !== bar || panel.childCount != 4) return false
        val index = (runCatching { currentIndex.invoke(bar) as? Int }.getOrNull())?.takeIf { it in 0..3 } ?: return false
        val night = (panel.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bg = themeBitmap(snapshot, "home_bottom_bg", night) ?: return false
        val names = arrayOf("first", "second", "third", "four")
        val icons = ArrayList<Pair<ImageView, android.graphics.Bitmap>>(4)
        for (slot in 0..3) {
            val image = uniqueTabIcon(panel.getChildAt(slot)) ?: return false
            val selected = themeBitmap(snapshot, "home_bottom_${names[slot]}${if (slot == index) "_select" else ""}", night)
                ?: return false
            icons += image to selected
        }
        if (!replaceThemeBar(bar, bg, snapshot.revision, night) ||
            icons.any { (view, bitmap) -> !replaceThemeIcon(view, bitmap, snapshot.revision, night) }) {
            releaseTheme(activity)
            return false
        }
        return true
    }

    private fun themeBitmap(snapshot: WechatThemeSnapshot, name: String, night: Boolean): android.graphics.Bitmap? {
        val dark = "${name}_dark.png"
        val light = "${name}.png"
        return (if (night) snapshot.surfaceAssets[dark] ?: snapshot.surfaceAssets[light]
            else snapshot.surfaceAssets[light] ?: snapshot.surfaceAssets[dark])?.takeIf { !it.isRecycled }
    }

    /** Each native tab must contain exactly one visible exact WeChat TabIconView. */
    private fun uniqueTabIcon(root: View): ImageView? {
        var found: ImageView? = null
        var visited = 0
        var ambiguous = false
        fun visit(node: View, depth: Int) {
            if (ambiguous || visited >= 64 || node.visibility != View.VISIBLE) return
            visited++
            if (node.javaClass === tabIconClass) {
                if (node is ImageView) { if (found == null) found = node else ambiguous = true }
                else ambiguous = true
                return
            }
            if (depth >= 8) return
            val group = node as? ViewGroup ?: return
            for (i in 0 until group.childCount) { visit(group.getChildAt(i), depth + 1); if (ambiguous || visited >= 64) break }
        }
        visit(root, 0)
        return found?.takeIf { !ambiguous && visited < 64 }
    }

    private fun replaceThemeBar(view: View, bitmap: android.graphics.Bitmap, revision: Long, night: Boolean): Boolean {
        val old = themeBars[view]
        if (old != null && old.revision == revision && old.night == night && old.applied.get() === view.background) return true
        restoreThemeBar(view)
        val original = view.background
        val state = original?.constantState
        if (original != null && state == null) return false
        val padding = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        val drawable = BitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        themeBars[view] = ThemeBarPaint(original, state, drawable, padding, revision, night)
        view.background = drawable
        view.setPadding(padding[0], padding[1], padding[2], padding[3])
        return true
    }

    private fun replaceThemeIcon(view: ImageView, bitmap: android.graphics.Bitmap, revision: Long, night: Boolean): Boolean {
        val old = themeIcons[view]
        if (old != null && old.revision == revision && old.bitmap === bitmap && old.night == night &&
            old.applied.get() === view.drawable) return runCatching { clearNativeTabBitmaps(view); true }.getOrDefault(false)
        restoreThemeIcon(view)
        val original = view.drawable
        val state = original?.constantState
        if (original != null && state == null) return false
        val applied = BitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        val nativeBitmaps = try { tabIconBitmapFields.map { it.get(view) as? Bitmap }.toTypedArray() }
            catch (_: Throwable) { return false }
        val saved = ThemeIconPaint(original, state, applied, view.imageTintList, view.imageTintMode,
            view.colorFilter, revision, bitmap, night, nativeBitmaps)
        return try {
            clearNativeTabBitmaps(view)
            view.imageTintList = null
            view.clearColorFilter()
            view.setImageBitmap(bitmap) // Match ThemeMuse's TabIconView rendering path.
            val actual = view.drawable ?: error("TabIconView did not retain bitmap drawable")
            themeIcons[view] = ThemeIconPaint(original, state, actual, saved.tint, saved.tintMode,
                saved.colorFilter, revision, bitmap, night, nativeBitmaps)
            true
        } catch (_: Throwable) {
            runCatching { restoreNativeTabBitmaps(view, nativeBitmaps) }
            runCatching { view.setImageDrawable(original ?: state?.newDrawable(view.resources)?.mutate()) }
            runCatching { view.imageTintList = saved.tint; view.imageTintMode = saved.tintMode; view.colorFilter = saved.colorFilter }
            false
        }
    }

    private fun clearNativeTabBitmaps(view: ImageView) {
        check(view.javaClass === tabIconClass)
        val previous = readNativeTabBitmaps(view)
        try {
            for (field in tabIconBitmapFields) field.set(view, null)
        } catch (error: Throwable) {
            runCatching { restoreNativeTabBitmaps(view, previous) }
            throw error
        }
    }

    private fun readNativeTabBitmaps(view: ImageView): Array<Bitmap?> {
        check(view.javaClass === tabIconClass)
        return tabIconBitmapFields.map { it.get(view) as? Bitmap }.toTypedArray()
    }

    private fun restoreNativeTabBitmaps(view: ImageView, bitmaps: Array<Bitmap?>) {
        check(view.javaClass === tabIconClass && bitmaps.size == tabIconBitmapFields.size)
        for (index in tabIconBitmapFields.indices) tabIconBitmapFields[index].set(view, bitmaps[index])
    }

    private fun restoreClearedNativeTabBitmaps(view: ImageView, bitmaps: Array<Bitmap?>) {
        check(view.javaClass === tabIconClass && bitmaps.size == tabIconBitmapFields.size)
        for (index in tabIconBitmapFields.indices) {
            if (tabIconBitmapFields[index].get(view) == null) tabIconBitmapFields[index].set(view, bitmaps[index])
        }
    }

    private fun restoreThemeBar(view: View) {
        val saved = themeBars.remove(view) ?: return
        if (view.background === saved.applied.get()) {
            view.background = saved.original.get() ?: saved.state?.newDrawable(view.resources)?.mutate()
            view.setPadding(saved.padding[0], saved.padding[1], saved.padding[2], saved.padding[3])
        }
    }

    private fun restoreThemeIcon(view: ImageView) {
        val saved = themeIcons.remove(view) ?: return
        if (view.drawable === saved.applied.get()) {
            view.setImageDrawable(saved.original.get() ?: saved.state?.newDrawable(view.resources)?.mutate())
            view.imageTintList = saved.tint
            view.imageTintMode = saved.tintMode
            view.colorFilter = saved.colorFilter
        }
        runCatching { restoreClearedNativeTabBitmaps(view, saved.nativeBitmaps) }
    }

    private fun releaseTheme(activity: Activity) {
        val decor = activity.window?.decorView ?: return
        for (view in themeIcons.keys.toList()) if (within(view, decor)) restoreThemeIcon(view)
        for (view in themeBars.keys.toList()) if (within(view, decor)) restoreThemeBar(view)
    }

    /** Ask the already-installed theme supplier to reapply current selected-tab assets. */
    fun refreshVisible() = post("theme_refresh") { for (activity in launchers.keys.toList()) refresh(activity) }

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
        private const val TAB_ICON_CLASS = "com.tencent.mm.ui.TabIconView"
        private const val BOTTOM_TAB_ID = 0x7f0a3dd1
    }
}
