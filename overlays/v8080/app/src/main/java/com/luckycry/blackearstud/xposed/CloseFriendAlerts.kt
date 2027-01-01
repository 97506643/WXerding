package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.ViewGroup
import android.widget.ListAdapter
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Only local presentation. No content, nickname matching, call controls or notification-wide hooks. */
internal class CloseFriendAlerts(
    private val api: XposedInterface,
    private val host: Application,
    private val policy: CloseFriendPolicy
) {
    private val installed = AtomicBoolean()
    private val main = Handler(Looper.getMainLooper())
    private val version81 = false
    private fun abi(old: String, new: String) = if (version81) new else old
    private fun type(name: String) = host.classLoader.loadClass(name)
    private fun Class<*>.field(name: String) = getDeclaredField(name).apply { isAccessible = true }
    private val string = String::class.java
    private val int = Int::class.javaPrimitiveType!!
    private val bool = Boolean::class.javaPrimitiveType!!
    private fun hook(id: String, method: Method, block: XposedInterface.Hooker) {
        api.hook(method).setId("bes.cf.alerts.$id").intercept(block)
    }

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        // Optional host surfaces must not disable one another on a changed ABI.
        runCatching { messages() }
        runCatching { homeTitle() }
        runCatching { badgeRows(true) }
        runCatching { badgeRows(false) }
        runCatching { readObserver() }
        runCatching { callNotification() }
        runCatching { callActivity() }
        policy.onRefresh {
            runCatching {
                val ids = policy.ids()
                if (account != policy.account()) reset()
                unread.retainAll(ids)
                renderTitle()
                val hide = policy.options().badges
                badges.entries.toList().forEach { (view, state) ->
                    if (!hide || state.user !in ids || state.account != policy.account()) restoreBadge(view)
                }
                hiddenCalls.keys.toList().forEach { activity ->
                    if (!stillHidden(activity)) showAgain(activity)
                }
            }
        }
    }

    // MMNotification invokes this predicate for each candidate, including batched messages.
    // Returning false here lets the host keep looking for other (non-private) candidates.
    private fun messages() {
        val msg = type("com.tencent.mm.storage." + abi("f9", "i9"))
        val check = type("com.tencent.mm.booter.notification.m0")
            .getDeclaredMethod(abi("b", "a"), string, msg, int, bool)
        require(check.returnType == bool)
        val sender = msg.getMethod(abi("A0", "C0"))
        val username = msg.getMethod(abi("O0", "N0"))
        val serial = msg.getMethod("G0")
        require(sender.returnType == int && username.returnType == string && serial.returnType == Long::class.javaPrimitiveType)
        hook("candidate", check) { chain ->
            val original = chain.proceed() as? Boolean
            // Host rejection means this notification was already handled or is not ready.
            // It must not recreate local unread state or pulse after the host cleared it.
            if (original != true) false else {
            val suppress = runCatching {
                val user = chain.args[0] as? String ?: return@runCatching false
                val message = chain.args[1] ?: return@runCatching false
                if (user.isBlank() || user !in policy.ids() || sender.invoke(message) != 0 ||
                    username.invoke(message) != user) return@runCatching false
                val tag = policy.account() ?: return@runCatching false
                val options = policy.options()
                if (options.vibrate || options.badges || options.bold) {
                    val token = if (options.vibrate) runCatching { serial.invoke(message) as Long }.getOrDefault(0L) else 0L
                    main.post { runCatching { received(tag, user, token, options.vibrate) } }
                }
                options.notifications
            }.getOrDefault(false)
            if (suppress) false else true
            }
        }
    }

    // All state below is main-thread only, in memory and scoped to one active account.
    private var account: String? = null
    private val unread = mutableSetOf<String>()
    private var lastPulse = -30_000L
    private var lastToken = 0L
    private fun reset() {
        account = policy.account()
        unread.clear()
        lastPulse = -30_000L
        lastToken = 0L
    }

    private fun received(tag: String, user: String, token: Long, pulse: Boolean) {
        if (tag != policy.account() || user !in policy.ids()) return
        if (tag != account) reset()
        if (unread.add(user)) renderTitle()
        val options = policy.options()
        if (!pulse || !options.vibrate) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPulse < 1000 || (token != 0L && token == lastToken && now - lastPulse < 30_000)) return
        val vibrator = host.getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        val pattern = when (options.vibrationMode) {
            0 -> longArrayOf(0, 40)
            2 -> longArrayOf(0, 250, 120, 250)
            3 -> longArrayOf(0, 120, 80, 120, 80, 120)
            else -> longArrayOf(0, 200)
        }
        lastToken = token
        lastPulse = now
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
    }

    // Observe only a successful host clear; no additional query, write or result replacement.
    private fun readObserver() {
        val clear = type("com.tencent.mm.storage." + abi("m4", "n4"))
            .getDeclaredMethod(abi("b0", "e0"), string)
        require(clear.returnType == bool)
        hook("read", clear) { chain ->
            val result = chain.proceed()
            runCatching {
                val user = chain.args[0] as? String ?: return@runCatching
                if (result == true && user in policy.ids()) {
                    val tag = policy.account()
                    main.post { runCatching { if (tag == account && unread.remove(user)) renderTitle() } }
                }
            }
            result
        }
    }

    private var title = WeakReference<TextView>(null)
    private var originalTitle: String? = null
    private var maskedTitle: String? = null
    private var addedBold = false
    private val suffix = Regex("\\s*[(（]\\s*\\d+\\+?\\s*[)）]\\s*$")
    private fun homeTitle() {
        val home = type("com.tencent.mm.ui.HomeUI")
        val label = home.field("e")
        val tabs = home.field("t")
        val current = tabs.type.field("e")
        require(label.type == TextView::class.java && current.type == int)
        hook("title", home.getDeclaredMethod(abi("z", "A"), bool)) { chain ->
            runCatching { restoreTitle() }
            val result = chain.proceed()
            runCatching {
                val view = label.get(chain.thisObject) as? TextView
                title = WeakReference(view?.takeIf { current.getInt(tabs.get(chain.thisObject)) == 0 })
                renderTitle()
            }
            result
        }
    }

    private fun restoreTitle() {
        title.get()?.let { view ->
            if (addedBold) {
                view.paint.isFakeBoldText = false
                view.invalidate()
            }
            if (originalTitle != null && view.text.toString() == maskedTitle) view.text = originalTitle
        }
        addedBold = false
        maskedTitle = null
        originalTitle = null
    }

    private fun renderTitle() {
        restoreTitle()
        val view = title.get() ?: return
        if (account != policy.account()) reset()
        if (unread.isEmpty() || unread.none { it in policy.ids() }) return
        val options = policy.options()
        if (options.badges) {
            val full = view.text.toString()
            val bare = full.replace(suffix, "")
            if (bare.isNotBlank() && full != bare) {
                originalTitle = full
                maskedTitle = bare
                view.text = bare
            }
        }
        if (options.bold && !view.paint.isFakeBoldText) {
            view.paint.isFakeBoldText = true
            addedBold = true
            view.invalidate()
        }
    }

    private data class Badge(val account: String, val user: String, val visibility: Int)
    private val badges = WeakHashMap<View, Badge>()
    private fun restoreBadge(view: View) {
        val saved = badges.remove(view) ?: return
        if (view.visibility == View.INVISIBLE) view.visibility = saved.visibility
    }

    private fun badgeRows(cached: Boolean) {
        val pkg = if (cached) abi("cp5.", "zt5.") else "com.tencent.mm.ui.conversation."
        val row = type("com.tencent.mm.storage." + abi("l4", "m4"))
        val username = row.getMethod(abi("h1", "e1"))
        val count = row.getMethod(abi("a1", "Y0"))
        val holder = type(pkg + if (cached) "s" else "s2")
        val number = holder.field(if (cached) abi("g", "h") else abi("h", "i"))
        val dot = holder.field(if (cached) abi("l", "m") else abi("m", "n"))
        require(number.type == TextView::class.java && dot.type == View::class.java)
        fun views(item: Any?): List<View> = if (!holder.isInstance(item)) emptyList() else
            listOfNotNull(number.get(item) as? View, dot.get(item) as? View)
        val bind = if (cached) type(pkg + "j0").getDeclaredMethod("a", int, holder, type(pkg + "a0"), row)
            else type(pkg + "t2").getDeclaredMethod("getView", int, View::class.java, ViewGroup::class.java)
        hook(if (cached) "cached" else "row", bind) { chain ->
            runCatching {
                if (badges.isNotEmpty()) views(if (cached) chain.args[1] else (chain.args[1] as? View)?.tag)
                    .forEach(::restoreBadge)
            }
            val result = chain.proceed()
            runCatching {
                if (!policy.options().badges && !policy.options().bold) return@runCatching
                val ids = policy.ids()
                if (ids.isEmpty()) return@runCatching
                val conv = if (cached) chain.args[3] else (chain.thisObject as? ListAdapter)?.getItem(chain.args[0] as Int)
                if (!row.isInstance(conv)) return@runCatching
                val user = username.invoke(conv) as? String ?: return@runCatching
                if (user !in ids) return@runCatching
                val tag = policy.account() ?: return@runCatching
                if (tag != account) reset()
                val n = count.invoke(conv) as Int
                if (if (n > 0) unread.add(user) else unread.remove(user)) renderTitle()
                if (policy.options().badges) views(if (cached) chain.args[1] else (result as? View)?.tag).forEach { v ->
                    if (v.visibility == View.VISIBLE) {
                        badges[v] = Badge(tag, user, v.visibility)
                        v.visibility = View.INVISIBLE
                    }
                }
            }
            result
        }
    }

    private fun incoming(intent: Intent?): Boolean {
        if (intent == null || !intent.hasExtra("Voip_Outcall") || intent.getBooleanExtra("Voip_Outcall", true) ||
            intent.getBooleanExtra("Voip_Is_Talking", false) || intent.getBooleanExtra("Voip_CallInMulti", false)) return false
        val user = intent.getStringExtra("Voip_User") ?: return false
        return user.isNotBlank() && policy.options().calls && user in policy.ids()
    }

    private fun callNotification() {
        // Notification-only renderer (not the service or its mandatory foreground notification).
        val show = type("com.tencent.mm.plugin.voip.widget.k")
            .getDeclaredMethod("f", Intent::class.java, string, string, string, bool)
        require(show.returnType == Void.TYPE)
        hook("ring", show) { chain ->
            if (runCatching { incoming(chain.args[0] as? Intent) }.getOrDefault(false)) null else chain.proceed()
        }
    }

    private val hiddenCalls = WeakHashMap<Activity, Pair<String, String>>()
    private fun stillHidden(activity: Activity): Boolean {
        val (tag, user) = hiddenCalls[activity] ?: return false
        return policy.options().calls && tag == policy.account() && user in policy.ids()
    }
    private fun showAgain(activity: Activity) {
        if (hiddenCalls.remove(activity) != null && !activity.isDestroyed && !activity.isFinishing) activity.setVisible(true)
    }

    private fun callActivity() {
        val screen = type("com.tencent.mm.plugin.voip.ui.VideoActivity")
        val methods = listOf(screen.getDeclaredMethod("onCreate", Bundle::class.java),
            screen.getDeclaredMethod("onNewIntent", Intent::class.java), screen.getDeclaredMethod("onResume"))
        methods.forEach { method ->
            hook("call.${method.name}", method) { chain ->
                val result = chain.proceed()
                runCatching {
                    val activity = chain.thisObject as? Activity ?: return@runCatching
                    // onNewIntent need not replace Activity.getIntent(). Never reapply a stale caller.
                    if (method.name == "onResume") {
                        if (stillHidden(activity)) activity.setVisible(false) else showAgain(activity)
                        return@runCatching
                    }
                    val intent = if (method.name == "onNewIntent") chain.args[0] as? Intent else activity.intent
                    val tag = if (runCatching { incoming(intent) }.getOrDefault(false)) policy.account() else null
                    if (tag != null && intent != null) {
                        hiddenCalls[activity] = tag to intent.getStringExtra("Voip_User").orEmpty()
                        activity.setVisible(false)
                    } else showAgain(activity)
                }
                result
            }
        }
    }
}
