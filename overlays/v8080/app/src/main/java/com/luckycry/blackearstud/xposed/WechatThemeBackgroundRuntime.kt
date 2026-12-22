package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.LayoutInflater
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TableLayout
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.graphics.drawable.GradientDrawable
import com.luckycry.blackearstud.core.TaskbarShadeGate
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Four exact Launcher tabs. Idle content layers reveal the theme; native input/feedback stays native. */
internal class WechatThemeBackgroundRuntime(
    private val api: XposedInterface,
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Page(val key: String, val root: WeakReference<View>, val actual: Boolean = false)
    private data class Changed(val before: WeakReference<Drawable>, val state: Drawable.ConstantState?,
        val applied: WeakReference<Drawable>, val revision: Long, val night: Boolean = false, var recolored: Int? = null)
    private data class StatusBarChanged(
        val originalColor: Int, var appliedColor: Int,
        val originalFlags: Int, var appliedFlags: Int,
        val originalUiVisibility: Int, var appliedUiVisibility: Int,
        val originalAppearance: Int?, var appliedAppearance: Int?
    )
    private class TopIconChanged(original: Drawable?, val state: Drawable.ConstantState?, applied: Drawable,
        val revision: Long, val night: Boolean) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }
    private val pages = WeakHashMap<Any, Page>() // Values do not retain fragments/activities.
    private val changed = WeakHashMap<View, Changed>()
    private val statusBars = WeakHashMap<Window, StatusBarChanged>()
    private val topIcons = WeakHashMap<ImageView, TopIconChanged>()
    private val topChromeRetries = WeakHashMap<Any, Long>()
    private val topChromeTargets = WeakHashMap<Window, WeakReference<View>>()
    private val insetChromeTargets = WeakHashMap<Window, WeakReference<View>>()
    private val chatTopChromeTargets = WeakHashMap<View, Boolean>()
    private val activeActivities = WeakHashMap<Activity, Boolean>()
    private val focusListeners = WeakHashMap<View, Boolean>()
    private var activityCallbacks: Application.ActivityLifecycleCallbacks? = null
    private data class ContactScan(val revision: Long, val atMillis: Long)
    private val contactScans = WeakHashMap<View, ContactScan>()
    private val ownedRows = WeakHashMap<View, WeakReference<View>>()
    // Discover keeps its inner content root; its bounce fill is a sibling outside
    // that subtree, so track this owned role separately without retaining a View.
    private val bounceSurfaces = WeakHashMap<Any, WeakReference<View>>()
    private data class MainReturn(val controller: WeakReference<Any>, val callback: WeakReference<Any>,
        val list: WeakReference<ViewGroup>)
    private data class TaskbarShadeState(val owner: WeakReference<Any>, val dynamic: WeakReference<View>,
        val gradient: WeakReference<View>, val bottom: WeakReference<View>, var dynamicAlpha: Float,
        var gradientAlpha: Float, var bottomAlpha: Float, var gated: Boolean = false)
    private data class TaskbarPanelShadeState(val owner: WeakReference<Any>, val background: WeakReference<View>,
        var nativeAlpha: Float)
    private data class TaskbarShadeApi(val progress: java.lang.reflect.Method,
        val panelProgress: java.lang.reflect.Method, val bottomClass: Class<*>,
        val bottomField: java.lang.reflect.Field, val desktopClass: Class<*>,
        val desktopContainer: java.lang.reflect.Method, val desktopBackgroundField: java.lang.reflect.Field)
    private val mainReturns = WeakHashMap<Any, MainReturn>()
    private val taskbarShadeStates = WeakHashMap<View, TaskbarShadeState>()
    private val taskbarPanelShadeStates = WeakHashMap<View, TaskbarPanelShadeState>()
    private val taskbarShadeFullOffsets = WeakHashMap<View, Int>()
    private var taskbarShadeApi: TaskbarShadeApi? = null
    private lateinit var mainReturnApi: MainReturnApi

    private class MainReturnApi(loader: ClassLoader, mainPage: Class<*>, classicList: Class<*>) {
        val controller = loader.loadClass("com.tencent.mm.plugin.taskbar.ui.b0")
        val taskbar = loader.loadClass("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")
        val dynamic = loader.loadClass("com.tencent.mm.plugin.multitask.ui.bg.DynamicBgContainer")
        val gradient = loader.loadClass("com.tencent.mm.dynamicbackground.view.GradientColorBackgroundView")
        val delayed = loader.loadClass("com.tencent.mm.plugin.taskbar.ui.o0")
        private fun field(owner: Class<*>, name: String, expected: Class<*>) =
            owner.getDeclaredField(name).apply { check(type == expected); isAccessible = true }
        val listTaskbar = field(classicList, "i", loader.loadClass("com.tencent.mm.plugin.taskbar.ui.s"))
        val pageDynamic = field(mainPage, "r", View::class.java)
        val pageGradient = field(mainPage, "s", View::class.java)
        val taskbarController = field(taskbar, "d", controller)
        val taskbarDynamic = field(taskbar, "f", dynamic)
        val taskbarGradient = field(taskbar, "g", gradient)
        val controllerTaskbar = field(controller, "g", taskbar)
        val controllerDynamic = field(controller, "s", dynamic)
        val controllerGradient = field(controller, "w", View::class.java)
        val callback = field(controller, "B", Runnable::class.java)
        val closingMode = field(controller, "I", Boolean::class.javaPrimitiveType!!)
        val enabled = field(controller, "Q", Boolean::class.javaPrimitiveType!!)
        val opening = field(controller, "R", Boolean::class.javaPrimitiveType!!)
        val stopped = field(controller, "u", Boolean::class.javaPrimitiveType!!)
        val closedBottom = field(controller, "n", Int::class.javaPrimitiveType!!)
        val fullOffset = field(controller, "U", Int::class.javaPrimitiveType!!)
        val currentOffset = controller.getDeclaredMethod(CURRENT_OFFSET_METHOD).apply {
            check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        val shadeBackground = controller.getDeclaredMethod(SHADE_BACKGROUND_CALLBACK,
            Float::class.javaPrimitiveType).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        val shadeColor = controller.getDeclaredMethod(SHADE_COLOR_CALLBACK,
            Float::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        val close = controller.getDeclaredMethod("n", Boolean::class.javaPrimitiveType).apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
        }
        val headerVisible = controller.getDeclaredMethod("k").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val hide = controller.getDeclaredMethod("i").apply { check(returnType == Void.TYPE) }
    }
    private data class ListBinding(val owner: WeakReference<Any>, val root: WeakReference<View>, val key: String,
        val observer: WeakReference<ViewTreeObserver>, val listener: ViewTreeObserver.OnPreDrawListener,
        val drawListener: ViewTreeObserver.OnDrawListener?)
    private val lists = WeakHashMap<ViewGroup, ListBinding>()
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private val counters = ConcurrentHashMap<String, AtomicInteger>()
    private val contexts = ConcurrentHashMap<String, String>()
    private val errors = ConcurrentHashMap<String, String>()
    private val installed = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var fragment: Class<*>
    private lateinit var launcher: Class<*>
    private lateinit var getContext: java.lang.reflect.Method
    private lateinit var getView: java.lang.reflect.Method
    private lateinit var prefAdapter: java.lang.reflect.Field
    private lateinit var prefBase: Class<*>
    private lateinit var mainController: java.lang.reflect.Field
    private lateinit var mainList: java.lang.reflect.Method
    private lateinit var classicList: Class<*>
    private lateinit var recyclerList: Class<*>
    private lateinit var meCover: java.lang.reflect.Field
    private lateinit var meContainer: java.lang.reflect.Field
    private lateinit var accountPreference: Class<*>
    private lateinit var findPreference: java.lang.reflect.Method
    private lateinit var accountRoot: java.lang.reflect.Field
    private lateinit var accountTop: java.lang.reflect.Field
    private lateinit var accountBottom: java.lang.reflect.Field
    private lateinit var contactEntrance: Class<*>
    private lateinit var entranceRoot: java.lang.reflect.Field
    private lateinit var entrancePanel: java.lang.reflect.Field
    private lateinit var newFriendEntrance: Class<*>
    private lateinit var newFriendRoot: java.lang.reflect.Field
    private lateinit var newFriendPanel: java.lang.reflect.Field
    private lateinit var bizEntrance: Class<*>
    private lateinit var bizRoot: java.lang.reflect.Field
    private lateinit var bizPanel: java.lang.reflect.Field
    private lateinit var bizTextArea: java.lang.reflect.Field
    private lateinit var enterpriseEntrance: Class<*>
    private lateinit var enterprisePanel: java.lang.reflect.Field
    private lateinit var enterpriseItem: Class<*>
    private lateinit var contactCount: Class<*>
    private lateinit var countPanel: java.lang.reflect.Field
    private lateinit var getBounce: java.lang.reflect.Method
    private lateinit var bounceView: Class<*>
    private lateinit var bounceSurface: java.lang.reflect.Field
    private lateinit var bounceContent: java.lang.reflect.Field
    private lateinit var bounceHolder: java.lang.reflect.Field
    private lateinit var bounceDirection: java.lang.reflect.Field
    private lateinit var bouncePullUpBackground: java.lang.reflect.Field
    private lateinit var bouncePullUpFallback: java.lang.reflect.Field
    private lateinit var bouncePullDownBackground: java.lang.reflect.Field
    private lateinit var bouncePullDownFallback: java.lang.reflect.Field
    private lateinit var nestedScroll: Class<*>

    @Synchronized fun install(loader: ClassLoader) {
        fragment = loader.loadClass("com.tencent.mm.ui.MMFragment")
        launcher = loader.loadClass("com.tencent.mm.ui.LauncherUI")
        getContext = fragment.getDeclaredMethod("getContext").apply { check(returnType == Activity::class.java) }
        getView = loader.loadClass("androidx.fragment.app.Fragment").getDeclaredMethod("getView").apply { check(returnType == View::class.java) }
        prefBase = loader.loadClass("com.tencent.mm.ui.base.preference.MMPreferenceFragment")
        val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0")
        prefAdapter = prefBase.getDeclaredField("d").apply { check(type == adapter); isAccessible = true }
        val controller = loader.loadClass("com.tencent.mm.ui.conversation.a6")
        mainController = loader.loadClass("com.tencent.mm.ui.conversation.MainUI").getDeclaredField("o").apply {
            check(type == controller); isAccessible = true
        }
        mainList = controller.getDeclaredMethod("q").apply { check(returnType == View::class.java && !Modifier.isStatic(modifiers)) }
        classicList = loader.loadClass("com.tencent.mm.ui.conversation.ConversationListView")
        recyclerList = loader.loadClass("com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView")
        val mePage = loader.loadClass("com.tencent.mm.ui.MoreTabUI")
        meCover = mePage.getDeclaredField("y").apply { check(type == View::class.java); isAccessible = true }
        meContainer = mePage.getDeclaredField("w").apply { check(type == RelativeLayout::class.java); isAccessible = true }
        accountPreference = loader.loadClass("com.tencent.mm.pluginsdk.ui.preference.AccountInfoPreference")
        findPreference = adapter.getDeclaredMethod("h", String::class.java).apply {
            check(returnType.name == "com.tencent.mm.ui.base.preference.Preference" && !Modifier.isStatic(modifiers))
        }
        accountRoot = accountPreference.getDeclaredField("Q").apply { check(type == View::class.java); isAccessible = true }
        accountTop = accountPreference.getDeclaredField("M").apply { check(type == View::class.java); isAccessible = true }
        accountBottom = accountPreference.getDeclaredField("N").apply { check(type == View::class.java); isAccessible = true }
        contactEntrance = loader.loadClass("com.tencent.mm.ui.contact.g0")
        entranceRoot = contactEntrance.getDeclaredField("e").apply { check(type == View::class.java); isAccessible = true }
        entrancePanel = contactEntrance.getDeclaredField("f").apply { check(type == View::class.java); isAccessible = true }
        newFriendEntrance = loader.loadClass("com.tencent.mm.ui.contact.d4")
        newFriendRoot = newFriendEntrance.getDeclaredField("e").apply { check(type == View::class.java); isAccessible = true }
        newFriendPanel = newFriendEntrance.getDeclaredField("f").apply { check(type == View::class.java); isAccessible = true }
        bizEntrance = loader.loadClass("com.tencent.mm.ui.contact.BizContactEntranceView")
        bizRoot = bizEntrance.getDeclaredField("e").apply { check(type == View::class.java); isAccessible = true }
        bizPanel = bizEntrance.getDeclaredField("f").apply { check(type == View::class.java); isAccessible = true }
        bizTextArea = bizEntrance.getDeclaredField("h").apply { check(type == LinearLayout::class.java); isAccessible = true }
        enterpriseEntrance = loader.loadClass("com.tencent.mm.ui.contact.t3")
        enterprisePanel = enterpriseEntrance.getDeclaredField("e").apply { check(type == LinearLayout::class.java); isAccessible = true }
        enterpriseItem = loader.loadClass("com.tencent.mm.ui.contact.m8")
        contactCount = loader.loadClass("com.tencent.mm.ui.contact.ContactCountView")
        countPanel = contactCount.getDeclaredField("d").apply { check(type == View::class.java); isAccessible = true }
        getBounce = fragment.getDeclaredMethod("getBounceView").apply {
            check(returnType.name == "cv5.k" && !Modifier.isStatic(modifiers))
        }
        val bounceBase = loader.loadClass("com.tencent.mm.ui.widget.pulldown.WeUIBounceViewV2")
        bounceView = loader.loadClass("com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView")
        nestedScroll = loader.loadClass("androidx.core.widget.NestedScrollView")
        bounceSurface = bounceBase.getDeclaredField("G").apply { check(type == View::class.java); isAccessible = true }
        bounceContent = bounceBase.getDeclaredField("H").apply { check(type == View::class.java); isAccessible = true }
        bounceHolder = bounceBase.getDeclaredField("I").apply { check(type == FrameLayout::class.java); isAccessible = true }
        bounceDirection = bounceBase.getDeclaredField("N").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        bouncePullUpBackground = bounceBase.getDeclaredField("J").apply { check(type == Drawable::class.java); isAccessible = true }
        bouncePullDownBackground = bounceBase.getDeclaredField("K").apply { check(type == Drawable::class.java); isAccessible = true }
        bouncePullUpFallback = bounceBase.getDeclaredField("L").apply { check(type == Drawable::class.java); isAccessible = true }
        bouncePullDownFallback = bounceBase.getDeclaredField("M").apply { check(type == Drawable::class.java); isAccessible = true }
        for ((name, key) in TARGETS) {
            val owner = loader.loadClass(name)
            // Discover inherits this one method; all other roots are explicitly declared.
            val declaring = if (key == "discover") prefBase else owner
            installHook("root_$key", declaring.getDeclaredMethod("getLayoutView")) { chain ->
                signal("root_$key")
                val result = chain.proceed()
                if (mainThread() && chain.thisObject?.javaClass == owner && result is View) safe("root_$key") {
                    if (inLauncher(chain.thisObject!!)) {
                        val existing = pages[chain.thisObject!!]
                        val registered = existing?.root?.get()
                        if (registered === result || (existing?.actual == true && registered != null && within(result, registered))) {
                            // A later layout getter must not remove an authoritative
                            // framework root and restore its wallpaper away.
                            signal("root_retained_$key")
                        } else {
                            removePage(chain.thisObject!!)
                            pages[chain.thisObject!!] = Page(key, WeakReference(result))
                            applyPage(chain.thisObject!!)
                        }
                    }
                }
                result
            }
            // Exact per-tab creation stage is after native initialization can overwrite backgrounds.
            val created = if (key == "main" || key == "contacts") "u0" else "onActivityCreated"
            installHook("created_$key", owner.getDeclaredMethod(created, Bundle::class.java)) { chain ->
                signal("created_$key")
                val result = chain.proceed()
                if (mainThread() && chain.thisObject?.javaClass == owner) safe("created_$key") { applyPage(chain.thisObject!!) }
                result
            }
        }
        // The chat HeaderComponent configures the same exact `ef` toolbar wrapper
        // after its native action-bar setup. Run after that setup so its gray fill
        // cannot replace the selected ThemeClub top artwork.
        val chatHeader = loader.loadClass("com.tencent.mm.ui.chatting.component.rg")
        val chatHeaderContainer = chatHeader.getDeclaredField("n").apply {
            check(type.name == "androidx.appcompat.widget.ActionBarContainer"); isAccessible = true
        }
        val chatHeaderSetup = chatHeader.getDeclaredMethod("F0").apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
        }
        installHook("chat_header", chatHeaderSetup) { chain ->
            val result = chain.proceed()
            val component = chain.thisObject
            if (mainThread() && component != null && chatHeader.isInstance(component)) safe("chat_header") {
                val container = chatHeaderContainer.get(component) as? ViewGroup ?: return@safe
                val id = runCatching { container.resources.getIdentifier("ef", "id", "com.tencent.mm") }.getOrDefault(0)
                if (id == 0) { signal("chat_top_resource_missing"); return@safe }
                val target = runCatching { container.findViewById<View>(id) }.getOrNull()
                if (target == null) { signal("chat_top_target_missing"); return@safe }
                chatTopChromeTargets[target] = true
                applyChatHeaderSurface(target)
            }
            result
        }
        // MMFragment.onCreateView returns the controller content/swipe wrapper, not
        // necessarily getLayoutView's inner child. Keep the already working Discover
        // path untouched; use this authoritative framework-facing result for the other three.
        val createView = fragment.getDeclaredMethod("onCreateView", LayoutInflater::class.java, ViewGroup::class.java, Bundle::class.java)
        check(createView.returnType == View::class.java && !Modifier.isStatic(createView.modifiers))
        installHook("actual_root", createView) { chain ->
            val result = chain.proceed()
            val owner = chain.thisObject
            val key = target(owner)
            if (mainThread() && key != null && key != "discover" && result is View && owner != null) safe("actual_root_$key") {
                signal("actual_root_$key")
                if (inLauncher(owner)) {
                    removePage(owner)
                    pages[owner] = Page(key, WeakReference(result), actual = true)
                    applyPage(owner)
                }
            }
            result
        }
        // All four inherit/invoke these lifecycle methods; exact receiver guard excludes every other screen.
        installHook("resume", fragment.getDeclaredMethod("onResume")) { chain ->
            val result = chain.proceed()
            if (mainThread() && target(chain.thisObject) != null) safe("resume") { applyPage(chain.thisObject!!) }
            result
        }
        installHook("destroy", fragment.getDeclaredMethod("onDestroyView")) { chain ->
            try { chain.proceed() } finally {
                if (mainThread() && target(chain.thisObject) != null) safe("destroy") { removePage(chain.thisObject!!) }
            }
        }
        // Native c() changes the full-size sibling backing surface by bounce
        // direction. Run native exactly once, then correct only registered roles.
        val offset = bounceView.getDeclaredMethod("c", View::class.java, Int::class.javaPrimitiveType)
        check(offset.returnType == Void.TYPE && !Modifier.isStatic(offset.modifiers))
        installHook("bounce_offset", offset) { chain ->
            val result = chain.proceed()
            val receiver = chain.thisObject
            if (mainThread() && receiver?.javaClass == bounceView) safe("bounce_offset") {
                for ((list, binding) in lists) {
                    val owner = binding.owner.get() ?: continue
                    val root = binding.root.get() ?: continue
                    if (pages[owner]?.root?.get() !== root || !inLauncher(owner) ||
                        !within(list, root) || resolveList(owner, root, binding.key) !== list) continue
                    val current = snapshot(binding.key) ?: continue
                    clearBounceSurface(owner, root, list, binding.key, current.revision, receiver)
                }
            }
            result
        }
        mainReturnApi = MainReturnApi(loader, loader.loadClass("com.tencent.mm.ui.conversation.MainUI"), classicList)
        installTaskbarShadeHook(loader)
        installHook("main_return", mainReturnApi.close) { chain ->
            val result = chain.proceed() // Preserve the original close, animation and 500ms fallback.
            val receiver = chain.thisObject
            if (mainThread() && receiver?.javaClass == mainReturnApi.controller) safe("main_return") {
                for ((list, binding) in lists) {
                    if (binding.key != "main") continue
                    val owner = binding.owner.get() ?: continue
                    val root = binding.root.get() ?: continue
                    if (mainReturnController(owner, root, list) !== receiver) continue
                    mainReturns.remove(owner)
                    if (snapshot("main") == null) continue
                    val callback = mainReturnApi.callback.get(receiver) ?: continue
                    if (callback.javaClass != mainReturnApi.delayed ||
                        !mainReturnApi.closingMode.getBoolean(receiver) || !mainReturnApi.enabled.getBoolean(receiver) ||
                        mainReturnApi.opening.getBoolean(receiver) || mainReturnApi.stopped.getBoolean(receiver)) continue
                    mainReturns[owner] = MainReturn(WeakReference(receiver), WeakReference(callback), WeakReference(list))
                    signal("main_return_pending")
                    finishMainReturn(owner, root, list)
                }
            }
            result
        }
        val rows = adapter.getDeclaredMethod("getView", Int::class.javaPrimitiveType, View::class.java, ViewGroup::class.java)
        check(rows.returnType == View::class.java && !Modifier.isStatic(rows.modifiers))
        installHook("preference_row", rows) { chain ->
            val recycled = chain.args.getOrNull(1) as? View
            if (mainThread() && recycled != null && ownedRows.containsKey(recycled)) safe("row_restore") { restoreRow(recycled) }
            val result = chain.proceed() // Preserve native result and failure, never replay.
            if (mainThread() && result is View) safe("row") {
                val parent = chain.args.getOrNull(2) as? View
                val page = pages.entries.firstOrNull { (owner, page) ->
                    page.key in setOf("discover", "me") && inLauncher(owner) &&
                        page.root.get()?.findViewById<View>(android.R.id.list) === parent &&
                        prefBase.isInstance(owner) && prefAdapter.get(owner) === chain.thisObject
                }
                if (page != null && snapshot(page.value.key) != null && parent != null) {
                    ownedRows[result] = WeakReference(parent)
                    // Exact content layers set by g0.getView. Private selector copies keep active feedback.
                    clearSurface(result)
                    (result.findViewById<View>(0x7f0a164d) as? ViewGroup)?.let { container ->
                        clearSurface(container, allowPanelTexture = true)
                        (container.findViewById<View>(0x7f0a163a) as? ViewGroup)?.let { clearSurface(it, allowPanelTexture = true) }
                        (container.findViewById<View>(0x7f0a69fb) as? ViewGroup)?.let { clearSurface(it, allowPanelTexture = true) }
                    }
                }
            }
            result
        }
    }

    /** Module manager may request local refresh after import/disable; no network or storage operations. */
    fun refreshVisible() {
        if (!mainThread()) {
            safe("post") { main.post { safe("refresh") { refreshVisible() } } }
            return
        }
        if (snapshot("main") == null) restoreTaskbarShades()
        for (owner in pages.keys.toList()) safe("refresh") { applyPage(owner) }
        for (view in chatTopChromeTargets.keys.toList()) safe("chat_top_refresh") {
            val activity = activityFor(view)
            if (activity != null && activeActivities[activity] == true) applyChatHeaderSurface(view)
        }
        if (runCatching(theme).getOrNull() == null) {
            val windows = statusBars.keys.toList() + insetChromeTargets.keys.toList() + topChromeTargets.keys.toList()
            for (window in windows.distinct()) restoreWindow(window)
            for (view in changed.keys.toList()) restore(view)
            for (view in topIcons.keys.toList()) restoreTopIcon(view)
            restoreStatusBars()
            ownedRows.clear()
            bounceSurfaces.clear()
            mainReturns.clear()
            topChromeTargets.clear()
        }
    }

    private fun target(owner: Any?): String? = owner?.javaClass?.name?.let(TARGETS::get)
    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private fun inLauncher(owner: Any): Boolean {
        val context = getContext.invoke(owner)
        target(owner)?.let { contexts[it] = typeName(context) }
        return launcher.isInstance(context)
    }
    private fun snapshot(key: String): WechatThemeSnapshot? = theme()?.takeIf { it.backgrounds[key]?.isRecycled == false }
    private fun applyPage(owner: Any) {
        val key = target(owner) ?: return
        if (!inLauncher(owner)) { removePage(owner); return }
        val page = pages[owner] ?: (getView.invoke(owner) as? View)?.let { Page(key, WeakReference(it)).also { pages[owner] = it } } ?: return
        val root = page.root.get() ?: return
        signal("apply_$key")
        val current = snapshot(key)
        if (current == null) {
            mainReturns.remove(owner)
            for ((list, binding) in lists.entries.toList()) if (binding.owner.get() === owner) stopObserving(list)
            restoreBounce(owner)
            restoreTree(root); return
        }
        ensureBackdrop(root, key, current)
        applyLauncherChrome(owner, current)
        scheduleLauncherChromeRetry(owner, current.revision)
        // Native exact list identity per pinned layout; no descendant walk or all-view clearing.
        if (key == "me") clearMeCover(owner, root, current.revision)
        val list = resolveList(owner, root, key)
        if (list == null) signal("missing_list_$key")
        for ((oldList, binding) in lists.entries.toList()) if (binding.owner.get() === owner && oldList !== list) {
            stopObserving(oldList); restoreTree(oldList); restoreBounce(owner); mainReturns.remove(owner)
        }
        if (list != null) {
            clearSurface(list, current.revision, allowPanelTexture = true)
            // Only the parent chain of this verified list, never all descendants or app windows.
            var parent = list.parent as? View
            var depth = 0
            while (parent != null && parent !== root && depth++ < 8) {
                clearSurface(parent, current.revision, allowPanelTexture = true)
                parent = parent.parent as? View
            }
            if (list is ViewGroup) { observeList(owner, root, key, list); scanRows(list) }
        }
        root.invalidate()
    }

    /** Launcher ActionBar children may be attached after fragment lifecycle callbacks. */
    private fun scheduleLauncherChromeRetry(owner: Any, revision: Long) {
        if (target(owner) == null || !inLauncher(owner)) return
        val page = pages[owner] ?: return
        val root = page.root.get() ?: return
        val token = (topChromeRetries[owner] ?: 0L) + 1L
        topChromeRetries[owner] = token
        val weakOwner = WeakReference(owner)
        val weakRoot = WeakReference(root)
        for (delay in TOP_CHROME_RETRY_DELAYS_MS) main.postDelayed({
            val liveOwner = weakOwner.get() ?: return@postDelayed
            val liveRoot = weakRoot.get() ?: return@postDelayed
            if (topChromeRetries[liveOwner] != token || pages[liveOwner]?.root?.get() !== liveRoot ||
                !inLauncher(liveOwner)) return@postDelayed
            val current = runCatching(theme).getOrNull() ?: return@postDelayed
            if (current.revision != revision) return@postDelayed
            safe("top_chrome_retry") { applyLauncherChrome(liveOwner, current) }
        }, delay)
    }
    private fun ensureBackdrop(root: View, key: String, current: WechatThemeSnapshot) {
        val night = root.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val old = changed[root]
        if (old != null && root.background === old.applied.get() && old.revision == current.revision && old.night == night) return
        restore(root)
        val bitmap = if (night) current.backgroundsDark[key] ?: current.backgrounds.getValue(key)
            else current.backgrounds[key] ?: current.backgroundsDark.getValue(key)
        replace(root, BitmapDrawable(root.resources, bitmap), current.revision, night)
        signal("backdrop_applied_$key")
    }

    /** Launcher-only chrome from ThemeClub artwork; chat/child activities are never traversed. */
    private fun applyLauncherChrome(owner: Any, current: WechatThemeSnapshot) {
        val activity = runCatching { getContext.invoke(owner) as? Activity }.getOrNull() ?: return
        if (activity.javaClass !== launcher || !inLauncher(owner)) return
        val window = activity.window ?: return
        ensureActivityCallbacks(activity)
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val top = if (night) current.surfaceAssets["home_top_bg_dark.png"] ?: current.surfaceAssets["home_top_bg.png"]
            else current.surfaceAssets["home_top_bg.png"] ?: current.surfaceAssets["home_top_bg_dark.png"]
        val validTop = top?.takeUnless { it.isRecycled }
        val decor = window.decorView
        val bar = findUniqueActionBar(decor)
        // ThemeMuse paints home_top_bg on LauncherUI's `ef` toolbar view. `el` is
        // a separate layout view used for top padding, not the visible toolbar.
        // Keep the framework fallback only for host builds that omit the exact id.
        val exactTopId = runCatching { decor.resources.getIdentifier("ef", "id", "com.tencent.mm") }.getOrDefault(0)
        val topSurface = findResourceView(decor, "ef") ?: if (exactTopId == 0) bar else null
        val previousTop = topChromeTargets[window]?.get()
        if (previousTop !== topSurface) {
            previousTop?.let(::restore)
            if (topSurface == null) topChromeTargets.remove(window)
        }
        if (topSurface != null) {
            if (validTop != null) {
                val previous = changed[topSurface]
                if (previous == null || previous.revision != current.revision || previous.night != night || !stillApplied(topSurface, previous)) {
                    if (previous != null) restore(topSurface)
                    replace(topSurface, BitmapDrawable(topSurface.resources, validTop), current.revision, night)
                }
                topChromeTargets[window] = WeakReference(topSurface)
            } else {
                restore(topSurface)
                topChromeTargets.remove(window)
            }
        }
        val windowActive = activeActivities[activity] == true || decor.hasWindowFocus()
        if (windowActive) {
            if (activeActivities[activity] != true) activeActivities[activity] = true
            applyInsetChrome(window, validTop, current.revision, night, topSurface)
        } else restoreInsetChrome(window)
        if (bar != null) {
            if (validTop != null) applyTopIcons(bar, current, night)
            else restoreTopIconsWithin(bar)
        }
        if (validTop == null) {
            restoreInsetChrome(window)
            restoreStatusBar(window)
            return
        }
        if (windowActive) applyStatusBar(window, validTop) else restoreStatusBar(window)
    }

    /** Match ThemeMuse's Activity.findViewById lookup for an exact host resource entry. */
    private fun findResourceView(root: View, entry: String): View? {
        val id = runCatching { root.resources.getIdentifier(entry, "id", "com.tencent.mm") }.getOrDefault(0)
        if (id == 0) return null
        return runCatching { root.findViewById<View>(id) }.getOrNull()
    }

    private fun applyChatHeaderSurface(view: View) {
        val current = runCatching(theme).getOrNull()
        val night = view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val top = if (night) current?.surfaceAssets?.get("home_top_bg_dark.png") ?: current?.surfaceAssets?.get("home_top_bg.png")
            else current?.surfaceAssets?.get("home_top_bg.png") ?: current?.surfaceAssets?.get("home_top_bg_dark.png")
        val activity = activityFor(view)
        val window = activity?.window
        if (activity != null) ensureActivityCallbacks(activity)
        if (current == null || top == null || top.isRecycled) {
            restore(view)
            if (window != null) { restoreInsetChrome(window); restoreStatusBar(window) }
            return
        }
        val previous = changed[view]
        if (previous == null || previous.revision != current.revision || previous.night != night || !stillApplied(view, previous)) {
            if (previous != null) restore(view)
            replace(view, BitmapDrawable(view.resources, top), current.revision, night)
        }
        if (window != null && (activity?.let { activeActivities[it] == true } == true || window.decorView.hasWindowFocus())) {
            if (activity != null && activeActivities[activity] != true) activeActivities[activity] = true
            applyInsetChrome(window, top, current.revision, night, view)
            applyStatusBar(window, top)
        }
        if (changed[view]?.applied?.get()?.let { view.background === it } == true) signal("chat_top_surface_applied")
        else signal("chat_top_surface_unrestorable")
    }

    /** Find the Activity behind a themed view without retaining its Context chain. */
    private fun activityFor(view: View): Activity? {
        var context: Context? = view.context
        repeat(8) {
            when (context) {
                is Activity -> return context
                is ContextWrapper -> {
                    val base = context.baseContext
                    if (base === context) return null
                    context = base
                }
                else -> return null
            }
        }
        return null
    }

    /** Re-apply after WeChat's Activity resume/focus code reconfigures the system bars. */
    private fun ensureActivityCallbacks(activity: Activity) {
        if (activityCallbacks == null) {
            val callbacks = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
                override fun onActivityStarted(a: Activity) = Unit
                override fun onActivityResumed(a: Activity) {
                    if (a.javaClass === launcher || chatTopChromeTargets.keys.any { activityFor(it) === a }) {
                        activeActivities[a] = true
                        scheduleActivityReapply(a)
                    }
                }
                override fun onActivityPaused(a: Activity) {
                    activeActivities.remove(a)
                    restoreWindow(a.window)
                    for (view in chatTopChromeTargets.keys.toList()) {
                        if (activityFor(view) === a) restore(view)
                    }
                }
                override fun onActivityStopped(a: Activity) = Unit
                override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
                override fun onActivityDestroyed(a: Activity) {
                    activeActivities.remove(a)
                    restoreWindow(a.window)
                    for (view in chatTopChromeTargets.keys.toList()) {
                        if (activityFor(view) === a) {
                            restore(view)
                            chatTopChromeTargets.remove(view)
                        }
                    }
                }
            }
            activity.application.registerActivityLifecycleCallbacks(callbacks)
            activityCallbacks = callbacks
        }
        val decor = activity.window.decorView
        if (decor.hasWindowFocus() && activeActivities.put(activity, true) != true) {
            scheduleActivityReapply(activity)
        }
        if (focusListeners.put(decor, true) == null) {
            val weakActivity = WeakReference(activity)
            decor.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
                val live = weakActivity.get() ?: return@addOnWindowFocusChangeListener
                if (focused && live.window.decorView.hasWindowFocus()) {
                    activeActivities[live] = true
                    scheduleActivityReapply(live)
                }
            }
        }
    }

    private fun scheduleActivityReapply(activity: Activity) {
        val weak = WeakReference(activity)
        for (delay in TOP_CHROME_RETRY_DELAYS_MS) main.postDelayed({
            val live = weak.get() ?: return@postDelayed
            if (activeActivities[live] != true) return@postDelayed
            safe("activity_reapply") { reapplyActivity(live) }
        }, delay)
    }

    private fun reapplyActivity(activity: Activity) {
        if (activity.javaClass === launcher) {
            for (owner in pages.keys.toList()) {
                if (runCatching { getContext.invoke(owner) === activity }.getOrDefault(false)) applyPage(owner)
            }
        }
        for (view in chatTopChromeTargets.keys.toList()) {
            if (activityFor(view) === activity) applyChatHeaderSurface(view)
        }
    }

    private fun restoreWindow(window: Window) {
        restoreInsetChrome(window)
        topChromeTargets.remove(window)?.get()?.let(::restore)
        restoreStatusBar(window)
    }

    /**
     * LauncherUI/Chatting keep a separate, exact `og9` top-inset surface above
     * the toolbar.  Painting only `ef` leaves the system-inset strip native
     * (the white band seen in the device capture).  Use the same artwork, top
     * aligned and horizontally fitted, and keep the original drawable in the
     * normal Changed ledger so disable/rotation restores it.
     */
    private fun applyInsetChrome(window: Window, top: android.graphics.Bitmap?, revision: Long,
        night: Boolean, excluded: View?) {
        if (top == null || top.isRecycled) {
            restoreInsetChrome(window)
            return
        }
        val surface = findResourceView(window.decorView, "og9")?.takeIf { it !== excluded }
        val previous = insetChromeTargets[window]?.get()
        if (surface == null) {
            previous?.let(::restore)
            insetChromeTargets.remove(window)
            signal("status_inset_og9_missing")
            return
        }
        if (previous !== surface) {
            previous?.let(::restore)
            insetChromeTargets.remove(window)
        }
        signal("status_inset_og9_found")
        val change = changed[surface]
        if (change == null || change.revision != revision || change.night != night || !stillApplied(surface, change)) {
            if (change != null) restore(surface)
            applyInsetBackground(surface, top, revision, night)
        }
        insetChromeTargets[window] = WeakReference(surface)
    }

    private fun applyInsetBackground(surface: View, top: android.graphics.Bitmap, revision: Long, night: Boolean) {
        val change = changed[surface]
        if (change != null && change.revision == revision && change.night == night && stillApplied(surface, change)) return
        if (change != null) restore(surface)
        val drawable = BitmapDrawable(surface.resources, top).apply {
            gravity = Gravity.TOP or Gravity.FILL_HORIZONTAL
            setTargetDensity(surface.resources.displayMetrics)
        }
        replace(surface, drawable, revision, night)
    }

    private fun restoreInsetChrome(window: Window) {
        val target = insetChromeTargets.remove(window)?.get()
        if (target != null) restore(target)
    }

    private fun applyStatusBar(window: Window, top: android.graphics.Bitmap) {
        // Sample the first row: it is the artwork's status/inset colour, not the
        // middle row where toolbar controls may be composited by the host.
        val color = top.getPixel(top.width / 2, 0)
        val decor = window.decorView
        val currentFlags = window.attributes.flags
        val currentUi = decor.systemUiVisibility
        val previous = statusBars[window]
        val originalFlags = if (previous != null && currentFlags == previous.appliedFlags) previous.originalFlags else currentFlags
        val originalUi = if (previous != null && currentUi == previous.appliedUiVisibility) previous.originalUiVisibility else currentUi
        val originalAppearance = if (previous != null && Build.VERSION.SDK_INT >= 30 &&
            decor.windowInsetsController?.systemBarsAppearance == previous.appliedAppearance) previous.originalAppearance
            else if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.systemBarsAppearance else null
        val light = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) >= 186000
        val appliedFlags = (currentFlags or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS) and
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS.inv()
        val lightStatus = if (Build.VERSION.SDK_INT >= 23) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
        val appliedUi = (currentUi and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()) or if (light) lightStatus else 0
        val controller = if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController else null
        val appearanceMask = if (Build.VERSION.SDK_INT >= 30) android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0
        val appliedAppearance = if (controller != null) {
            if (light) appearanceMask else 0
        } else null
        val now = window.statusBarColor
        val original = if (previous != null && now == previous.appliedColor) previous.originalColor else now
        statusBars[window] = StatusBarChanged(original, color, originalFlags, appliedFlags, originalUi, appliedUi,
            originalAppearance, appliedAppearance)
        if (currentFlags != appliedFlags) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        }
        if (currentUi != appliedUi) decor.systemUiVisibility = appliedUi
        if (controller != null && appliedAppearance != null) controller.setSystemBarsAppearance(appliedAppearance, appearanceMask)
        if (now != color) window.statusBarColor = color
        signal("status_window_applied")
    }

    /** Require a single shallow, visible Android action-bar container under LauncherUI decor. */
    private fun findUniqueActionBar(root: View): View? {
        var match: View? = null
        var ambiguous = false
        var visited = 0
        fun visit(node: View, depth: Int) {
            if (ambiguous || visited >= 1024) return
            visited++
            if (node.visibility != View.VISIBLE) return
            if (node.javaClass.name.endsWith("ActionBarContainer")) {
                if (match == null) match = node else ambiguous = true
                return
            }
            if (depth >= 16) return
            val group = node as? ViewGroup ?: return
            for (index in 0 until group.childCount) {
                if (ambiguous || visited >= 1024) break
                visit(group.getChildAt(index), depth + 1)
            }
        }
        visit(root, 0)
        return if (ambiguous || visited >= 1024) null else match
    }

    private fun applyTopIcons(bar: View, current: WechatThemeSnapshot, night: Boolean) {
        val images = findTopActionIcons(bar)
        if (images.size != 2) { restoreTopIconsWithin(bar); return }
        val search = current.surfaceAssets["home_top_search.png"]
        val add = current.surfaceAssets["home_top_add.png"]
        if (search == null || add == null || search.isRecycled || add.isRecycled) {
            restoreTopIconsWithin(bar); return
        }
        val ordered = images.sortedBy { image ->
            val location = IntArray(2)
            image.getLocationInWindow(location)
            location[0]
        }
        applyTopIcon(ordered[0], search, current.revision, night)
        applyTopIcon(ordered[1], add, current.revision, night)
        for (image in topIcons.keys.toList()) if (within(image, bar) && image !in ordered) restoreTopIcon(image)
    }

    /** Candidate collection is bounded to the unique LauncherUI action bar and fails closed on extra images. */
    private fun findTopActionIcons(bar: View): List<ImageView> {
        val result = ArrayList<ImageView>(3)
        var visited = 0
        fun visit(node: View, depth: Int) {
            if (visited >= 256 || result.size > 2 || node.visibility != View.VISIBLE) return
            visited++
            if (node is ImageView) {
                val tag = node.tag as? String
                if (tag == null || !tag.startsWith("immx_")) result += node
                return
            }
            if (depth >= 12) return
            val group = node as? ViewGroup ?: return
            for (index in 0 until group.childCount) {
                if (visited >= 256 || result.size > 2) break
                visit(group.getChildAt(index), depth + 1)
            }
        }
        visit(bar, 0)
        return if (visited >= 256 || result.size > 2) emptyList() else result
    }

    private fun applyTopIcon(view: ImageView, bitmap: android.graphics.Bitmap, revision: Long, night: Boolean) {
        val previous = topIcons[view]
        if (previous != null && previous.revision == revision && previous.night == night &&
            previous.applied.get() === view.drawable) return
        restoreTopIcon(view)
        val original = view.drawable
        val state = original?.constantState
        if (original != null && state == null) return
        val applied = BitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        topIcons[view] = TopIconChanged(original, state, applied, revision, night)
        view.setImageDrawable(applied)
    }

    private fun restoreTopIconsWithin(root: View) {
        for (image in topIcons.keys.toList()) if (within(image, root)) restoreTopIcon(image)
    }

    private fun restoreTopIcon(view: ImageView) {
        val saved = topIcons.remove(view) ?: return
        if (view.drawable === saved.applied.get()) {
            view.setImageDrawable(saved.original.get() ?: saved.state?.newDrawable(view.resources)?.mutate())
        }
    }

    private fun restoreStatusBar(window: Window) {
        val saved = statusBars.remove(window) ?: return
        if (window.statusBarColor == saved.appliedColor) window.statusBarColor = saved.originalColor
        val currentFlags = window.attributes.flags
        val flagMask = WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
        if ((currentFlags and flagMask) == (saved.appliedFlags and flagMask)) {
            val restored = (currentFlags and flagMask.inv()) or (saved.originalFlags and flagMask)
            window.setFlags(restored, flagMask)
        }
        val decor = window.decorView
        val lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        if (decor.systemUiVisibility == saved.appliedUiVisibility) {
            decor.systemUiVisibility = (decor.systemUiVisibility and lightMask.inv()) or
                (saved.originalUiVisibility and lightMask)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = decor.windowInsetsController
            val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            if (controller != null && saved.originalAppearance != null &&
                (controller.systemBarsAppearance and mask) == saved.appliedAppearance) {
                controller.setSystemBarsAppearance(saved.originalAppearance and mask, mask)
            }
        }
    }

    private fun restoreStatusBars() {
        for (window in statusBars.keys.toList()) restoreStatusBar(window)
    }

    private fun clearMeCover(owner: Any, root: View, revision: Long) {
        val container = meContainer.get(owner) as? RelativeLayout ?: return
        val cover = meCover.get(owner) as? View ?: return
        // MoreTabUI.N0 creates exactly this ordinary full-width sibling fill.
        // Never clear arbitrary siblings, header controls or the frosted renderer.
        if (cover.javaClass == View::class.java && cover.id == 0x7f0a5497 &&
            within(container, root) && within(cover, container) && cover.background is ColorDrawable) {
            clearSurface(cover, revision)
        }
    }

    private fun resolveList(owner: Any, root: View, key: String): View? {
        val candidate = when (key) {
            "main" -> {
                val controller = mainController.get(owner)
                // Native replaces the old ID-bearing ListView with an ID-less RecyclerView.
                val active = if (controller == null) root.findViewById<View>(0x7f0a4647) else mainList.invoke(controller) as? View
                active?.takeIf { classicList.isInstance(it) || recyclerList.isInstance(it) }
            }
            "contacts" -> root.findViewById<View>(0x7f0a025c)
            else -> root.findViewById<View>(android.R.id.list)
        }
        return candidate?.takeIf { within(it, root) }
    }

    private fun replace(view: View, applied: Drawable, revision: Long, night: Boolean = false) {
        val before = view.background
        // ColorDrawable state and even the original object may later be recolored
        // in place by View.setBackgroundColor. Snapshot its value, not that alias.
        val colorSnapshot = (before as? ColorDrawable)?.let { ColorDrawable(it.color) }
        // DrawableContainer.ConstantState may retain its original owner/callback.
        // Obtain restoration state from a detached private clone, not that native owner.
        val state = if (colorSnapshot != null) colorSnapshot.constantState else if (before == null) null else {
            val factory = before.constantState ?: run { signal("unrestorable"); return }
            val copy = factory.newDrawable(view.resources).mutate()
            if (copy === before) return
            copy.callback = null
            copy.constantState ?: return
        }
        // Unknown non-recreatable backgrounds stay native rather than losing restoration.
        changed[view] = Changed(WeakReference(if (colorSnapshot == null) before else null), state, WeakReference(applied), revision, night)
        val left = view.paddingLeft; val top = view.paddingTop; val right = view.paddingRight; val bottom = view.paddingBottom
        view.background = applied
        view.setPadding(left, top, right, bottom)
        signal("surface_applied")
    }
    private fun clearSurface(view: View, revision: Long = -1L, allowPanelTexture: Boolean = false) {
        val previous = changed[view]
        if (previous != null && stillApplied(view, previous)) return
        val original = view.background ?: return
        if (previous != null && original === previous.applied.get() && original is ColorDrawable) {
            // A module-created private ColorDrawable has been recolored in place.
            // Keep its latest native effective value as a scalar; reuse the drawable
            // rather than allocating a new background + restoration state every time.
            previous.recolored = original.color
            signal("native_inplace_recolor")
            view.setBackgroundColor(Color.TRANSPARENT) // Also updates View's opaque flags.
            return
        }
        val replacement = if (original is ColorDrawable || (allowPanelTexture && original is NinePatchDrawable)) ColorDrawable(Color.TRANSPARENT)
            else WechatThemeIdleDrawable.create(original, view.resources) ?: run { signal("unsupported_background"); return }
        // If native rebound/replaced the drawable, take that new drawable as authority.
        changed.remove(view)
        replace(view, replacement, revision)
    }

    private fun observeList(owner: Any, root: View, key: String, list: ViewGroup) {
        val old = lists[list]
        if (old != null && old.owner.get() === owner && old.root.get() === root && old.observer.get()?.isAlive == true) return
        if (old != null) stopObserving(list)
        val runtime = WeakReference(this)
        val weakList = WeakReference(list)
        val observer = list.viewTreeObserver
        val listener = ViewTreeObserver.OnPreDrawListener {
            val current = runtime.get()
            val target = weakList.get()
            if (current != null && target != null && current.mainThread()) current.safe("visible_rows") { current.scanRows(target) }
            true // Never cancel or replay the native draw pass.
        }
        val weakOwner = WeakReference(owner)
        val weakRoot = WeakReference(root)
        val drawListener = if (key == "main") ViewTreeObserver.OnDrawListener {
            val current = runtime.get()
            val target = weakList.get()
            val pageOwner = weakOwner.get()
            val pageRoot = weakRoot.get()
            if (current != null && target != null && pageOwner != null && pageRoot != null) {
                current.safe("main_taskbar_background") { current.enforceMainTaskbarBackgroundHidden(pageOwner, pageRoot, target) }
            }
        } else null
        if (drawListener != null) observer.addOnDrawListener(drawListener)
        lists[list] = ListBinding(WeakReference(owner), WeakReference(root), key, WeakReference(observer), listener, drawListener)
        observer.addOnPreDrawListener(listener)
    }

    private fun scanRows(list: ViewGroup) {
        val binding = lists[list] ?: return
        val owner = binding.owner.get() ?: return
        val root = binding.root.get() ?: return
        if (pages[owner]?.root?.get() !== root || !inLauncher(owner) || !within(list, root) || resolveList(owner, root, binding.key) !== list) return
        val current = snapshot(binding.key) ?: run { mainReturns.remove(owner); return }
        signal("predraw_${binding.key}")
        if (binding.key == "main" && mainReturns.containsKey(owner)) finishMainReturn(owner, root, list)
        clearBounceSurface(owner, root, list, binding.key, current.revision)
        if (binding.key == "me") {
            // If the Me backdrop or exact ancestor chain changed after lifecycle
            // apply, recheck it here without touching Main's taskbar transition fill.
            ensureBackdrop(root, binding.key, current)
            var parent = list.parent as? View
            var depth = 0
            while (parent != null && parent !== root && depth++ < 8) {
                clearSurface(parent, current.revision, allowPanelTexture = true)
                parent = parent.parent as? View
            }
            clearMeCover(owner, root, current.revision)
        } else if (binding.key == "contacts") {
            // ThemeMuse clears opaque content layers inside the verified contacts scope.
            // Limit this pass to light neutral fills so icons, labels and non-background
            // affordances remain untouched; the exact white-row drawable type is not assumed.
            var parent = list.parent as? View
            var depth = 0
            while (parent != null && parent !== root && depth++ < 8) {
                clearContactOpaqueSurface(parent, current.revision)
                parent = parent.parent as? View
            }
        }
        // Four registered content lists only, bounded visible direct children. Native
        // bind/scroll can replace their backgrounds without changing the list bounds.
        clearSurface(list, current.revision, allowPanelTexture = true)
        if (binding.key == "me") clearAccountDecorations(owner, list, current.revision)
        if (binding.key == "contacts") clearContactEntrances(list, current.revision)
        for (i in 0 until minOf(list.childCount, 64)) {
            val row = list.getChildAt(i) ?: continue
            if (ownedRows[row]?.get() !== list) ownedRows[row] = WeakReference(list)
            clearSurface(row, current.revision, allowPanelTexture = true)
            if (binding.key == "contacts") clearContactOpaqueTree(row, current.revision)
            for (id in CONTENT_LAYERS) (row.findViewById<View>(id) as? ViewGroup)?.let { clearSurface(it, current.revision, allowPanelTexture = true) }
            if (binding.key == "main") row.findViewById<View>(0x7f0a16c0)?.takeIf {
                it.javaClass.name == "com.tencent.mm.ui.conversation.ConversationFolderItemView"
            }?.let { clearSurface(it, current.revision, allowPanelTexture = true) }
            if (binding.key == "contacts") {
                // layout/de: section panel, contact panel and text-area TableLayout.
                // IDs are content containers, not labels, avatars or action icons.
                val section = row.findViewById<View>(0x7f0a1625) as? RelativeLayout
                val contact = row.findViewById<View>(0x7f0a162e) as? RelativeLayout
                val table = row.findViewById<View>(0x7f0a4d36) as? TableLayout
                section?.let { clearSurface(it, current.revision, allowPanelTexture = true) }
                contact?.let { clearSurface(it, current.revision, allowPanelTexture = true) }
                table?.let { clearSurface(it, current.revision, allowPanelTexture = true) }
                val parent = contact?.parent as? LinearLayout
                if (parent != null && within(parent, row)) clearSurface(parent, current.revision, allowPanelTexture = true)
            }
        }
    }

    private fun clearContactOpaqueTree(root: View, revision: Long) {
        val now = System.currentTimeMillis()
        val previous = contactScans[root]
        if (previous != null && previous.revision == revision && now - previous.atMillis < CONTACT_SCAN_INTERVAL_MS) return
        contactScans[root] = ContactScan(revision, now)
        var visited = 0
        fun visit(view: View, depth: Int) {
            if (visited >= 96) return
            visited++
            if (view !== root) clearContactOpaqueSurface(view, revision)
            if (depth >= 8) return
            val group = view as? ViewGroup ?: return
            for (index in 0 until minOf(group.childCount, 24)) {
                if (visited >= 96) break
                visit(group.getChildAt(index), depth + 1)
            }
        }
        visit(root, 0)
    }

    private fun clearContactOpaqueSurface(view: View, revision: Long) {
        val background = view.background ?: return
        val color = contactSolidColor(background) ?: return
        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        if (Color.alpha(color) != 255 || minOf(red, green, blue) < 220 ||
            maxOf(red, green, blue) - minOf(red, green, blue) > 28) return
        if (background is GradientDrawable) {
            if (background.constantState != null) replace(view, ColorDrawable(Color.TRANSPARENT), revision)
        } else {
            clearSurface(view, revision, allowPanelTexture = true)
        }
    }

    private fun contactSolidColor(drawable: Drawable): Int? = when (drawable) {
        is ColorDrawable -> drawable.color
        is GradientDrawable -> runCatching { drawable.color?.defaultColor }.getOrNull()
        is StateListDrawable -> runCatching { drawable.current?.let(::contactSolidColor) }.getOrNull()
        else -> null
    }

    private fun mainReturnController(owner: Any, root: View, list: ViewGroup): Any? {
        val binding = lists[list] ?: return null
        if (binding.key != "main" || binding.owner.get() !== owner || binding.root.get() !== root ||
            pages[owner]?.root?.get() !== root || target(owner) != "main" || !inLauncher(owner) ||
            list.javaClass != classicList || !within(list, root) || resolveList(owner, root, "main") !== list) return null
        val api = mainReturnApi
        val taskbar = api.listTaskbar.get(list) as? View ?: return null
        if (taskbar.javaClass != api.taskbar || !within(taskbar, list)) return null
        val controller = api.taskbarController.get(taskbar) ?: return null
        if (controller.javaClass != api.controller || api.controllerTaskbar.get(controller) !== taskbar) return null
        val dynamic = api.pageDynamic.get(owner) as? View ?: return null
        val gradient = api.pageGradient.get(owner) as? View ?: return null
        if (dynamic.javaClass != api.dynamic || gradient.javaClass != api.gradient ||
            !within(dynamic, root) || !within(gradient, root) ||
            api.taskbarDynamic.get(taskbar) !== dynamic || api.controllerDynamic.get(controller) !== dynamic ||
            api.taskbarGradient.get(taskbar) !== gradient || api.controllerGradient.get(controller) !== gradient) return null
        return controller
    }

    private fun enforceMainTaskbarBackgroundHidden(owner: Any, root: View, list: ViewGroup) {
        if (!mainThread()) return
        val api = mainReturnApi
        val taskbar = api.listTaskbar.get(list) as? View ?: return
        if (taskbar.javaClass !== api.taskbar || !within(taskbar, root) || !within(list, root)) return
        val controller = api.taskbarController.get(taskbar) ?: return
        if (controller.javaClass !== api.controller || api.controllerTaskbar.get(controller) !== taskbar) return
        signal("taskbar_draw_tick")
        val current = api.currentOffset.invoke(controller) as? Int ?: return
        val cachedFull = taskbarShadeFullOffsets[taskbar] ?: 0
        val full = if (cachedFull > 0) cachedFull else api.fullOffset.getInt(controller)
        if (TaskbarShadeGate.isFullyExpanded(current, full)) return
        val currentSnapshot = snapshot("main") ?: return
        var hidden = false
        fun hide(view: View?) {
            if (view != null && view.alpha != 0f) {
                view.alpha = 0f
                hidden = true
            }
        }
        hide(api.pageDynamic.get(owner) as? View)
        hide(api.pageGradient.get(owner) as? View)
        hide(api.taskbarDynamic.get(taskbar) as? View)
        hide(api.taskbarGradient.get(taskbar) as? View)
        hide(api.controllerDynamic.get(controller) as? View)
        hide(api.controllerGradient.get(controller) as? View)
        taskbarShadeApi?.bottomField?.get(taskbar)?.let { if (it is View) hide(it) }
        val desktop = taskbarShadeApi?.let { runCatching { it.desktopContainer.invoke(taskbar) as? View }.getOrNull() }
        val background = desktop?.let { d ->
            taskbarShadeApi?.let { runCatching { it.desktopBackgroundField.get(d) as? View }.getOrNull() }
        }
        if (desktop != null && background != null && within(background, desktop)) hide(background)
        val before = changed[list]?.let { stillApplied(list, it) } ?: false
        clearSurface(list, currentSnapshot.revision, allowPanelTexture = true)
        if (!before && changed[list]?.let { stillApplied(list, it) } == true) hidden = true
        if (hidden) signal("taskbar_draw_hidden")
    }

    /** Keep page/taskbar backdrops hidden at closed, partial, and invalid offsets; reveal them only at the exact full-open endpoint. */
    private fun installTaskbarShadeHook(loader: ClassLoader) {
        try {
            val bottomClass = loader.loadClass("com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView")
            val bottomField = mainReturnApi.taskbar.getDeclaredField("y").apply {
                check(type == bottomClass); isAccessible = true
            }
            val desktopClass = loader.loadClass("com.tencent.mm.plugin.appbrand.widget.desktop.AppBrandDesktopContainerView")
            val desktopContainer = mainReturnApi.taskbar.getDeclaredMethod("getDesktopContainerView").apply {
                check(returnType == desktopClass && !Modifier.isStatic(modifiers))
            }
            val desktopBackgroundField = desktopClass.getDeclaredField("e").apply {
                check(type == ViewGroup::class.java); isAccessible = true
            }
            val progress = mainReturnApi.taskbar.getDeclaredMethod("n",
                Float::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            val panelProgress = mainReturnApi.controller.getDeclaredMethod(SHADE_PANEL_PROGRESS_CALLBACK,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            installHook("taskbar_shade_background", mainReturnApi.shadeBackground) { chain ->
                signal("taskbar_shade_background_call")
                val onMainThread = mainThread()
                val controller = if (onMainThread) chain.thisObject else null
                val taskbar = (controller?.let { mainReturnApi.controllerTaskbar.get(it) } as? View)
                val owner = taskbar?.let { view -> controller?.let { mainTaskbarOwner(it, view) } }
                val knownMain = onMainThread && taskbar?.let { hasKnownTaskbarShade(it) } == true
                val hold = onMainThread && (owner != null || knownMain) && snapshot("main") != null
                if (hold) {
                    signal("taskbar_shade_background_held")
                    chain.proceedWith(chain.thisObject, arrayOf<Any>(0f))
                } else chain.proceed()
            }
            taskbarShadeApi = TaskbarShadeApi(progress, panelProgress, bottomClass, bottomField,
                desktopClass, desktopContainer, desktopBackgroundField)
            installHook("taskbar_shade_color", mainReturnApi.shadeColor) { chain ->
                signal("taskbar_shade_color_call")
                val onMainThread = mainThread()
                val controller = if (onMainThread) chain.thisObject else null
                val taskbar = (controller?.let { mainReturnApi.controllerTaskbar.get(it) } as? View)
                val owner = taskbar?.let { view -> controller?.let { mainTaskbarOwner(it, view) } }
                val current = chain.args.getOrNull(2) as? Int
                    ?: (controller?.let { mainReturnApi.currentOffset.invoke(it) } as? Int)
                val cachedFull = if (onMainThread) taskbar?.let { taskbarShadeFullOffsets[it] } ?: 0 else 0
                val full = if (cachedFull > 0) cachedFull else controller?.let { mainReturnApi.fullOffset.getInt(it) } ?: 0
                val knownMain = onMainThread && taskbar?.let { hasKnownTaskbarShade(it) } == true
                val hold = onMainThread && (owner != null || knownMain) && snapshot("main") != null &&
                    current != null && TaskbarShadeGate.shouldSuppressUntilFullyExpanded(current, full) &&
                    chain.args.size >= 3 && chain.args[0] is Float
                if (hold) {
                    signal("taskbar_shade_color_held")
                    chain.proceedWith(chain.thisObject, arrayOf<Any>(0f, chain.args[1]!!, chain.args[2]!!))
                } else chain.proceed()
            }
            installHook("taskbar_shade_progress", progress) { chain ->
                signal("taskbar_shade_progress_call")
                val result = chain.proceed() // Preserve the original layout/scale callback exactly once.
                if (mainThread() && chain.thisObject?.javaClass === mainReturnApi.taskbar) safe("taskbar_shade_progress") {
                    val taskbar = chain.thisObject as View
                    val controller = mainReturnApi.taskbarController.get(taskbar) ?: return@safe
                    if (snapshot("main") == null) { restoreTaskbarShade(taskbar); return@safe }
                    val current = chain.args.getOrNull(1) as? Int ?: run { restoreTaskbarShade(taskbar); return@safe }
                    val total = chain.args.getOrNull(2) as? Int ?: run { restoreTaskbarShade(taskbar); return@safe }
                    if (total > 0) taskbarShadeFullOffsets[taskbar] = total
                    val full = if (total > 0) total else mainReturnApi.fullOffset.getInt(controller)
                    val owner = mainTaskbarOwner(controller, taskbar)
                    if (owner == null) {
                        enforceKnownMainTaskbarShade(taskbar, current, full)
                        return@safe
                    }
                    updateTaskbarShade(owner, controller, taskbar, current, full)
                }
                result
            }
            installHook("taskbar_shade_panel_progress", panelProgress) { chain ->
                signal("taskbar_shade_panel_progress_call")
                val result = chain.proceed() // Native writes the desktop backdrop alpha before this gate.
                if (mainThread() && chain.thisObject?.javaClass === mainReturnApi.controller) safe("taskbar_shade_panel_progress") {
                    val controller = chain.thisObject!!
                    val taskbar = mainReturnApi.controllerTaskbar.get(controller) as? View ?: return@safe
                    if (snapshot("main") == null) { restoreTaskbarShade(taskbar); return@safe }
                    val current = mainReturnApi.currentOffset.invoke(controller) as? Int
                        ?: run { restoreTaskbarShade(taskbar); return@safe }
                    val cachedFull = taskbarShadeFullOffsets[taskbar] ?: 0
                    val full = if (cachedFull > 0) cachedFull else mainReturnApi.fullOffset.getInt(controller)
                    val owner = mainTaskbarOwner(controller, taskbar)
                    if (owner == null) {
                        enforceKnownMainTaskbarShade(taskbar, current, full)
                        return@safe
                    }
                    val headerVisible = chain.args.getOrNull(0) == 0
                    val nativeShadeActive = taskbarShadeActive(controller, taskbar)
                    if (headerVisible || nativeShadeActive || taskbarShadeStates.containsKey(taskbar) ||
                        TaskbarShadeGate.shouldSuppressUntilFullyExpanded(current, full)) {
                        updateTaskbarShade(owner, controller, taskbar, current, full, nativePanelProgress = true)
                    } else {
                        updateTaskbarPanelShade(owner, taskbar, current, full, nativeProgress = true)
                    }
                }
                result
            }
        } catch (error: Throwable) {
            safe("taskbar_shade_install") { throw error }
        }
    }

    private fun mainTaskbarOwner(controller: Any, taskbar: View): Any? {
        if (controller.javaClass !== mainReturnApi.controller ||
            mainReturnApi.controllerTaskbar.get(controller) !== taskbar) {
            signal("taskbar_shade_owner_controller_mismatch")
            return null
        }
        for ((owner, page) in pages.entries.toList()) {
            if (page.key != "main" || !inLauncher(owner)) continue
            val root = page.root.get() ?: continue
            if (within(taskbar, root)) {
                signal("taskbar_shade_owner_resolved_root")
                return owner
            }
            val activity = runCatching { getContext.invoke(owner) as? Activity }.getOrNull() ?: continue
            val decor = activity.window?.decorView ?: continue
            if (within(taskbar, decor) && within(root, decor)) {
                signal("taskbar_shade_owner_resolved_decor")
                return owner
            }
        }
        signal("taskbar_shade_owner_missing")
        return null
    }

    private fun taskbarShadeActive(controller: Any, taskbar: View): Boolean {
        val dynamic = mainReturnApi.taskbarDynamic.get(taskbar) as? View ?: return false
        val gradient = mainReturnApi.taskbarGradient.get(taskbar) as? View ?: return false
        val controllerDynamic = mainReturnApi.controllerDynamic.get(controller) as? View ?: return false
        val controllerGradient = mainReturnApi.controllerGradient.get(controller) as? View ?: return false
        if (dynamic.javaClass !== mainReturnApi.dynamic || gradient.javaClass !== mainReturnApi.gradient ||
            controllerDynamic !== dynamic || controllerGradient !== gradient) return false
        val bottom = taskbarShadeApi?.bottomField?.get(taskbar) as? View
        return dynamic.alpha > 0f || gradient.alpha > 0f || (bottom != null && bottom.alpha > 0f)
    }

    private fun hasKnownTaskbarShade(taskbar: View): Boolean =
        taskbarShadeStates.containsKey(taskbar) || taskbarPanelShadeStates.containsKey(taskbar)

    /** Native callbacks run before owner resolution; re-enforce only state previously bound to this exact main taskbar. */
    private fun enforceKnownMainTaskbarShade(taskbar: View, currentOffset: Int, fullOffset: Int) {
        if (snapshot("main") == null) { restoreTaskbarShade(taskbar); return }
        val fullyExpanded = TaskbarShadeGate.isFullyExpanded(currentOffset, fullOffset)
        val state = taskbarShadeStates[taskbar]
        var guarded = false
        if (state != null) {
            val dynamic = state.dynamic.get()
            val gradient = state.gradient.get()
            val bottom = state.bottom.get()
            if (dynamic == null || gradient == null || bottom == null) {
                taskbarShadeStates.remove(taskbar)
            } else {
                guarded = true
                if (fullyExpanded) {
                    if (state.gated) {
                        dynamic.alpha = state.dynamicAlpha
                        gradient.alpha = state.gradientAlpha
                        bottom.alpha = state.bottomAlpha
                        state.gated = false
                        signal("taskbar_shade_full")
                    } else {
                        state.dynamicAlpha = dynamic.alpha
                        state.gradientAlpha = gradient.alpha
                        state.bottomAlpha = bottom.alpha
                    }
                } else {
                    if (!state.gated) {
                        if (dynamic.alpha > state.dynamicAlpha) state.dynamicAlpha = dynamic.alpha
                        if (gradient.alpha > state.gradientAlpha) state.gradientAlpha = gradient.alpha
                        if (bottom.alpha > state.bottomAlpha) state.bottomAlpha = bottom.alpha
                        state.gated = true
                        signal("taskbar_shade_held")
                    } else {
                        if (dynamic.alpha > state.dynamicAlpha) state.dynamicAlpha = dynamic.alpha
                        if (gradient.alpha > state.gradientAlpha) state.gradientAlpha = gradient.alpha
                        if (bottom.alpha > state.bottomAlpha) state.bottomAlpha = bottom.alpha
                    }
                    if (dynamic.alpha != 0f) dynamic.alpha = 0f
                    if (gradient.alpha != 0f) gradient.alpha = 0f
                    if (bottom.alpha != 0f) bottom.alpha = 0f
                }
            }
        }
        var panelState = taskbarPanelShadeStates[taskbar]
        if (panelState == null && state != null) {
            val api = taskbarShadeApi
            if (api != null) {
                val desktop = runCatching { api.desktopContainer.invoke(taskbar) as? View }.getOrNull()
                val background = desktop?.let { runCatching { api.desktopBackgroundField.get(it) as? View }.getOrNull() }
                if (desktop != null && background != null && desktop.javaClass === api.desktopClass &&
                    within(desktop, taskbar) && within(background, desktop)) {
                    panelState = TaskbarPanelShadeState(state.owner, WeakReference(background), background.alpha)
                    taskbarPanelShadeStates[taskbar] = panelState
                }
            }
        }
        if (panelState != null) {
            val background = panelState.background.get()
            if (background == null) {
                taskbarPanelShadeStates.remove(taskbar)
            } else {
                guarded = true
                if (fullyExpanded) {
                    panelState.nativeAlpha = background.alpha
                    restoreTaskbarPanelShade(taskbar)
                } else {
                    if (currentOffset == 0) signal("taskbar_panel_offset_zero")
                    else if (currentOffset < 0) signal("taskbar_panel_offset_negative")
                    panelState.nativeAlpha = background.alpha
                    if (background.alpha != 0f) background.alpha = 0f
                    signal("taskbar_panel_background_held")
                }
            }
        }
        if (guarded) signal("taskbar_shade_ownerless_guard")
        else signal("taskbar_shade_ownerless_miss")
    }

    private fun updateTaskbarShade(owner: Any, controller: Any, taskbar: View, currentOffset: Int, fullOffset: Int,
        nativePanelProgress: Boolean = false) {
        val shadeApi = taskbarShadeApi ?: run { restoreTaskbarShade(taskbar); return }
        val dynamic = mainReturnApi.taskbarDynamic.get(taskbar) as? View ?: run { restoreTaskbarShade(taskbar); return }
        val gradient = mainReturnApi.taskbarGradient.get(taskbar) as? View ?: run { restoreTaskbarShade(taskbar); return }
        val controllerDynamic = mainReturnApi.controllerDynamic.get(controller) as? View ?: run { restoreTaskbarShade(taskbar); return }
        val controllerGradient = mainReturnApi.controllerGradient.get(controller) as? View ?: run { restoreTaskbarShade(taskbar); return }
        val bottom = shadeApi.bottomField.get(taskbar) as? View ?: run { restoreTaskbarShade(taskbar); return }
        if (dynamic.javaClass !== mainReturnApi.dynamic || gradient.javaClass !== mainReturnApi.gradient ||
            controllerDynamic !== dynamic || controllerGradient !== gradient ||
            bottom.javaClass !== shadeApi.bottomClass || !within(bottom, taskbar)) {
            restoreTaskbarShade(taskbar); return
        }

        val fullyExpanded = TaskbarShadeGate.isFullyExpanded(currentOffset, fullOffset)
        var state = taskbarShadeStates[taskbar]
        if (state == null || state.owner.get() !== owner || state.dynamic.get() !== dynamic ||
            state.gradient.get() !== gradient || state.bottom.get() !== bottom) {
            restoreTaskbarShade(taskbar)
            state = TaskbarShadeState(WeakReference(owner), WeakReference(dynamic), WeakReference(gradient),
                WeakReference(bottom), dynamic.alpha, gradient.alpha, bottom.alpha)
            taskbarShadeStates[taskbar] = state
        }
        if (fullyExpanded) {
            if (state.gated) {
                dynamic.alpha = state.dynamicAlpha
                gradient.alpha = state.gradientAlpha
                bottom.alpha = state.bottomAlpha
                state.gated = false
                signal("taskbar_shade_full")
            } else {
                state.dynamicAlpha = dynamic.alpha
                state.gradientAlpha = gradient.alpha
                state.bottomAlpha = bottom.alpha
            }
        } else {
            if (!state.gated) {
                state.dynamicAlpha = dynamic.alpha
                state.gradientAlpha = gradient.alpha
                state.bottomAlpha = bottom.alpha
                state.gated = true
                signal("taskbar_shade_held")
            } else {
                // The native gradient/surface background can switch on after the
                // first drag frame; keep its requested full-open alpha for restore.
                if (dynamic.alpha > state.dynamicAlpha) state.dynamicAlpha = dynamic.alpha
                if (gradient.alpha > state.gradientAlpha) state.gradientAlpha = gradient.alpha
                if (bottom.alpha > state.bottomAlpha) state.bottomAlpha = bottom.alpha
            }
            if (dynamic.alpha != 0f) dynamic.alpha = 0f
            if (gradient.alpha != 0f) gradient.alpha = 0f
            if (bottom.alpha != 0f) bottom.alpha = 0f
        }
        // Run the desktop backdrop gate last. Creating/replacing TaskbarShadeState
        // above may restore all taskbar shade states, including this panel backdrop.
        updateTaskbarPanelShade(owner, taskbar, currentOffset, fullOffset, nativeProgress = nativePanelProgress)
    }

    private fun updateTaskbarPanelShade(owner: Any, taskbar: View, currentOffset: Int, fullOffset: Int,
        nativeProgress: Boolean) {
        val shadeApi = taskbarShadeApi ?: run { restoreTaskbarPanelShade(taskbar); return }
        val desktop = shadeApi.desktopContainer.invoke(taskbar) as? View
            ?: run { restoreTaskbarPanelShade(taskbar); return }
        val background = shadeApi.desktopBackgroundField.get(desktop) as? View
            ?: run { restoreTaskbarPanelShade(taskbar); return }
        if (desktop.javaClass !== shadeApi.desktopClass || !within(desktop, taskbar) || !within(background, desktop)) {
            restoreTaskbarPanelShade(taskbar); return
        }
        if (TaskbarShadeGate.shouldSuppressUntilFullyExpanded(currentOffset, fullOffset)) {
            if (currentOffset == 0) signal("taskbar_panel_offset_zero")
            else if (currentOffset < 0) signal("taskbar_panel_offset_negative")
            var state = taskbarPanelShadeStates[taskbar]
            if (state == null || state.owner.get() !== owner || state.background.get() !== background) {
                restoreTaskbarPanelShade(taskbar)
                state = TaskbarPanelShadeState(WeakReference(owner), WeakReference(background), background.alpha)
                taskbarPanelShadeStates[taskbar] = state
            } else if (nativeProgress) {
                state.nativeAlpha = background.alpha
            }
            if (background.alpha != 0f) background.alpha = 0f
            signal("taskbar_panel_background_held")
        } else {
            taskbarPanelShadeStates.remove(taskbar)
        }
    }

    private fun restoreTaskbarShade(taskbar: View) {
        val state = taskbarShadeStates.remove(taskbar)
        if (state?.gated == true) {
            state.dynamic.get()?.alpha = state.dynamicAlpha
            state.gradient.get()?.alpha = state.gradientAlpha
            state.bottom.get()?.alpha = state.bottomAlpha
        }
        restoreTaskbarPanelShade(taskbar)
    }

    private fun restoreTaskbarPanelShade(taskbar: View) {
        val state = taskbarPanelShadeStates.remove(taskbar) ?: return
        state.background.get()?.alpha = state.nativeAlpha
    }

    private fun restoreTaskbarShades(owner: Any? = null) {
        for ((taskbar, state) in taskbarShadeStates.entries.toList()) {
            if (owner == null || state.owner.get() === owner) restoreTaskbarShade(taskbar)
        }
        for ((taskbar, state) in taskbarPanelShadeStates.entries.toList()) {
            if (owner == null || state.owner.get() === owner) restoreTaskbarPanelShade(taskbar)
        }
    }

    private fun finishMainReturn(owner: Any, root: View, list: ViewGroup) {
        val pending = mainReturns[owner] ?: return
        val controller = pending.controller.get()
        val api = mainReturnApi
        if (pending.list.get() !== list || controller == null || snapshot("main") == null ||
            mainReturnController(owner, root, list) !== controller ||
            pending.callback.get() == null || api.callback.get(controller) !== pending.callback.get() ||
            !api.closingMode.getBoolean(controller) || !api.enabled.getBoolean(controller) ||
            api.opening.getBoolean(controller) || api.stopped.getBoolean(controller)) {
            mainReturns.remove(owner); return
        }
        val taskbar = api.controllerTaskbar.get(controller) as View
        val closed = api.closedBottom.getInt(controller)
        // k() alone can be false after scrolling to position>0. Require actual
        // closed geometry too, not just the native ten-pixel tolerance.
        if (closed < 0 || taskbar.bottom > closed || api.headerVisible.invoke(controller) != false) return
        mainReturns.remove(owner) // At most one attempt; don't replay uncertain cleanup.
        api.hide.invoke(controller) // Native GL stop/remove/gradient policy, not a copied GONE setter.
        if (api.stopped.getBoolean(controller)) signal("main_return_early")
    }

    private fun clearBounceSurface(owner: Any, root: View, list: ViewGroup, key: String,
        revision: Long, expected: Any? = null) {
        val bounce = getBounce.invoke(owner) as? ViewGroup ?: return
        if (bounce.javaClass != bounceView || (expected != null && bounce !== expected)) return
        val surface = bounceSurface.get(bounce) as? ViewGroup ?: return
        val content = bounceContent.get(bounce) as? View ?: return
        val holder = bounceHolder.get(bounce) as? FrameLayout ?: return
        if (surface.javaClass != nestedScroll || holder.javaClass != FrameLayout::class.java ||
            surface.parent !== bounce || holder.parent !== bounce || content.parent !== holder ||
            !within(list, content) || !within(list, holder) ||
            (!within(bounce, root) && !within(root, content))) return
        val direction = bounceDirection.getInt(bounce)
        if (direction != -1 && direction != 1) return // Native zero-offset null/reset stays native.
        // c(View,int) assigns one of these exact role-specific backgrounds to G.
        // Check object identity before clearing so a recycled or business drawable
        // on a similarly-shaped view can never be mistaken for the bounce fill.
        val expectedBackground = if (direction < 0)
            (bouncePullDownBackground.get(bounce) as? Drawable) ?: (bouncePullDownFallback.get(bounce) as? Drawable)
        else (bouncePullUpBackground.get(bounce) as? Drawable) ?: (bouncePullUpFallback.get(bounce) as? Drawable)
        val activeBackground = surface.background ?: return
        if (expectedBackground == null || activeBackground !== expectedBackground) return
        val oldSurface = bounceSurfaces[owner]?.get()
        if (oldSurface !== surface) {
            oldSurface?.let(::restore)
            bounceSurfaces[owner] = WeakReference(surface)
        }
        val alreadyValid = changed[surface]?.let { stillApplied(surface, it) } ?: false
        if (activeBackground is GradientDrawable) {
            if (!alreadyValid) replace(surface, ColorDrawable(Color.TRANSPARENT), revision)
        } else {
            clearSurface(surface, revision)
        }
        if (!alreadyValid && changed[surface]?.let { stillApplied(surface, it) } == true) signal("bounce_surface_$key")
    }

    private fun clearAccountDecorations(owner: Any, list: ViewGroup, revision: Long) {
        if (!prefBase.isInstance(owner)) return
        val adapter = prefAdapter.get(owner) ?: return
        val preference = findPreference.invoke(adapter, "more_tab_setting_personal_info") ?: return
        if (preference.javaClass != accountPreference) return
        val header = accountRoot.get(preference) as? RelativeLayout ?: return
        if (!within(header, list)) return
        // czt's status host is inside this verified account header. Only its
        // outer plain fill is decorative; the status buttons keep their selectors.
        val statusHost = header.findViewById<View>(0x7f0a6853) as? RelativeLayout
        val statusPanel = statusHost?.findViewById<View>(0x7f0a3e5a) as? LinearLayout
        if (statusHost != null && statusPanel != null && within(statusHost, header) &&
            statusPanel.parent === statusHost && statusPanel.background is ColorDrawable) {
            clearSurface(statusPanel, revision)
        }
        val top = accountTop.get(preference) as? View
        val bottom = accountBottom.get(preference) as? View
        fun decoration(view: View?, id: Int): Boolean = view is ImageView &&
            view.id == id && header.findViewById<View>(id) === view && within(view, header)
        // c2h's two background-only ImageViews: no src/drawable content. Never the avatar.
        if (decoration(top, 0x7f0a3794) && top!!.background is ColorDrawable) clearSurface(top, revision)
        if (decoration(bottom, 0x7f0a3796)) {
            val view = bottom!!
            val previous = changed[view]
            if (previous != null && stillApplied(view, previous)) return
            if (previous != null && view.background === previous.applied.get() && view.background is ColorDrawable) {
                clearSurface(view, revision)
            } else if (view.background is GradientDrawable) {
                replace(view, ColorDrawable(Color.TRANSPARENT), revision)
                signal("me_decoration_applied")
            }
        }
    }

    private fun clearContactEntrances(list: ViewGroup, revision: Long) {
        // Find exact native entrance owners, not repeated IDs alone. This is a bounded
        // structural role lookup, never recursive blanket background clearing.
        val queue = java.util.ArrayDeque<Pair<View, Int>>()
        for (i in 0 until minOf(list.childCount, 64)) list.getChildAt(i)?.let { queue.add(it to 0) }
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 128) {
            val (view, depth) = queue.removeFirst()
            if (view.javaClass == contactEntrance) {
                val root = entranceRoot.get(view) as? LinearLayout
                val panel = entrancePanel.get(view) as? LinearLayout
                if (root != null && panel != null && root.id == 0x7f0a163a && panel.id == 0x7f0a027a &&
                    view.findViewById<View>(0x7f0a163a) === root && root.findViewById<View>(0x7f0a027a) === panel &&
                    within(root, view) && within(panel, root)) {
                    clearSurface(root, revision, allowPanelTexture = true)
                    clearSurface(panel, revision, allowPanelTexture = true)
                    // dd.xml's anonymous text-area LinearLayout owns gp, but the
                    // TextView027c and icon ImageView164d must remain untouched.
                    val text = panel.findViewById<View>(0x7f0a027c)
                    val textArea = if (text is TextView) text.parent as? LinearLayout else null
                    if (textArea != null && textArea.parent === panel) clearSurface(textArea, revision, allowPanelTexture = true)
                }
            }
            if (view.javaClass == newFriendEntrance && newFriendRoot.get(view) === view) {
                val root = view.findViewById<View>(0x7f0a32ea) as? LinearLayout
                val panel = newFriendPanel.get(view) as? LinearLayout
                if (root != null && panel != null && panel.id == 0x7f0a32f9 &&
                    root.findViewById<View>(0x7f0a32f9) === panel && within(root, view) && within(panel, root)) {
                    clearSurface(root, revision, allowPanelTexture = true)
                    clearSurface(panel, revision, allowPanelTexture = true)
                    val parent = panel.parent as? LinearLayout
                    if (parent != null && parent.parent === root) clearSurface(parent, revision, allowPanelTexture = true)
                    val label = panel.findViewById<View>(0x7f0a69bd)
                    val textArea = if (label is TextView) label.parent as? LinearLayout else null
                    if (textArea != null && textArea.parent === panel) clearSurface(textArea, revision, allowPanelTexture = true)
                }
            }
            if (view.javaClass == bizEntrance) {
                val root = bizRoot.get(view) as? LinearLayout
                val panel = bizPanel.get(view) as? LinearLayout
                val textArea = bizTextArea.get(view) as? LinearLayout
                if (root != null && panel != null && textArea != null && root.id == 0x7f0a163a &&
                    panel.id == 0x7f0a08d8 && textArea.id == 0x7f0a09c9 &&
                    view.findViewById<View>(0x7f0a163a) === root && root.findViewById<View>(0x7f0a08d8) === panel &&
                    panel.findViewById<View>(0x7f0a09c9) === textArea && textArea.parent === panel &&
                    within(root, view) && within(panel, root)) {
                    clearSurface(root, revision, allowPanelTexture = true)
                    clearSurface(panel, revision, allowPanelTexture = true)
                    clearSurface(textArea, revision, allowPanelTexture = true)
                }
            }
            if (view.javaClass == enterpriseEntrance && view is LinearLayout) {
                val panel = enterprisePanel.get(view) as? LinearLayout
                val section = view.findViewById<View>(0x7f0a08da) as? TextView
                val group = panel?.parent as? LinearLayout
                if (panel != null && group != null && panel.id == 0x7f0a163a &&
                    view.findViewById<View>(0x7f0a163a) === panel && within(group, view)) {
                    // a8z's dedicated section label owns a panel background. Text,
                    // typeface and content are untouched; no other labels are cleared.
                    if (section != null && section.parent === group) clearSurface(section, revision, allowPanelTexture = true)
                    clearSurface(group, revision, allowPanelTexture = true)
                    clearSurface(panel, revision, allowPanelTexture = true)
                    for (i in 0 until minOf(panel.childCount, 32)) {
                        val item = panel.getChildAt(i) ?: continue
                        if (item.javaClass != enterpriseItem || item !is LinearLayout) continue
                        val content = item.findViewById<View>(0x7f0a1db3) as? LinearLayout ?: continue
                        val textArea = content.findViewById<View>(0x7f0a1db5) as? LinearLayout ?: continue
                        val itemRoot = content.parent as? LinearLayout ?: continue
                        if (itemRoot.parent !== item || textArea.parent !== content) continue
                        clearSurface(itemRoot, revision, allowPanelTexture = true)
                        clearSurface(content, revision, allowPanelTexture = true)
                        clearSurface(textArea, revision, allowPanelTexture = true)
                    }
                }
            }
            if (view.javaClass == contactCount && view is FrameLayout) {
                val panel = countPanel.get(view) as? FrameLayout
                val label = panel?.findViewById<View>(0x7f0a14fc) as? TextView
                // a0a's sole outer fill. The count label remains entirely native.
                // A null field before onMeasure is not permission to guess a panel.
                if (panel != null && panel.id == 0x7f0a14fd && panel.parent === view &&
                    view.findViewById<View>(0x7f0a14fd) === panel && label?.parent === panel &&
                    panel.background is ColorDrawable) clearSurface(panel, revision)
            }
            if (view is ViewGroup && depth < 5) for (i in 0 until minOf(view.childCount, 16)) {
                if (queue.size + visited >= 128) break
                view.getChildAt(i)?.let { queue.add(it to depth + 1) }
            }
        }
    }

    private fun stopObserving(list: ViewGroup) {
        val old = lists.remove(list) ?: return
        old.observer.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(old.listener)
        old.drawListener?.let { listener ->
            old.observer.get()?.takeIf { it.isAlive }?.removeOnDrawListener(listener)
        }
    }
    private fun stillApplied(view: View, own: Changed): Boolean {
        val applied = own.applied.get() ?: return false
        if (view.background !== applied) return false
        // Identity alone is insufficient: native View.setBackgroundColor reuses
        // an existing ColorDrawable and calls setColor on that same instance.
        return applied !is ColorDrawable || (applied.color == Color.TRANSPARENT && applied.alpha == 0)
    }

    private fun restore(view: View) {
        val own = changed.remove(view) ?: return
        if (stillApplied(view, own)) {
            val left = view.paddingLeft; val top = view.paddingTop; val right = view.paddingRight; val bottom = view.paddingBottom
            view.background = own.recolored?.let { ColorDrawable(it) } ?: own.before.get() ?: own.state?.newDrawable(view.resources)
            view.setPadding(left, top, right, bottom)
        }
    }
    private fun restoreRow(row: View) {
        ownedRows.remove(row)
        for (view in changed.keys.toList()) if (within(view, row)) restore(view)
    }
    private fun restoreTree(root: View) {
        for (view in changed.keys.toList()) if (within(view, root)) restore(view)
        for ((row, parent) in ownedRows.entries.toList()) if (parent.get()?.let { within(it, root) } == true) ownedRows.remove(row)
    }
    private fun within(view: View, root: View): Boolean {
        var current: Any? = view
        repeat(16) { if (current === root) return true; current = (current as? View)?.parent }
        return false
    }
    private fun restoreBounce(owner: Any) {
        bounceSurfaces.remove(owner)?.get()?.let(::restore)
    }

    private fun removePage(owner: Any) {
        topChromeRetries.remove(owner)
        mainReturns.remove(owner)
        restoreTaskbarShades(owner)
        restoreBounce(owner)
        for ((list, binding) in lists.entries.toList()) if (binding.owner.get() === owner) stopObserving(list)
        pages.remove(owner)?.root?.get()?.let(::restoreTree)
    }
    private fun installHook(id: String, method: java.lang.reflect.Method, hook: XposedInterface.Hooker) {
        if (id in installed) return
        api.hook(method).setId("blackearstud.wechat_theme.background.$id").intercept(hook)
        installed += id
        signal("installed")
    }

    /** Explicit user request only. No text/tag/account/intent or image pixels are read. */
    fun diagnostics(): String {
        if (!mainThread()) return "请在模块主题页查看诊断"
        val output = StringBuilder("主题结构诊断 0.6.8（无账号、消息、图片内容）\n")
        val details = StringBuilder()
        val active = runCatching(theme).getOrNull()
        output.append("主题可用项：").append(TARGETS.values.filter { active?.backgrounds?.containsKey(it) == true }.joinToString(",")).append('\n')
        output.append("入口：").append(installed.sorted().joinToString(",")).append('\n')
        output.append("固定计数：").append(counters.entries.sortedBy { it.key }.joinToString(" ") { "${it.key}=${it.value.get()}" }).append('\n')
        if (errors.isNotEmpty()) output.append("异常类型：").append(errors.entries.joinToString(" ") { "${it.key}=${it.value}" }).append('\n')
        for ((name, key) in TARGETS) {
            output.append("\n[").append(key).append("] context=").append(contexts[key] ?: "未观察").append('\n')
            val found = pages.entries.firstOrNull { it.key.javaClass.name == name }
            val owner = found?.key
            val root = found?.value?.root?.get()
            if (owner == null || root == null) { output.append("页面未登记\n"); continue }
            val actual = runCatching { getView.invoke(owner) as? View }.getOrNull()
            val list = runCatching { resolveList(owner, root, key) }.getOrNull()
            output.append("登记root=").append(typeName(root)).append(" fragmentView=").append(typeName(actual))
                .append(" same=").append(actual === root).append(" list=").append(typeName(list)).append('\n')
            // At most 96 nodes per registered root, depth9; report effective ancestor visibility.
            details.append("\n[").append(key).append("] 结构层\n")
            data class Node(val view: View, val depth: Int, val parent: Int, val ancestorVisible: Boolean)
            val queue = java.util.ArrayDeque<Node>()
            queue.add(Node(root, 0, -1, true))
            var nodes = 0
            while (queue.isNotEmpty() && nodes < 96) {
                val (view, depth, parentIndex, ancestorVisible) = queue.removeFirst()
                val index = nodes++
                val background = view.background
                val effectiveVisible = ancestorVisible && view.visibility == View.VISIBLE
                details.append("n").append(index).append(" p=").append(parentIndex).append(" d").append(depth)
                    .append(" id=").append(Integer.toHexString(view.id))
                    .append(" v=").append(typeName(view)).append(" bg=").append(typeName(background))
                    .append(" sz=").append(view.width).append('x').append(view.height)
                    .append(" visibility=").append(view.visibility).append(" effective=").append(effectiveVisible)
                    .append(" viewAlpha=").append(view.alpha)
                if (background != null) details.append(" bgAlpha=").append(background.alpha)
                if (background is ColorDrawable) details.append(" color=").append(Integer.toHexString(background.color))
                details.append(" own=").append(changed[view]?.applied?.get() === background && background != null)
                    .append(" appliedValid=").append(changed[view]?.let { stillApplied(view, it) } ?: false).append('\n')
                // Hidden subtrees cannot currently cover the theme; don't mistake a visible
                // child of a GONE parent for an effective full-screen drawing layer.
                if (view is ViewGroup && depth < 9 && effectiveVisible) for (i in 0 until minOf(view.childCount, 16)) {
                    if (queue.size + nodes >= 96) break
                    view.getChildAt(i)?.let { queue.add(Node(it, depth + 1, index, effectiveVisible)) }
                }
            }
            details.append("nodes=").append(nodes).append("（每页最多96）\n")
        }
        return output.append("\n以下仅结构属性；不含昵称/聊天文字/图片数据。\n").append(details).toString()
    }

    private fun typeName(value: Any?): String = value?.javaClass?.name?.take(160) ?: "null"
    private fun signal(stage: String) { counters.getOrPut(stage) { AtomicInteger() }.updateAndGet { minOf(it + 1, 1_000_000) } }
    private fun safe(stage: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) {
            errors[stage] = error.javaClass.name
            if (warnings.add(stage)) runCatching { report("wechat_theme.background.$stage", IllegalStateException(error.javaClass.name)) }
        }
    }
    companion object {
        private const val SHADE_COLOR_CALLBACK = "v"
        private const val SHADE_BACKGROUND_CALLBACK = "y"
        private const val SHADE_PANEL_PROGRESS_CALLBACK = "f"
        private const val CURRENT_OFFSET_METHOD = "h"
        private const val CONTACT_SCAN_INTERVAL_MS = 320L
        private val TOP_CHROME_RETRY_DELAYS_MS = longArrayOf(80L, 240L, 560L)
        // g0.getView content containers: attr gp is a native panel nine-patch,
        // while the outer azm selector retains interaction feedback. Never image/icon IDs.
        private val CONTENT_LAYERS = intArrayOf(0x7f0a164d, 0x7f0a163a, 0x7f0a69fb)
        private val TARGETS = mapOf(
            "com.tencent.mm.ui.conversation.MainUI" to "main",
            "com.tencent.mm.ui.contact.address.MvvmAddressUIFragment" to "contacts",
            "com.tencent.mm.ui.FindMoreFriendsUI" to "discover",
            "com.tencent.mm.ui.MoreTabUI" to "me"
        )
    }
}
