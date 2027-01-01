package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.text.method.PasswordTransformationMethod
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

/** Only native, foreground WeChat controls. No process-wide text, input-method or touch hooks. */
internal class CloseFriendGestures(
    private val api: XposedInterface,
    private val host: Application,
    private val policy: CloseFriendPolicy
) {
    private val main = Handler(Looper.getMainLooper())
    private val resumed = WeakHashMap<Activity, Boolean>()
    private val windows = WeakHashMap<Activity, WeakReference<TouchCallback>>()
    private var installed = false
    private var revision = 0L
    private var queryRevision = 0L
    private val loader get() = host.classLoader
    private val footerClass by lazy { loader.loadClass(FOOTER) }
    private val talker by lazy { footerClass.getDeclaredField("d").apply { isAccessible = true } }
    private val getHome by lazy { loader.loadClass(LAUNCHER).getMethod("getHomeUI") }
    private val getTab by lazy { loader.loadClass(LAUNCHER).getMethod("getCurrentTabIndex") }
    private val titleField by lazy { getHome.returnType.getDeclaredField("e").apply { isAccessible = true } }

    @Synchronized fun install() {
        if (installed || host.packageName != "com.tencent.mm") return
        installed = true
        host.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity.javaClass.name !in pages) return
                resumed[activity] = true
                runCatching { updateWindow(activity) }
            }
            override fun onActivityPaused(activity: Activity) = release(activity)
            override fun onActivityDestroyed(activity: Activity) = release(activity)
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })
        policy.onRefresh {
            revision++
            queryRevision++
            for (a in resumed.keys.toList()) runCatching { updateWindow(a) }
        }
        runCatching { installChatCommand() }
        runCatching { installSearch(SEARCH_SUBMIT, true) }
        runCatching { installSearch(SEARCH_CHANGE, false) }
    }

    private fun release(a: Activity) {
        if (resumed.remove(a) == null) return
        if (a.javaClass.name == SEARCH) queryRevision++
        runCatching { detach(a) }
    }

    private fun active(a: Activity): Boolean = resumed[a] == true && !a.isFinishing &&
        !a.isDestroyed && a.hasWindowFocus() && a.packageName == host.packageName

    private fun visible(a: Activity, view: View): Boolean = view.isAttachedToWindow && view.isShown &&
        view.alpha > 0f && view.rootView === a.window.peekDecorView() && view.getGlobalVisibleRect(Rect())

    private fun ancestor(child: View, name: String): View? {
        var node: View? = child
        repeat(24) {
            val v = node ?: return null
            if (v.javaClass.name == name) return v
            node = v.parent as? View
        }
        return null
    }

    private fun editorAllowed(a: Activity, edit: View, type: Int): Boolean {
        if (!edit.isEnabled || !visible(a, edit) ||
            (edit as? TextView)?.transformationMethod is PasswordTransformationMethod) return false
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
            else -> edit.autofillHints?.none { it.contains("password", true) || it.contains("otp", true) ||
                it.contains("oneTimeCode", true) || it.contains("verification", true) } != false
        }
    }

    private fun chatRoot(a: Activity, footer: View): View? {
        if (a.javaClass.name !in chatPages || footer.id != FOOTER_ID || footer.javaClass !== footerClass ||
            !visible(a, footer)) return null
        val scroll = footer.parent as? View ?: return null
        if (scroll.id != SCROLL_ID || scroll.javaClass.name != CHAT_PKG + "ChattingScrollLayout") return null
        val root = ancestor(scroll, CHAT_PKG + "ChattingUILayout") ?: return null
        return root.takeIf { it.id == ROOT_ID && visible(a, it) && it.findViewById<View>(FOOTER_ID) === footer }
    }

    private fun currentId(footer: View): String? = (talker.get(footer) as? String)?.takeIf {
        it.isNotBlank() && it.length <= 512 && it.none(Char::isWhitespace)
    }

    /** Native send click, including WeChat's own enter-to-send performClick. Never react to typing a prefix. */
    private fun installChatCommand() {
        val listener = loader.loadClass(CHAT_PKG + SEND_LISTENER)
        val owner = listener.getDeclaredField("d").apply { check(type === footerClass); isAccessible = true }
        val button = footerClass.getDeclaredField("n").apply { isAccessible = true }
        val getInput = footerClass.getDeclaredMethod("getToSendEt")
        val getEditor = getInput.returnType.getDeclaredMethod("i").apply { check(returnType === View::class.java) }
        val getType = getInput.returnType.getDeclaredMethod("getInputType")
        val getText = getInput.returnType.getDeclaredMethod("getText")
        val setText = getInput.returnType.getDeclaredMethod("setText", CharSequence::class.java)
        val onClick = listener.getDeclaredMethod("onClick", View::class.java).apply { check(returnType == Void.TYPE) }
        api.hook(onClick).setId("blackearstud.close_friends.chat_command").intercept { chain ->
            var handled = false
            runCatching {
                if (Looper.myLooper() !== main.looper || !policy.options().chatCommands) return@runCatching
                val send = chain.args.singleOrNull() as? View ?: return@runCatching
                val footer = owner.get(chain.thisObject) as? View ?: return@runCatching
                if (button.get(footer) !== send || ancestor(send, FOOTER) !== footer) return@runCatching
                val a = resumed.keys.firstOrNull { it.javaClass.name in chatPages && active(it) &&
                    it.window.peekDecorView() === footer.rootView } ?: return@runCatching
                if (chatRoot(a, footer) == null) return@runCatching
                val input = getInput.invoke(footer) ?: return@runCatching
                val edit = getEditor.invoke(input) as? View ?: return@runCatching
                if (ancestor(edit, FOOTER) !== footer || !editorAllowed(a, edit, getType.invoke(input) as Int)) return@runCatching
                val value = getText.invoke(input) as? CharSequence ?: return@runCatching
                val command = commands.firstOrNull { TextUtils.equals(value, it) } ?: return@runCatching
                // Fail closed after recognition: even a policy exception must not send a private command.
                handled = true
                val id = currentId(footer) ?: return@runCatching
                val account = policy.account() ?: return@runCatching
                setText.invoke(input, "")
                if (active(a) && policy.options().chatCommands && policy.account() == account &&
                    chatRoot(a, footer) != null && currentId(footer) == id) policy.command(a, id, command)
            }
            if (handled) null else chain.proceed()
        }
    }

    private enum class SearchAction { SETTINGS, LIST, REVEAL }

    private fun searchAction(edit: EditText): SearchAction? {
        val o = policy.options()
        if (!o.searchCommands) return null
        val value = edit.text
        if (value.isEmpty()) return null
        return when {
            TextUtils.equals(value, "#reveal") -> if (o.quick) SearchAction.REVEAL else null
            TextUtils.equals(value, o.settingsCommand.ifBlank { "#hide" }) -> SearchAction.SETTINGS
            TextUtils.equals(value, o.listCommand.ifBlank { "#list" }) -> SearchAction.LIST
            else -> null
        }
    }

    private fun searchBox(a: Activity): EditText? {
        if (a.javaClass.name != SEARCH || !active(a) || !policy.options().searchCommands) return null
        val edit = a.currentFocus as? EditText ?: return null
        val bar = ancestor(edit, "com.tencent.mm.plugin.fts.ui.widget.FTSActionBarSearchView")
            ?: ancestor(edit, "com.tencent.mm.plugin.fts.ui.widget.e0") ?: return null
        if (bar.javaClass.getMethod("getEditText").invoke(bar) !== edit || !editorAllowed(a, edit, edit.inputType)) return null
        return edit
    }

    /** Only FTSMainUI's native query-change/confirm callbacks; do not attach to other EditTexts. */
    private fun installSearch(name: String, submit: Boolean) {
        val base = loader.loadClass("com.tencent.mm.plugin.fts.ui.FTSBaseMainUI")
        val method = base.getDeclaredMethod(name, String::class.java)
        check(method.returnType == if (submit) Boolean::class.javaPrimitiveType else Void.TYPE)
        api.hook(method).setId("blackearstud.close_friends.search.$name").intercept { chain ->
            var handled = false
            runCatching {
                if (Looper.myLooper() !== main.looper) return@runCatching
                val a = chain.thisObject as? Activity ?: return@runCatching
                val edit = searchBox(a) ?: return@runCatching
                val serial = ++queryRevision
                val action = searchAction(edit) ?: return@runCatching
                if (!TextUtils.equals(edit.text, chain.args.singleOrNull() as? String)) return@runCatching
                handled = true
                val weak = WeakReference(a)
                val box = WeakReference(edit)
                val account = policy.account()
                // A short pause lets a longer query replace an exact prefix. Never retain the query.
                main.postDelayed({
                    if (serial == queryRevision) runCatching actionCheck@{
                        val page = weak.get() ?: return@actionCheck
                        val target = box.get() ?: return@actionCheck
                        if (policy.account() != account || searchBox(page) !== target || searchAction(target) != action)
                            return@actionCheck
                        target.text.clear()
                        (page.getSystemService(InputMethodManager::class.java))?.hideSoftInputFromWindow(target.windowToken, 0)
                        when (action) {
                            SearchAction.REVEAL -> policy.quickReveal(page)
                            else -> policy.open(page, action == SearchAction.LIST)
                        }
                    }
                }, if (submit) 0L else 350L)
            }
            if (!handled) chain.proceed() else if (submit) true else null
        }
    }

    private fun updateWindow(a: Activity) {
        if (a.javaClass.name !in chatPages) return
        val o = policy.options()
        if (!o.history && !o.chatCommands && (!o.quick || a.javaClass.name != LAUNCHER)) { detach(a); return }
        val callback = a.window.callback ?: return
        val old = windows[a]?.get()
        old?.reset()
        if (old === callback) { old.updateCover(); return }
        old?.dispose()
        val observer = TouchCallback(a, callback)
        a.window.callback = observer
        windows[a] = WeakReference(observer)
        observer.watch()
    }

    private fun detach(a: Activity) {
        val observer = windows.remove(a)?.get() ?: return
        observer.dispose()
        if (a.window.callback === observer) a.window.callback = observer.native
    }

    private class Hit(val view: WeakReference<View>, val id: String?, val account: String, val revision: Long) {
        fun same(other: Hit?) = other != null && other.view.get() === view.get() && id == other.id &&
            account == other.account && revision == other.revision
    }

    private fun contains(a: Activity, view: View, x: Float, y: Float): Boolean {
        if (!visible(a, view)) return false
        val rect = Rect()
        return view.getGlobalVisibleRect(rect) && rect.contains(x.toInt(), y.toInt())
    }

    private fun hit(a: Activity, x: Float, y: Float): Hit? {
        if (!active(a)) return null
        val o = policy.options()
        val list = a.findViewById<View>(LIST_ID)
        if (list != null && visible(a, list)) {
            if (list.javaClass.name != "com.tencent.mm.ui.chatting.view.MMChattingListView" ||
                !contains(a, list, x, y)) return null
            val root = ancestor(list, CHAT_PKG + "ChattingUILayout") ?: return null
            val footer = root.findViewById<View>(FOOTER_ID) ?: return null
            if (chatRoot(a, footer) !== root) return null
            val id = currentId(footer) ?: return null
            if (!policy.historyHidden(id)) return null
            return Hit(WeakReference(list), id, policy.account() ?: return null, revision)
        }
        if (!o.quick || a.javaClass.name != LAUNCHER || getTab.invoke(null) != 0) return null
        val title = titleField.get(getHome.invoke(a)) as? TextView ?: return null
        if (!contains(a, title, x, y) || policy.ids().isEmpty()) return null
        return Hit(WeakReference(title), null, policy.account() ?: return null, revision)
    }

    /** Only a verified, masked chat list consumes its gestures. Other input stays native. */
    private inner class TouchCallback(a: Activity, val native: Window.Callback) : Window.Callback by native {
        private val page = WeakReference(a)
        private val slop = ViewConfiguration.get(a).scaledTouchSlop
        var enabled = true
        private var down: Hit? = null
        private var last: Hit? = null
        private var x = 0f
        private var y = 0f
        private var count = 0
        private var start = 0L
        private var hold: Runnable? = null
        private var consume = false
        private var covered = WeakReference<View>(null)
        private var accessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        private val curtain = android.graphics.drawable.ColorDrawable()
        private val layout = android.view.ViewTreeObserver.OnGlobalLayoutListener { updateCover() }

        fun watch() {
            page.get()?.window?.decorView?.viewTreeObserver?.addOnGlobalLayoutListener(layout)
            updateCover()
        }
        fun dispose() {
            enabled = false; reset(); clearCover()
            page.get()?.window?.peekDecorView()?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layout)
        }
        private fun clearCover() {
            val old = covered.get() ?: return
            old.overlay.remove(curtain)
            if (old.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
                old.importantForAccessibility = accessibility
            covered.clear()
        }
        // SQL filters do not invalidate rows already held by the native adapter. Cover only the
        // verified history area, not the input bar; restore the exact old accessibility setting.
        fun updateCover() {
            val target = runCatching {
                val activity = page.get() ?: return@runCatching null
                if (!enabled || resumed[activity] != true || (!policy.options().history && !policy.options().chatCommands)) return@runCatching null
                val list = activity.findViewById<View>(LIST_ID) ?: return@runCatching null
                if (list.javaClass.name != "com.tencent.mm.ui.chatting.view.MMChattingListView" || !visible(activity, list)) return@runCatching null
                val root = ancestor(list, CHAT_PKG + "ChattingUILayout") ?: return@runCatching null
                val footer = root.findViewById<View>(FOOTER_ID) ?: return@runCatching null
                if (chatRoot(activity, footer) !== root) return@runCatching null
                val id = currentId(footer) ?: return@runCatching null
                list.takeIf { policy.historyHidden(id) }
            }.getOrNull()
            if (covered.get() !== target) clearCover()
            if (target == null) return
            if (covered.get() == null) {
                val dark = target.resources.configuration.uiMode and 0x30 == 0x20
                curtain.color = if (dark) 0xff161616.toInt() else 0xffededed.toInt()
                accessibility = target.importantForAccessibility
                covered = WeakReference(target)
                target.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                target.overlay.add(curtain)
            }
            curtain.setBounds(0, 0, target.width, target.height)
        }

        fun reset() {
            hold?.let { main.removeCallbacks(it) }
            hold = null
            down = null
            last = null
            count = 0
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (enabled) runCatching {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    consume = false
                    if (covered.get() != null) {
                        updateCover()
                        val list = covered.get(); val a = page.get()
                        consume = list != null && a != null && contains(a, list, event.x, event.y)
                    }
                }
                observe(event)
            }.onFailure { reset() }
            if (enabled && consume) {
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) consume = false
                return true
            }
            return native.dispatchTouchEvent(event)
        }

        private fun observe(e: MotionEvent) {
            val a = page.get() ?: return reset()
            if (e.pointerCount != 1 || e.actionMasked == MotionEvent.ACTION_CANCEL ||
                e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) return reset()
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val target = hit(a, e.x, e.y) ?: return reset()
                if (down != null || !target.same(last)) reset()
                down = target
                x = e.x
                y = e.y
                if (target.id == null) {
                    val weak = WeakReference(this)
                    val task = Runnable { weak.get()?.longPress(target) }
                    hold = task
                    main.postAtTime(task, e.downTime + policy.options().longPressMs.coerceIn(200, 3000))
                }
                return
            }
            val target = down ?: return
            if (abs(e.x - x) > slop || abs(e.y - y) > slop) return reset()
            if (e.actionMasked != MotionEvent.ACTION_UP) return
            if (!target.same(hit(a, e.x, e.y))) return reset()
            hold?.let { main.removeCallbacks(it) }
            hold = null
            down = null
            val o = policy.options()
            val id = target.id
            val duration = e.eventTime - e.downTime
            if (id == null && duration >= o.longPressMs.coerceIn(200, 3000)) {
                reset(); policy.quickReveal(a); return
            }
            if (duration > ViewConfiguration.getLongPressTimeout()) return reset()
            val window = if (id == null) 800 else o.historyWindowMs.coerceIn(300, 5000)
            if (count == 0 || e.eventTime - start > window) { count = 0; start = e.eventTime }
            last = target
            count++
            if (count < (if (id == null) o.quickTaps else o.historyTaps).coerceIn(2, 8)) return
            reset()
            if (id == null) policy.quickReveal(a) else policy.showHistory(a, id)
        }

        private fun longPress(target: Hit) {
            if (down !== target || !enabled) return
            reset()
            runCatching {
                val a = page.get() ?: return@runCatching
                if (target.same(hit(a, x, y))) policy.quickReveal(a)
            }
        }
    }

    private companion object {
        const val LAUNCHER = "com.tencent.mm.ui.LauncherUI"
        const val CHAT = "com.tencent.mm.ui.chatting.ChattingUI"
        const val SEARCH = "com.tencent.mm.plugin.fts.ui.FTSMainUI"
        const val CHAT_PKG = "com.tencent.mm.pluginsdk.ui.chat."
        const val FOOTER = CHAT_PKG + "ChatFooter"
        val chatPages = setOf(LAUNCHER, CHAT)
        val pages = chatPages + SEARCH
        val commands = listOf("#del", "#hide", "#show", "#copyId")
        const val SEND_LISTENER = "z1"
        const val SEARCH_CHANGE = "m5"
        const val SEARCH_SUBMIT = "J5"
        const val ROOT_ID = 0x7f0a0f6e
        const val SCROLL_ID = 0x7f0a109a
        const val FOOTER_ID = 0x7f0a4be6
        const val LIST_ID = 0x7f0a0fc8
    }
}
