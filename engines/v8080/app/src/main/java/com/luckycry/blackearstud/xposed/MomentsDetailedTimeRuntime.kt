package com.luckycry.blackearstud.xposed

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Looper
import android.widget.TextView
import com.luckycry.blackearstud.config.MomentsTimeOptions
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Exact SNS timeline formatter; dedicated Improve publish-time label colors only. */
internal class MomentsDetailedTimeRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class ColorChange(val before: ColorStateList, val applied: Int)
    private val colors = WeakHashMap<TextView, ColorChange>()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private var installed = false

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val formatter = loader.loadClass("com.tencent.mm.plugin.sns.ui.pu")
                .getDeclaredMethod("b", Context::class.java, Long::class.javaPrimitiveType).apply {
                    check(returnType == String::class.java && Modifier.isStatic(modifiers))
                }
            val item = loader.loadClass("yk4.o2")
            val labelOwner = loader.loadClass("yk4.d2")
            check(labelOwner.isAssignableFrom(item))
            val label = labelOwner.getDeclaredMethod("getPublishTimeText").apply {
                check(returnType == TextView::class.java && !Modifier.isStatic(modifiers))
            }
            val binders = listOf("b", "s").map { name -> item.getDeclaredMethod(name).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            } }
            handles += api.hook(formatter).setId("blackearstud.moments_time.format").intercept { chain ->
                val original = chain.proceed() // Native result/failure exactly once; no fallback replay.
                if (!MomentsTimeOptions.enabled(prefs)) original else {
                    val time = chain.args.getOrNull(1) as? Long
                    if (time == null || !validTime(time) || original !is String) original
                    else try {
                        // Native Improve getCreateTime() seconds is already multiplied
                        // by1000 before pu.b. Its argument is milliseconds, not seconds.
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply {
                            timeZone = TimeZone.getTimeZone("Asia/Shanghai")
                            isLenient = false
                        }.format(Date(time))
                    } catch (error: Throwable) { failure("format", error); original }
                }
            }
            for (binder in binders) {
                handles += api.hook(binder).setId("blackearstud.moments_time.color_${binder.name}").intercept { chain ->
                    val original = chain.proceed()
                    val receiver = chain.thisObject
                    if (Looper.myLooper() === Looper.getMainLooper() && item.isInstance(receiver)) try {
                        val view = label.invoke(receiver) as? TextView
                        if (view != null) color(view)
                    } catch (error: Throwable) { failure("color", error) }
                    original
                }
            }
            installed = true
        } catch (error: Throwable) {
            for (handle in handles.asReversed()) runCatching { handle.unhook() }
            failure("install", error)
        }
    }

    private fun color(view: TextView) {
        val previous = colors[view]
        if (!MomentsTimeOptions.enabled(prefs)) {
            colors.remove(view)
            if (previous != null && view.currentTextColor == previous.applied) view.setTextColor(previous.before)
            return
        }
        val night = view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val desired = Color.parseColor(if (night) MomentsTimeOptions.darkColor(prefs) else MomentsTimeOptions.lightColor(prefs))
        if (previous != null && view.currentTextColor == previous.applied) {
            if (previous.applied != desired) {
                colors[view] = ColorChange(previous.before, desired)
                view.setTextColor(desired)
            }
        } else {
            // A native rebind/theme color update is newer authority; don't restore
            // an old row's or previous configuration's color over it later.
            colors[view] = ColorChange(view.textColors, desired)
            if (view.currentTextColor != desired) view.setTextColor(desired)
        }
    }

    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching {
            report("moments_time.$stage", IllegalStateException(error.javaClass.name))
        }
    }

    companion object {
        // Positive epoch milliseconds up to Shanghai 9999-12-31 23:59:59.999.
        // No multiply/overflow and no synthesized value for missing/invalid dates.
        private fun validTime(value: Long) = value in 1L..253402271999999L
    }
}
