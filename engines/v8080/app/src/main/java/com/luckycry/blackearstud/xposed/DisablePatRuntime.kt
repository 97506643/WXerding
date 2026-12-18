package com.luckycry.blackearstud.xposed

import android.content.SharedPreferences
import android.view.View
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Official WeChat 8.0.80/3220: b6.a(View):boolean is the chatting-avatar
 * double-click listener installed by viewitems.b0.o for both received and sent
 * avatars (including self). It is NOT the single-click or long-click listener.
 *
 * Bytecode: b6.a may call mw3.l.Ej itself; returning false then lets qw3.d's
 * double-click dispatch call qw3.j.d as a fallback. Returning true WITHOUT
 * proceeding consumes the event and prevents both pat-send paths. The avatar's
 * accessibility pat action uses the same listener/fallback contract. No global
 * GestureDetector/View hook, sender hook or profile-page double-click is changed.
 */
internal class DisablePatRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private var installed = false
    private val reported = ConcurrentHashMap.newKeySet<String>()

    @Synchronized
    fun install(loader: ClassLoader) {
        if (installed) return
        try {
            val owner = loader.loadClass("com.tencent.mm.ui.chatting.b6")
            val listener = loader.loadClass("nw3.k")
            check(listener.isInterface && listener.isAssignableFrom(owner))
            val contract = listener.getDeclaredMethod("a", View::class.java)
            check(contract.returnType == Boolean::class.javaPrimitiveType)
            val target = owner.getDeclaredMethod("a", View::class.java)
            check(target.declaringClass == owner && target.returnType == Boolean::class.javaPrimitiveType &&
                Modifier.isPublic(target.modifiers) && !Modifier.isStatic(target.modifiers) &&
                !Modifier.isAbstract(target.modifiers))
            target.isAccessible = true
            // One exact member: no partial multi-hook installation to roll back.
            api.hook(target).setId("blackearstud.chat.disable_pat.avatar_double_click").intercept { chain ->
                if (!enabled() || chain.args.size != 1 || chain.args[0] !is View ||
                    !owner.isInstance(chain.thisObject)) {
                    // Keep proceed outside our inspection/installation catches.
                    // A downstream exception propagates, with no second call.
                    chain.proceed()
                } else true
            }
            installed = true
            safeReport("disable_pat.avatar_double_click.installed")
        } catch (error: Throwable) {
            // No installed flag is published on failure; a later install may retry.
            safeReport("disable_pat.avatar_double_click.install_failed", error)
        }
    }

    private fun enabled(): Boolean = try {
        prefs?.getBoolean(FeatureOptions.KEY_DISABLE_PAT, false) == true
    } catch (error: Exception) {
        safeReport("disable_pat.preferences_failed", error)
        false
    }

    private fun safeReport(stage: String, error: Throwable? = null) {
        if (!reported.add(stage)) return
        // Fixed stage and exception class only: never forward usernames, tags,
        // raw messages, stacks or nested host causes to the diagnostics sink.
        runCatching { report(if (error == null) stage else "$stage type=${error.javaClass.name}", null) }
    }
}
