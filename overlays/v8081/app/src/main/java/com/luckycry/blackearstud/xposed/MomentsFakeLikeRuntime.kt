package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.ContextMenu
import android.view.MotionEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewConfiguration
import android.widget.Toast
import com.luckycry.blackearstud.core.MomentsFakeLikeRules
import io.github.libxposed.api.XposedInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.HashSet
import java.util.LinkedList
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Local simulation. Only the SNS presentation factory gets a cloned protobuf; native records/like APIs are untouched. */
internal class MomentsFakeLikeRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val swipeInstalled = AtomicBoolean(false)
    private val improveSwipeInstalled = AtomicBoolean(false)
    private val swipeHandles = ArrayList<XposedInterface.HookHandle>()
    private val swipeBindings = WeakHashMap<View, SwipeBinding>() // main-thread SNS row roots only
    private val swipeDispatchOwners = HashSet<Class<*>>() // each concrete dispatch method is hooked once
    @Volatile private var improveCommentViewClass: Class<*>? = null
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(8),
        { r -> Thread(r, "BlackEarStud-moments-local-likes").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()
    private val entries = LinkedHashMap<String, Saved>()
    private var disk: SharedPreferences? = null
    private var loaded = false
    private lateinit var native: Native
    private lateinit var loader: ClassLoader
    @Volatile private var uiRefresh: MomentsFakeLikeUiRefresh? = null
    private val pending = ThreadLocal<ArrayDeque<Target?>>()
    private val menus = WeakHashMap<MenuItem, MenuBinding>() // main-thread only; value has only a weak self-identity
    private val handled = WeakHashMap<MenuItem, WeakReference<MenuItem>>()
    private data class Target(val account: String, val post: Long, val owner: WeakReference<Activity>)
    private data class MenuBinding(val item: WeakReference<MenuItem>, val target: Target)
    private data class SwipeBinding(val dispatchOwner: Class<*>, val gesture: MoreMenuSwipeListener)
    private data class Saved(val at: Long, val likes: List<MomentsFakeLikeRules.Like>)

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        this.loader = loader
        // The optional swipe-menu hook must survive an unrelated fake-like ABI/setup failure.
        installMoreMenuSwipe(loader, swipeHandles)
        installImproveSwipe(loader, swipeHandles)
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            // Factory turns LikeUserList into the display-only ou.U wrapper. Never hook parser/getter/storage writes.
            handles += api.hook(native.render).setId("blackearstud.moments.fake_like.presentation").intercept { chain ->
                val replacement = if (enabled()) runCatching { merge(chain.args) }.onFailure { fail("merge", it) }.getOrNull() else null
                if (replacement == null) chain.proceed() else chain.proceed(chain.args.toTypedArray().also { it[1] = replacement })
            }
            handles += api.hook(native.bindSelected).setId("blackearstud.moments.fake_like.selected").intercept { chain ->
                val result = chain.proceed()
                val stack = pending.get()
                if (stack != null && stack.isNotEmpty()) runCatching {
                    val activity = native.selectedActivity.get(chain.thisObject) as? Activity
                    val local = chain.args.getOrNull(1) as? String
                    if (activity != null && !activity.isFinishing && !activity.isDestroyed && !local.isNullOrBlank()) {
                        val info = native.byLocal.invoke(native.storage.invoke(null), local)
                        if (info != null && native.isAd.invoke(info) != true) {
                            val account = account()
                            val post = native.post.getLong(info)
                            if (MomentsFakeLikeRules.id(account) && post != 0L) {
                                stack.removeLast(); stack.addLast(Target(hash(account), post, WeakReference(activity)))
                            }
                        }
                    }
                }.onFailure { fail("selected", it) }
                result
            }
            handles += api.hook(native.createMenu).setId("blackearstud.moments.fake_like.menu").intercept { chain ->
                if (!enabled() || bool(HIDE)) return@intercept chain.proceed()
                val stack = pending.get() ?: ArrayDeque<Target?>().also(pending::set)
                stack.addLast(null)
                val result = try { chain.proceed() } catch (error: Throwable) {
                    stack.removeLast(); if (stack.isEmpty()) pending.remove(); throw error
                }
                val target = stack.removeLast(); if (stack.isEmpty()) pending.remove()
                if (target != null) runCatching {
                    val menu = chain.args.getOrNull(0) as? ContextMenu
                    if (menu != null && menu.findItem(MENU_ID) == null && current(target)) {
                        val item = menu.add(0, MENU_ID, 20, title())
                        menus[item] = MenuBinding(WeakReference(item), target)
                        // Native menu dispatch supports MenuItem listeners; exact identity remains our authority.
                        item.setOnMenuItemClickListener { clicked -> consume(clicked) }
                    }
                }.onFailure { fail("menu", it) }
                result
            }
            handles += api.hook(native.click).setId("blackearstud.moments.fake_like.click").intercept { chain ->
                val item = chain.args.getOrNull(0) as? MenuItem
                if (item != null && consume(item)) null else chain.proceed()
            }
            installImprove(loader, handles)
            try { uiRefresh = MomentsFakeLikeUiRefresh(loader, ::enabled, ::account, ::hit, report) }
            catch (error: Throwable) { fail("ui_install", error) }
            enqueue {
                synchronized(lock) { ensureLoaded() }
                refreshSaved()
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
        safeReport("moments_fake_like.installed.presentation_only")
    }

    /** Synchronous IO action. Only current-account module metadata is removed; real likes remain byte-for-byte native. */
    fun clearLocalLikes(): Boolean = try {
        val currentAccount = account()
        if (!MomentsFakeLikeRules.id(currentAccount)) return false
        val prefix = hash(currentAccount) + ":"
        val removed = synchronized(lock) {
            ensureLoaded()
            if (account() != currentAccount) return false
            val raw = disk ?: return false
            val keys = entries.keys.filter { it.startsWith(prefix) }
            val edit = raw.edit(); keys.forEach(edit::remove)
            if (!edit.commit()) return false
            keys.forEach(entries::remove)
            keys.mapNotNull { it.substringAfter(':').toLongOrNull() }
        }
        removed.forEach { requestRefresh(currentAccount, it) }
        true
    } catch (error: Exception) { fail("clear", error); false }

    private fun consume(item: MenuItem): Boolean {
        if (handled[item]?.get() === item) return true
        val binding = menus[item]?.takeIf { it.item.get() === item } ?: return false
        val target = binding.target
        menus.remove(item); handled[item] = WeakReference(item) // consume once, even if native dispatches again
        if (!enabled() || bool(HIDE) || !current(target)) return true
        val activity = target.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return true
        val include = bool(NONFRIENDS)
        if (bool(AUTO)) saveSelection(target, emptySet(), include, true)
        else MomentsContactPicker.show(activity, loader, saved(target).mapTo(linkedSetOf()) { it.id }, include) { selected ->
            if (current(target) && enabled()) saveSelection(target, selected, include, false)
        }
        return true
    }

    /** Observe gestures across the complete SNS row, then invoke its native more-button click. */
    private fun installMoreMenuSwipe(loader: ClassLoader, handles: MutableList<XposedInterface.HookHandle>) {
        if (!swipeInstalled.compareAndSet(false, true)) return
        try {
            val holderClass = loader.loadClass("com.tencent.mm.plugin.sns.ui.item.BaseTimeLineItem\$BaseViewHolder")
            val baseItem = loader.loadClass("com.tencent.mm.plugin.sns.ui.item.BaseTimeLineItem")
            val snsInfo = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
            val timeLine = loader.loadClass("com.tencent.mm.protocal.protobuf.TimeLineObject")
            val adapter = loader.loadClass("com.tencent.mm.plugin.sns.ui.iu")
            val vending = loader.loadClass("com.tencent.mm.plugin.sns.ui.uu")
            val bind = baseItem.getDeclaredMethod("n", holderClass, Int::class.javaPrimitiveType, snsInfo,
                timeLine, Int::class.javaPrimitiveType, adapter, vending)
            check(bind.returnType == Void.TYPE && !Modifier.isStatic(bind.modifiers))
            val moreButton = holderClass.getDeclaredField("M").apply {
                check(type == android.widget.ImageView::class.java)
                isAccessible = true
            }
            val rowRoot = holderClass.getDeclaredField("h").apply {
                check(type == View::class.java)
                isAccessible = true
            }
            val isAd = findField(holderClass, "isAd").apply {
                check(type == Boolean::class.javaPrimitiveType)
                isAccessible = true
            }
            handles += api.hook(bind).setId("blackearstud.moments.fake_like.swipe_menu.bind").intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val holder = chain.args.getOrNull(0)?.takeIf(holderClass::isInstance) ?: return@runCatching
                    val view = moreButton.get(holder) as? View ?: return@runCatching
                    val root = rowRoot.get(holder) as? View ?: return@runCatching
                    // Recycler rows are reused. Clear any earlier mapping before checking ad/visibility state.
                    swipeBindings.remove(root)
                    if (isAd.getBoolean(holder)) { MomentsSwipeDiagnostics.hit("legacy_skip_ad"); return@runCatching }
                    if (view.tag !== holder) { MomentsSwipeDiagnostics.hit("legacy_skip_tag"); return@runCatching }
                    if (!view.isClickable || view.visibility != View.VISIBLE) { MomentsSwipeDiagnostics.hit("legacy_skip_button"); return@runCatching }
                    val dispatchOwner = installSwipeDispatch(root, handles)
                    swipeBindings[root] = SwipeBinding(dispatchOwner,
                        MoreMenuSwipeListener(view, ::swipeMenuEnabled) {
                            MomentsSwipeDiagnostics.hit("trigger")
                            hit("swipe_menu_triggered")
                        })
                    MomentsSwipeDiagnostics.hit("legacy_bound")
                    hit("swipe_menu_listener_bound")
                }.onFailure { fail("swipe_menu_bind", it) }
                result
            }
            MomentsSwipeDiagnostics.hit("legacy_install")
            hit("swipe_menu_installed")
        } catch (error: Throwable) {
            swipeInstalled.set(false)
            MomentsSwipeDiagnostics.error("legacy_install", error)
            fail("swipe_menu_install", error)
        }
    }

    /** Bind improved timeline rows (WeChat 8.0.80/8.0.81): row root is the item View itself. */
    private fun installImproveSwipe(loader: ClassLoader, handles: MutableList<XposedInterface.HookHandle>) {
        if (!improveSwipeInstalled.compareAndSet(false, true)) return
        try {
            val rowBase = loader.loadClass("gp4.m1")
            val rowSuper = loader.loadClass("fp4.o2")
            improveCommentViewClass = loader.loadClass("com.tencent.mm.plugin.sns.ui.improve.view.ImproveCommentView")
            installSwipeDispatch(improveCommentViewClass!!, handles)
            val constructor = rowBase.getDeclaredConstructor(Context::class.java)
            check(!Modifier.isStatic(constructor.modifiers))
            val commentImage = loader.loadClass("fp4.d2").getMethod("getCommentImage").apply {
                check(returnType == android.widget.ImageView::class.java && !Modifier.isStatic(modifiers))
            }
            val listItem = rowSuper.getMethod("getImproveListItem").apply { check(!Modifier.isStatic(modifiers)) }
            val model = listItem.returnType.getMethod("n").apply { check(!Modifier.isStatic(modifiers)) }
            val isAd = model.returnType.getMethod("isAd").apply {
                check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
            }
            val adCheck: (View) -> Boolean = { row ->
                runCatching {
                    if (!rowSuper.isInstance(row)) return@runCatching true
                    val item = listItem.invoke(row) ?: return@runCatching true
                    val value = model.invoke(item) ?: return@runCatching true
                    (isAd.invoke(value) as? Boolean) != true
                }.getOrDefault(true)
            }
            handles += api.hook(constructor).setId("blackearstud.moments.fake_like.swipe_menu.improve_ctor").intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val row = chain.thisObject as? View ?: return@runCatching
                    val button = commentImage.invoke(row) as? View ?: return@runCatching
                    val dispatchOwner = installSwipeDispatch(row, handles)
                    swipeBindings[row] = SwipeBinding(dispatchOwner,
                        MoreMenuSwipeListener(button, ::swipeMenuEnabled, adCheck) {
                            MomentsSwipeDiagnostics.hit("trigger")
                            hit("swipe_menu_triggered")
                        })
                    MomentsSwipeDiagnostics.hit("improve_bound")
                }.onFailure {
                    MomentsSwipeDiagnostics.error("improve_bind", it)
                    fail("swipe_menu_improve_bind", it)
                }
                result
            }
            MomentsSwipeDiagnostics.hit("improve_install")
        } catch (error: Throwable) {
            improveSwipeInstalled.set(false)
            MomentsSwipeDiagnostics.error("improve_install", error)
            fail("swipe_menu_improve_install", error)
        }
    }

    private fun installSwipeDispatch(root: View, handles: MutableList<XposedInterface.HookHandle>): Class<*> {
        return installSwipeDispatch(root.javaClass, handles)
    }

    private fun installSwipeDispatch(type: Class<*>, handles: MutableList<XposedInterface.HookHandle>): Class<*> {
        val dispatch = type.getMethod("dispatchTouchEvent", MotionEvent::class.java).apply {
            check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
            isAccessible = true
        }
        val owner = dispatch.declaringClass
        if (!swipeDispatchOwners.add(owner)) return owner
        try {
            val hookId = "blackearstud.moments.fake_like.swipe_menu.row_dispatch_" + owner.name.replace('.', '_').replace('$', '_')
            handles += api.hook(dispatch).setId(hookId).intercept { chain ->
                val target = chain.thisObject as? View ?: return@intercept chain.proceed()
                val resolved = resolveSwipeTarget(target, owner) ?: return@intercept chain.proceed()
                val event = chain.args.getOrNull(0) as? MotionEvent ?: return@intercept chain.proceed()
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    MomentsSwipeDiagnostics.hit(if (resolved.commentFallback) "comment_fallback" else "dispatch")
                    if (resolved.commentFallback) MomentsSwipeDiagnostics.commentPath(target.javaClass.simpleName, resolved.depth)
                }
                val gesture = resolved.binding.gesture
                val gestureEvent = if (target === resolved.root) event else MotionEvent.obtain(event).also { copy ->
                    val targetLocation = IntArray(2)
                    val rootLocation = IntArray(2)
                    runCatching {
                        target.getLocationOnScreen(targetLocation)
                        resolved.root.getLocationOnScreen(rootLocation)
                        copy.offsetLocation((targetLocation[0] - rootLocation[0]).toFloat(),
                            (targetLocation[1] - rootLocation[1]).toFloat())
                    }
                }
                val handled = try { gesture.onTouch(resolved.root, gestureEvent) }
                    finally { if (gestureEvent !== event) gestureEvent.recycle() }
                if (!handled) return@intercept chain.proceed()
                if (gesture.takeChildCancel()) {
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    try { chain.proceed(chain.args.toTypedArray().also { it[0] = cancel }) }
                    finally { cancel.recycle() }
                }
                true
            }
        } catch (error: Throwable) {
            swipeDispatchOwners.remove(owner)
            throw error
        }
        return owner
    }

    private data class ResolvedSwipeTarget(
        val root: View,
        val binding: SwipeBinding,
        val depth: Int,
        val commentFallback: Boolean
    )

    /** Comment rows are also checked as a fallback, so a nested comment target can use its enclosing SNS row. */
    private fun resolveSwipeTarget(target: View, owner: Class<*>): ResolvedSwipeTarget? {
        swipeBindings[target]?.let { binding ->
            return if (binding.dispatchOwner === owner) ResolvedSwipeTarget(target, binding, 0, false) else null
        }
        val commentClass = improveCommentViewClass ?: return null
        var current: View? = target
        var depth = 0
        var insideComment = commentClass.isInstance(target)
        while (current != null) {
            if (current !== target && commentClass.isInstance(current)) insideComment = true
            val binding = swipeBindings[current]
            if (binding != null) {
                if (!insideComment) return null
                return ResolvedSwipeTarget(current, binding, depth, true)
            }
            current = current.parent as? View
            depth++
        }
        return null
    }

    private fun swipeMenuEnabled() = bool(SWIPE_MENU)

    private fun findField(type: Class<*>, name: String): Field {
        var current: Class<*>? = type
        while (current != null) {
            val field = try { current.getDeclaredField(name) } catch (_: NoSuchFieldException) { null }
            if (field != null) return field
            current = current.superclass
        }
        error("Missing host field")
    }

    private class MoreMenuSwipeListener(
        clickTarget: View,
        private val enabled: () -> Boolean,
        private val allowed: (View) -> Boolean = { true },
        private val onTriggered: () -> Unit
    ) {
        private val clickTarget = WeakReference(clickTarget)
        private var startX = 0f
        private var startY = 0f
        private var threshold = 0f
        private var touchSlop = 0f
        private var tracking = false
        private var claimed = false
        private var cancelled = false
        private var parentInterceptLocked = false
        private var childCancelPending = false
        private var lastDownTime = Long.MIN_VALUE
        private var lastEventTime = Long.MIN_VALUE
        private var lastAction = -1

        fun onTouch(view: View, event: MotionEvent): Boolean {
            // A hooked parent and its nested comment view see the same gesture; process each event once.
            if (event.downTime == lastDownTime && event.eventTime == lastEventTime && event.actionMasked == lastAction) {
                return claimed
            }
            lastDownTime = event.downTime
            lastEventTime = event.eventTime
            lastAction = event.actionMasked
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    reset()
                    val button = clickTarget.get()
                    if (!enabled() || !view.isEnabled || view.visibility != View.VISIBLE ||
                        button == null || !button.isEnabled || !button.isClickable || button.visibility != View.VISIBLE) return false
                    if (!allowed(view)) { MomentsSwipeDiagnostics.hit("skip_ad"); return false }
                    MomentsSwipeDiagnostics.hit("down")
                    touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
                    threshold = maxOf(view.resources.displayMetrics.density * 24f, touchSlop * 2f)
                    startX = event.x
                    startY = event.y
                    tracking = true
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    parentInterceptLocked = true
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!tracking) return claimed
                    val dx = event.x - startX
                    val dy = event.y - startY
                    val horizontal = abs(dx)
                    val vertical = abs(dy)
                    if (vertical > maxOf(touchSlop * 1.5f, horizontal * 0.65f)) {
                        releaseParent(view)
                        reset()
                        return false
                    }
                    if (dx > touchSlop && dx > maxOf(touchSlop, vertical * 1.5f)) {
                        releaseParent(view)
                        tracking = false
                        return false
                    }
                    if (dx <= -threshold && -dx > maxOf(touchSlop, vertical * 1.5f)) {
                        tracking = false
                        claimed = true
                        MomentsSwipeDiagnostics.hit("claim")
                        childCancelPending = true
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        clickTarget.get()?.isPressed = false
                        clickTarget.get()?.cancelLongPress()
                        view.cancelLongPress()
                        return true
                    }
                    return false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (tracking || claimed) {
                        tracking = false
                        cancelled = true
                    }
                    if (!claimed) releaseParent(view)
                    return claimed
                }
                MotionEvent.ACTION_UP -> {
                    val consume = claimed
                    val button = clickTarget.get()
                    val trigger = claimed && !cancelled && enabled() && view.isEnabled && allowed(view) &&
                        button != null && button.isEnabled && button.isClickable && button.visibility == View.VISIBLE
                    releaseParent(view)
                    reset()
                    if (consume) {
                        if (trigger) { onTriggered(); clickTarget.get()?.performClick() }
                    }
                    return consume
                }
                MotionEvent.ACTION_CANCEL -> {
                    val consume = claimed
                    releaseParent(view)
                    reset()
                    return consume
                }
                else -> return claimed
            }
        }

        private fun reset() {
            startX = 0f
            startY = 0f
            threshold = 0f
            touchSlop = 0f
            tracking = false
            claimed = false
            cancelled = false
            parentInterceptLocked = false
        }

        fun takeChildCancel(): Boolean = childCancelPending.also { childCancelPending = false }

        private fun releaseParent(view: View) {
            if (parentInterceptLocked) {
                view.parent?.requestDisallowInterceptTouchEvent(false)
                parentInterceptLocked = false
            }
        }
    }
    private fun saveSelection(target: Target, selected: Set<String>, include: Boolean, automatic: Boolean) {
        enqueue {
            if (!current(target) || !enabled()) return@enqueue
            val rawSelf = account()
            val candidates = MomentsContactPicker.load(loader, include)
            val wanted = MomentsFakeLikeRules.select(candidates, selected, excluded(), rawSelf, include,
                bool(RANDOM), automatic, int(COUNT, 10).coerceIn(1, 500))
            val success = synchronized(lock) {
                if (!current(target) || !enabled()) return@synchronized false
                ensureLoaded()
                val key = key(target.account, target.post)
                val next = LinkedHashMap(entries)
                if (wanted.isEmpty()) next.remove(key) else next[key] = Saved(System.currentTimeMillis(), wanted)
                trim(next)
                val raw = disk ?: return@synchronized false
                val edit = raw.edit()
                (entries.keys - next.keys).forEach(edit::remove)
                if (key in next) edit.putString(key, encode(next.getValue(key))) else edit.remove(key)
                if (!edit.commit()) false else { entries.clear(); entries.putAll(next); true }
            }
            if (success && current(target)) requestRefresh(rawSelf, target.post)
            main.post {
                if (!current(target)) return@post
                target.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed }?.let {
                    Toast.makeText(it, if (success) "本机模拟名单已保存；仅本地显示，不会真实点赞" else "本机模拟保存失败，原名单未改变", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Improve reads R0's cached presentation tuples, not the legacy F0/ou.U result. */
    private fun installImprove(loader: ClassLoader, handles: MutableList<XposedInterface.HookHandle>) {
        try {
            val view = Improve(loader)
            handles += api.hook(view.likes).setId("blackearstud.moments.fake_like.improve").intercept { chain ->
                val original = chain.proceed() // native result/exception exactly once
                if (!enabled()) original else try { mergeImprove(view, chain.thisObject, original) ?: original }
                catch (error: Throwable) { fail("improve_merge", error); original }
            }
            // R0 is final and tiny. Invalidate only its six verified display consumers,
            // including the empty-list gate that creates the interaction container.
            for (caller in view.callers) try {
                if (!api.deoptimize(caller)) hit("improve_deopt_failed")
            } catch (error: Throwable) { fail("improve_deopt", error) }
            hit("improve_installed")
        } catch (error: Throwable) { fail("improve_install", error) }
    }

    private fun mergeImprove(view: Improve, model: Any?, original: Any?): Any? {
        if (model == null || !view.model.isInstance(model) || original == null || !view.list.isInstance(original)) return null
        val self = account()
        if (!MomentsFakeLikeRules.id(self) || view.ad.invoke(model) == true) return null
        val post = view.post.invoke(model) as? Long ?: return null
        val info = view.info.invoke(model) ?: return null
        if (post == 0L || !native.info.isInstance(info) || native.post.getLong(info) != post || native.isAd.invoke(info) == true) return null
        val owner = view.owner.invoke(model) as? String ?: return null
        if (owner.isBlank() || owner.length > 512 || view.recordOwner.get(info) != owner ||
            view.local.getInt(info) !in setOf(0, 2) || view.source.getInt(info) and (2 or 4 or 8 or 128) == 0) return null
        val fake = saved(Target(hash(self), post, WeakReference(null))).filter { it.friend || bool(NONFRIENDS) }
        if (fake.isEmpty()) return null
        val size = view.size.invoke(original) as Int
        if (size !in 0..5000) return null
        val tuples = ArrayList<Any>(size + fake.size)
        val real = HashSet<String>()
        for (index in 0 until size) {
            val tuple = view.get.invoke(original, index) ?: return null
            if (!view.tuple.isInstance(tuple)) return null
            val id = view.value.invoke(tuple, 0) as? String ?: return null
            tuples.add(tuple); real.add(id)
        }
        val added = MomentsFakeLikeRules.added(real, fake, excluded(), self)
        if (added.isEmpty()) return null
        for (like in added) tuples.add(checkNotNull(view.createTuple.invoke(null, like.id, like.name, "", "")))
        if (!enabled() || account() != self) return null
        // Never mutate the native wrapper, tuples, f2 lazy cache, a1(), or SnsInfo.
        return view.createList.newInstance(tuples, null).also { hit("improve_rendered") }
    }

    private fun requestRefresh(account: String, post: Long) {
        try { uiRefresh?.request(account, post) } catch (error: Throwable) { fail("ui_request", error) }
    }

    private fun refreshSaved() {
        val self = account()
        if (!MomentsFakeLikeRules.id(self) || !enabled()) return
        val prefix = hash(self) + ":"
        val posts = synchronized(lock) { entries.keys.filter { it.startsWith(prefix) }.mapNotNull { it.substringAfter(':').toLongOrNull() } }
        posts.forEach { requestRefresh(self, it) }
    }

    /** Exposed internally for semantic tests: all modifications land on a deep copy, never on native args/model/record. */
    internal fun merge(args: List<Any?>): Any? {
        if (!enabled()) return null
        if (args.size != 10 || !native.info.isInstance(args[0]) || !native.sns.isInstance(args[1])) return null
        val info = args[0] ?: return null
        if (native.isAd.invoke(info) == true) return null
        val post = native.post.getLong(info)
        val source = args[1] ?: return null
        if (post == 0L || native.protoId.getLong(source) != post) return null
        val self = account()
        if (!MomentsFakeLikeRules.id(self)) return null
        val target = Target(hash(self), post, WeakReference(null))
        val fake = saved(target).filter { it.friend || bool(NONFRIENDS) }
        if (fake.isEmpty()) return null
        val original = native.likes.get(source) as? List<*> ?: return null
        val real = original.mapNotNullTo(hashSetOf()) { node -> node?.takeIf(native.node::isInstance)?.let { native.username.get(it) as? String } }
        val added = MomentsFakeLikeRules.added(real, fake, excluded(), self)
        if (added.isEmpty()) return null
        val bytes = native.toBytes.invoke(source) as? ByteArray ?: return null
        if (bytes.size > 2_000_000) return null
        val copy = native.parse.invoke(native.sns.getConstructor().newInstance(), bytes.copyOf())
        check(native.sns.isInstance(copy) && copy !== source)
        @Suppress("UNCHECKED_CAST") val list = native.likes.get(copy) as? LinkedList<Any> ?: return null
        for (like in added) {
            val node = native.node.getConstructor().newInstance()
            native.username.set(node, like.id); native.nickname.set(node, like.name)
            native.nodeType.setInt(node, 1); native.nodeTime.setInt(node, (System.currentTimeMillis() / 1000).toInt())
            list.add(node)
        }
        native.likeCount.setInt(copy, (maxOf(native.likeCount.getInt(source), original.size).toLong() + added.size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        native.listCount.setInt(copy, list.size)
        return copy
    }
    private fun saved(target: Target): List<MomentsFakeLikeRules.Like> = synchronized(lock) {
        val value = entries[key(target.account, target.post)] ?: return emptyList()
        if (System.currentTimeMillis() - value.at !in 0..TTL) emptyList() else value.likes.toList()
    }
    private fun ensureLoaded() {
        if (loaded) return
        val raw = host.getSharedPreferences("blackearstud.moments.fake_likes.v1", Context.MODE_PRIVATE)
        val parsed = LinkedHashMap<String, Saved>()
        for ((key, value) in raw.all.entries.take(MAX_POSTS * 2)) {
            if (!key.matches(Regex("[a-f0-9]{64}:-?[0-9]{1,20}"))) continue
            val entry = runCatching { decode(value as? String ?: "") }.getOrNull() ?: continue
            parsed[key] = entry
        }
        trim(parsed); disk = raw; entries.clear(); entries.putAll(parsed); loaded = true
    }
    private fun trim(values: LinkedHashMap<String, Saved>) {
        val now = System.currentTimeMillis()
        values.entries.removeIf { now - it.value.at !in 0..TTL }
        while (values.size > MAX_POSTS || values.values.sumOf { it.likes.size } > 10000)
            values.entries.minByOrNull { it.value.at }?.let { values.remove(it.key) }
    }
    private fun encode(saved: Saved): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeLong(saved.at); out.writeInt(saved.likes.size)
            saved.likes.forEach { out.writeUTF(it.id); out.writeUTF(it.name.take(128)); out.writeBoolean(it.friend) }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
    private fun decode(raw: String): Saved? {
        if (raw.length !in 1..400_000) return null
        DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(raw))).use { input ->
            val at = input.readLong(); val count = input.readInt()
            if (System.currentTimeMillis() - at !in 0..TTL || count !in 1..500) return null
            val likes = (0 until count).map {
                val id = input.readUTF(); val name = input.readUTF(); val friend = input.readBoolean()
                require(MomentsFakeLikeRules.id(id) && name.length <= 128)
                MomentsFakeLikeRules.Like(id, name, friend)
            }
            if (input.available() != 0 || likes.map { it.id }.toSet().size != likes.size) return null
            return Saved(at, likes)
        }
    }
    private fun current(target: Target) = runCatching { hash(account()) == target.account }.getOrDefault(false)
    private fun account(): String = native.self.invoke(null) as? String ?: ""
    private fun enabled() = bool(ENABLE)
    private fun bool(key: String) = runCatching { prefs?.getBoolean(key, false) == true }.getOrDefault(false)
    private fun int(key: String, default: Int) = runCatching { prefs?.getInt(key, default) ?: default }.getOrDefault(default)
    private fun excluded() = runCatching { prefs?.getString(EXCLUDED, "").orEmpty().lineSequence().take(512).toSet() }.getOrDefault(emptySet())
    private fun title() = runCatching { prefs?.getString(TITLE, "伪集赞[黑耳钉]").orEmpty().takeIf { it.length in 1..40 } ?: "伪集赞[黑耳钉]" }.getOrDefault("伪集赞[黑耳钉]")
    private fun enqueue(action: () -> Unit) {
        try { worker.execute { try { action() } catch (error: Throwable) { fail("worker", error) } } }
        catch (error: RuntimeException) { fail("queue", error) }
    }
    private fun fail(stage: String, error: Throwable) { if (warnings.add(stage)) safeReport("moments_fake_like.$stage type=${error.javaClass.name}") }
    private fun safeReport(code: String) { runCatching { report(code, null) } }
    private fun key(account: String, post: Long) = "$account:$post"
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun hit(stage: String) { if (warnings.add("hit:$stage")) safeReport("moments_fake_like.$stage") }

    private class Improve(loader: ClassLoader) {
        val model = loader.loadClass("jp4.p")
        val list = loader.loadClass("o06.c")
        val tuple = loader.loadClass("u06.j")
        val likes = model.getDeclaredMethod("Q0").apply { check(returnType == list && !Modifier.isStatic(modifiers)) }
        val post = model.getMethod("y0").apply { check(returnType == Long::class.javaPrimitiveType) }
        val owner = model.getMethod("getUserName").apply { check(returnType == String::class.java) }
        val info = model.getDeclaredMethod("X0").apply { check(returnType.name == "com.tencent.mm.plugin.sns.storage.SnsInfo") }
        val ad = model.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val recordOwner = loader.loadClass("tm.ua").getDeclaredField("field_userName").apply { check(type == String::class.java); isAccessible = true }
        val local = loader.loadClass("tm.ua").getDeclaredField("field_localFlag").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val source = loader.loadClass("tm.ua").getDeclaredField("field_sourceType").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val size = list.getDeclaredMethod("b").apply { check(returnType == Int::class.javaPrimitiveType) }
        val get = list.getDeclaredMethod("a", Int::class.javaPrimitiveType).apply { check(returnType == Any::class.java) }
        val value = tuple.getDeclaredMethod("a", Int::class.javaPrimitiveType).apply { check(returnType == Any::class.java) }
        val createTuple = tuple.getDeclaredMethod("e", Any::class.java, Any::class.java, Any::class.java, Any::class.java).apply {
            check(Modifier.isStatic(modifiers) && returnType.name == "u06.d")
        }
        val createList = list.getConstructor(List::class.java, loader.loadClass("o06.b"))
        private val interaction = loader.loadClass("com.tencent.mm.plugin.sns.ui.improve.view.ImproveInteractionLayout")
        private val measure = loader.loadClass("fp4.d1")
        val callers: List<Method> = listOf(
            interaction.getDeclaredMethod("setupLikeLayout", model), interaction.getDeclaredMethod("setupDivider", model),
            loader.loadClass("fp4.o2").getDeclaredMethod("q"),
            measure.getDeclaredMethod("H", measure, loader.loadClass("p16.s0"), loader.loadClass("lp4.b"),
                Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, loader.loadClass("kotlin.coroutines.Continuation")),
            loader.loadClass("com.tencent.mm.plugin.sns.ui.improve.component.y0").getDeclaredMethod("h", loader.loadClass("p16.s0"),
                loader.loadClass("p16.c"), Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java),
            loader.loadClass("com.tencent.mm.plugin.sns.ui.wsfold.u0").getDeclaredMethod("h", loader.loadClass("p16.s0"),
                loader.loadClass("p16.c"), Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java)
        )
    }

    private class Native(loader: ClassLoader) {
        val info = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
        val sns = loader.loadClass("com.tencent.mm.protocal.protobuf.SnsObject")
        val node = loader.loadClass("ci5.dk6")
        val self = loader.loadClass("o61.z1").getDeclaredMethod("u").also { check(Modifier.isStatic(it.modifiers) && it.returnType == String::class.java) }
        val post = loader.loadClass("tm.ua").field("field_snsId", Long::class.javaPrimitiveType!!)
        val isAd = info.getDeclaredMethod("isAd").also { check(it.returnType == Boolean::class.javaPrimitiveType) }
        val protoId = sns.field("Id", Long::class.javaPrimitiveType!!)
        val likes = sns.field("LikeUserList", LinkedList::class.java)
        val likeCount = sns.field("LikeCount", Int::class.javaPrimitiveType!!)
        val listCount = sns.field("LikeUserListCount", Int::class.javaPrimitiveType!!)
        val username = node.field("d", String::class.java)
        val nickname = node.field("e", String::class.java)
        val nodeType = node.field("g", Int::class.javaPrimitiveType!!)
        val nodeTime = node.field("i", Int::class.javaPrimitiveType!!)
        val proto = loader.loadClass("com.tencent.mm.protobuf.f")
        val parse = proto.getMethod("parseFrom", ByteArray::class.java)
        val toBytes = proto.getMethod("toByteArray")
        val render = loader.loadClass("com.tencent.mm.plugin.sns.data.a1").getDeclaredMethod("G0", info, sns, Context::class.java,
            loader.loadClass("com.tencent.mm.plugin.sns.ui.iu"), Boolean::class.javaPrimitiveType, loader.loadClass("com.tencent.mm.storage.f8"),
            String::class.java, Map::class.java, Map::class.java, List::class.java).also {
            check(Modifier.isStatic(it.modifiers) && it.returnType.name == "com.tencent.mm.plugin.sns.ui.uu")
        }
        val selected = loader.loadClass("com.tencent.mm.plugin.sns.ui.listener.c")
        val selectedActivity = selected.field("h", Activity::class.java)
        val bindSelected = selected.getDeclaredMethod("c", View::class.java, String::class.java, loader.loadClass("com.tencent.mm.protocal.protobuf.TimeLineObject"))
        val createMenu = loader.loadClass("com.tencent.mm.plugin.sns.ui.listener.h1").getDeclaredMethod("onCreateContextMenu", ContextMenu::class.java, View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = selected.getDeclaredMethod("onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType)
        val storage = loader.loadClass("com.tencent.mm.plugin.sns.model.m4").getDeclaredMethod("Fk")
        val byLocal = loader.loadClass("com.tencent.mm.plugin.sns.storage.f2").getDeclaredMethod("K2", String::class.java)
        init {
            check(bindSelected.returnType == Void.TYPE && createMenu.returnType == Void.TYPE && click.returnType == Void.TYPE)
            check(byLocal.returnType == info && storage.returnType.name == "com.tencent.mm.plugin.sns.storage.f2")
            check(parse.returnType == proto && toBytes.returnType == ByteArray::class.java)
        }
        private fun Class<*>.field(name: String, expected: Class<*>): Field = getDeclaredField(name).apply { check(type == expected); isAccessible = true }
    }
    companion object {
        private const val MENU_ID = 0x4245534c
        private const val ENABLE = "moments_fake_like_enabled"
        private const val NONFRIENDS = "moments_fake_use_nonfriends"
        private const val RANDOM = "moments_fake_random_order"
        private const val AUTO = "moments_fake_auto_select"
        private const val COUNT = "moments_fake_auto_count"
        private const val EXCLUDED = "moments_fake_excluded"
        private const val HIDE = "moments_fake_hide_menu"
        private const val TITLE = "moments_fake_menu_title"
        private const val SWIPE_MENU = "moments_fake_swipe_menu"
        private const val MAX_POSTS = 128
        private const val TTL = 30L * 24 * 60 * 60 * 1000
    }
}

/** Process-local swipe-menu counters; no user content is recorded. */
internal object MomentsSwipeDiagnostics {
    private val counters = ConcurrentHashMap<String, AtomicInteger>()
    private val errors = ConcurrentHashMap<String, String>()
    fun hit(stage: String) {
        runCatching { counters.getOrPut(stage) { AtomicInteger() }.incrementAndGet() }
        if (stage in setOf("legacy_install", "improve_install", "improve_bound", "claim", "trigger")) {
            ModuleRuntimeLogs.record("moments.swipe.$stage")
        }
    }
    fun commentPath(target: String, depth: Int) {
        // Keep the path marker fixed; class names and coordinates are never exported.
        ModuleRuntimeLogs.recordOnce("moments.swipe.comment_path")
    }
    fun error(stage: String, error: Throwable) {
        runCatching { errors[stage] = error.javaClass.simpleName }
        ModuleRuntimeLogs.record("moments.swipe.error.$stage", error)
    }
    fun summary(): String {
        fun c(key: String) = counters[key]?.get() ?: 0
        val detail = errors.entries.joinToString("，") { it.key + "=" + it.value }.take(200)
        val tail = if (detail.isEmpty()) "" else "；异常：$detail"
        return "旧版：安装" + c("legacy_install") + " 绑定" + c("legacy_bound") +
            " 跳过(广告" + c("legacy_skip_ad") + "/标签" + c("legacy_skip_tag") + "/按钮" + c("legacy_skip_button") + ")；" +
            "改进版：安装" + c("improve_install") + " 绑定" + c("improve_bound") + " 评论区回退" + c("comment_fallback") + " 跳过广告" + c("skip_ad") + "；" +
            "分发" + c("dispatch") + " 按下" + c("down") + " 左滑" + c("claim") + " 触发" + c("trigger") + tail
    }
}

/** Small process-local ring buffer. It stores event codes and exception types only, never host content. */
internal object ModuleRuntimeLogs {
    private const val LIMIT = 240
    private val lock = Any()
    private val rows = java.util.ArrayDeque<String>()
    private val once = ConcurrentHashMap.newKeySet<String>()
    private val clock = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT)
    private val safeCode = Regex("[a-z_]+(\\.[a-z_]+){0,9}")

    fun record(code: String, error: Throwable? = null) = synchronized(lock) {
        val normalized = code.take(96)
        val safe = if (safeCode.matches(normalized)) normalized else "module.runtime.event"
        val type = error?.javaClass?.simpleName?.filter { it.isLetter() }?.take(32)
        val suffix = if (type == null) "" else " type=$type"
        rows.addLast("${clock.format(Date())} $safe$suffix")
        while (rows.size > LIMIT) rows.removeFirst()
    }

    fun recordOnce(code: String) {
        if (safeCode.matches(code.take(96)) && once.add(code)) record(code)
    }

    fun recordModuleEvent(stage: String, error: Throwable?) {
        // Runtime callbacks use fixed lowercase feature/stage identifiers; reject any free-form values.
        if (stage.length <= 96 && safeCode.matches(stage)) record("module.runtime.$stage", error)
    }

    fun summary(): String = synchronized(lock) { "最近 ${rows.size} 条（仅本进程，环形保留）" }
    fun snapshot(limit: Int = 80): String = synchronized(lock) {
        rows.toList().takeLast(limit.coerceIn(1, LIMIT)).joinToString("\n")
    }
    fun exportText(): String = synchronized(lock) { rows.joinToString("\n") }
}
