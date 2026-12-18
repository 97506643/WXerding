package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier

/** Verified 8.0.80 signalling component, not a network queue, text watcher or message sender. */
internal class NoTypingStatusRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private var installed = false
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val owner = loader.loadClass("com.tencent.mm.ui.chatting.component.po")
        val target = owner.getDeclaredMethod("t0", Int::class.javaPrimitiveType)
        check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers) &&
            !Modifier.isAbstract(target.modifiers))
        target.isAccessible = true
        api.hook(target).setId("blackearstud.chat.no_typing_status").intercept { chain ->
            // Native text start/stop are 1/2; voice record start/stop are 3/4.
            // This gate precedes both the dedicated TypingSend scene (as targeted
            // by FreeMoe) and the older Notify path. Block start only: do not
            // change nn.g, fabricate completion or suppress stop/unknown states.
            val status = chain.args.singleOrNull() as? Int
            if ((status == 1 || status == 3) && runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)) null
            else chain.proceed() // outside a catch: preserve downstream exceptions, exactly once
        }
        installed = true
        runCatching { report("no_typing_status.installed.text_voice_start_only", null) }
    }
    companion object { private const val KEY = "no_typing_status_enabled" }
}
