package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Only the full-screen Moments player. Never intercept Activity.finish, Back or a shared media widget. */
internal class MomentsVideoTap(
    private val api: XposedInterface,
    private val enabled: () -> Boolean,
    private val report: (String, Throwable?) -> Unit
) {
    private companion object {
        const val SNS = "com.tencent.mm.plugin.sns.ui."
        const val PLAYER = SNS + "SnsOnlineVideoActivity"
        const val BAR = "com.tencent.mm.pluginsdk.ui.seekbar.ExpandableHeroSeekBarView"
        const val ID = "blackearstud.wekit.moments.no_close_video"

        fun Class<*>.field(name: String, expected: Class<*>) = getDeclaredField(name).apply {
            check(type == expected && !Modifier.isStatic(modifiers))
            isAccessible = true
        }

        fun Class<*>.method(name: String, result: Class<*>, vararg args: Class<*>) =
            getDeclaredMethod(name, *args).apply {
                check(returnType == result && !Modifier.isStatic(modifiers))
                isAccessible = true
            }
    }

    // Only access the controller when needed. A missing/unready bar must not turn a tap into an exit.
    private class Controls(loader: ClassLoader, player: Class<*>, namespace: String) {
        private val contract = loader.loadClass("$namespace.f")
        private val controller = player.field("U", contract)
        private val visible = contract.method("d", Void.TYPE, Integer.TYPE)
        private val expandableName = "$namespace.b0"
        private val expandedBar by lazy { Expandable(loader, namespace) }

        fun show(activity: Activity) {
            val current = controller.get(activity) ?: return
            visible.invoke(current, View.VISIBLE) // Also shows and re-arms the legacy HeroSeekBarView.
            if (current.javaClass.name == expandableName) expandedBar.show(current)
        }
    }

    private class Expandable(loader: ClassLoader, namespace: String) {
        private val type = loader.loadClass(BAR)
        private val bar = loader.loadClass("$namespace.b0").field("b", type)
        private val expanded = type.field("v", java.lang.Boolean.TYPE)
        private val accessibility = type.field("u", java.lang.Boolean.TYPE)
        private val expand = type.method("e", Void.TYPE, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)
        private val reschedule = type.method("a", Void.TYPE)

        fun show(controller: Any) {
            val view = bar.get(controller) ?: return
            // The arrow button toggles state. Set the native target explicitly so a second tap
            // cannot collapse the controls. Let WeChat own the animation and hide timeout.
            if (!expanded.getBoolean(view)) expand.invoke(view, true, true)
            if (!accessibility.getBoolean(view)) reschedule.invoke(view)
        }
    }

    fun install(loader: ClassLoader, gesture: String, touch: String, detector: String, controls: String) {
        val player = loader.loadClass(PLAYER).asSubclass(Activity::class.java)
        val preview = player.field("i", java.lang.Boolean.TYPE)
        val timeline by lazy { Controls(loader, player, controls) }
        var barErrorReported = false

        fun active(field: Field, listener: Any?): Activity? {
            if (listener == null || Looper.myLooper() !== Looper.getMainLooper() || !enabled()) return null
            val activity = field.get(listener) as? Activity ?: return null
            return activity.takeUnless { preview.getBoolean(it) }
        }

        fun show(activity: Activity) {
            if (activity.isFinishing || activity.isDestroyed) return
            runCatching { timeline.show(activity) }.onFailure {
                if (!barErrorReported) {
                    barErrorReported = true
                    report("wekit.moments_video.bar_unavailable", IllegalStateException(it.javaClass.name))
                }
            }
        }

        // The video canvas closes from GestureDetector, not from the background's OnTouch.
        // Android may pass the original DOWN to onSingleTapConfirmed, not an UP.
        val single = loader.loadClass(SNS + gesture)
        val owner = single.field("d", player)
        val confirmed = single.method("onSingleTapConfirmed", java.lang.Boolean.TYPE, MotionEvent::class.java)
        api.hook(confirmed).setId("$ID.tap").intercept { chain ->
            val activity = active(owner, chain.thisObject) ?: return@intercept chain.proceed()
            show(activity)
            true
        }

        // The separate letterbox listener normally exits on DOWN. Own its entire stream,
        // but only reveal the bar for an actual, uncancelled single-pointer tap.
        runCatching {
            val background = loader.loadClass(PLAYER + "\$\$g")
            val outer = background.field("d", player)
            val listen = background.method("onTouch", java.lang.Boolean.TYPE, View::class.java, MotionEvent::class.java)
            api.hook(listen).setId("$ID.background").intercept { chain ->
                val activity = active(outer, chain.thisObject) ?: return@intercept chain.proceed()
                val view = chain.args[0] as View
                if (backgroundTap(view, chain.args[1] as MotionEvent)) show(activity)
                true
            }
        }.onFailure { report("wekit.moments_video.background_unavailable", it) }

        // On the canvas MOVE first feeds this detector, then WeChat starts dragging the
        // window toward dismissal. Preserve the first step only. The original DOWN/UP,
        // cancellation, long press and all child controls keep their normal dispatch.
        runCatching {
            val frame = loader.loadClass(SNS + touch)
            val outer = frame.field("d", player)
            val gestures = player.field(detector, GestureDetector::class.java)
            val listen = frame.method("onTouch", java.lang.Boolean.TYPE, View::class.java, MotionEvent::class.java)
            api.hook(listen).setId("$ID.drag").intercept { chain ->
                val event = chain.args[1] as MotionEvent
                if (event.actionMasked != MotionEvent.ACTION_MOVE) return@intercept chain.proceed()
                val activity = active(outer, chain.thisObject) ?: return@intercept chain.proceed()
                val native = gestures.get(activity) as? GestureDetector ?: return@intercept chain.proceed()
                if (native.onTouchEvent(event)) (chain.args[0] as View).cancelLongPress()
                false
            }
        }.onFailure { report("wekit.moments_video.drag_unavailable", it) }
    }

    private class Down(view: View, event: MotionEvent) {
        val time = event.downTime
        val x = event.x
        val y = event.y
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
    }

    private val presses = WeakHashMap<View, Down>() // main thread; values never hold a view/window

    private fun backgroundTap(view: View, event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            presses[view] = Down(view, event)
            return false
        }
        val start = presses[view] ?: return false
        val dx = event.x - start.x
        val dy = event.y - start.y
        val tap = event.pointerCount == 1 && event.downTime == start.time &&
            event.eventTime - start.time < ViewConfiguration.getLongPressTimeout() &&
            dx * dx + dy * dy <= start.slop * start.slop
        if (action != MotionEvent.ACTION_MOVE || !tap) presses.remove(view)
        return action == MotionEvent.ACTION_UP && tap
    }
}
