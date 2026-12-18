package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.LinkedList
import java.util.concurrent.ConcurrentHashMap

/** Official 8.0.80 ad-only entry points; never a global feed filter or a skipped constructor. */
internal class MomentsAdsRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = HashSet<String>()
    private val reported = ConcurrentHashMap.newKeySet<String>()

    @Synchronized fun install(loader: ClassLoader) {
        installOne("parse") {
            // x.e converts LinkedList<cs5 advertisement protocol> to LinkedList<j5> only.
            val target = loader.loadClass("com.tencent.mm.plugin.sns.model.x")
                .getDeclaredMethod("e", LinkedList::class.java)
            check(Modifier.isStatic(target.modifiers) && target.returnType == LinkedList::class.java)
            api.hook(target).setId("blackearstud.moments.ads.parse").intercept { chain ->
                if (enabled()) LinkedList<Any>() else chain.proceed()
            }
        }
        installOne("insert") {
            // x.i has a native 'forbid ad' branch returning void before insertion;
            // arg0 is the ad list, arg1 is ordinary SnsObject list. Neither is modified.
            val target = loader.loadClass("com.tencent.mm.plugin.sns.model.x").getDeclaredMethod("i",
                List::class.java, List::class.java, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            check(Modifier.isStatic(target.modifiers) && target.returnType == Void.TYPE)
            api.hook(target).setId("blackearstud.moments.ads.insert").intercept { chain ->
                if (enabled()) null else chain.proceed()
            }
        }
        installOne("cached_top") {
            // bc4.g.j is queryTopAdListFromDB, returning List<bc4.b AdRecord>, never normal posts.
            val target = loader.loadClass("bc4.g").getDeclaredMethod("j")
            check(!Modifier.isStatic(target.modifiers) && target.returnType == List::class.java)
            api.hook(target).setId("blackearstud.moments.ads.cached_top").intercept { chain ->
                if (enabled()) ArrayList<Any>() else chain.proceed()
            }
        }
    }

    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun installOne(stage: String, block: () -> Unit) {
        if (stage in installed) return
        try { block(); installed += stage; emit("moments_ads.$stage.installed", null) }
        catch (error: Throwable) { emit("moments_ads.$stage.failed", error) }
    }
    private fun emit(stage: String, error: Throwable?) {
        if (reported.add(stage)) runCatching { report(stage, error?.let { IllegalStateException(it.javaClass.name) }) }
    }
    companion object { private const val KEY = "moments_remove_ads_enabled" }
}
