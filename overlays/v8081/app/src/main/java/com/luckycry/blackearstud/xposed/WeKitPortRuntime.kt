package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.ContextMenu
import android.view.MenuItem
import android.widget.Toast
import java.io.File
import java.io.OutputStream
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.math.BigInteger
import java.net.URL
import java.util.concurrent.Executors
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Button
import com.luckycry.blackearstud.config.WeKitPortKeys
import io.github.libxposed.api.XposedInterface
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Host-specific names for the two supported WeChat builds. */
private object Host {
    const val TABLET_CLASS = "com.tencent.mm.ui.vk"
    const val TABLET_METHOD = "b"
    const val TABLET_ARGUMENT = "i06.w0"
    const val LOGIN_BUTTON_CLASS = "id1.k0"
    const val LOGIN_BUTTON_METHOD = "b"
    const val TINKER_CLASS = "com.tencent.tinker.loader.shareutil.ShareTinkerInternals"
    val TINKER_GATE_METHODS = setOf(
        "isTinkerEnabled",
        "isTinkerEnabledAll",
        "isTinkerEnabledForArkHot",
        "isTinkerEnabledForDex",
        "isTinkerEnabledForNativeLib",
        "isTinkerEnabledForResource"
    )
    const val EXPT_CLASS = "mf2.d"
    const val EXPT_METHOD = "fk"
    const val QR_CLASS = "xc4.v"
    const val CALL_CLASS = "br.b"
    val CALL_METHODS = setOf("x","y","h","i","E","F","e","f","J")
    const val AD_UTILS_CLASS = "ze1.j"
    const val CAN_SHOW_AD_CLASS = "com.tencent.mm.plugin.appbrand.h7"
    const val CAN_SHOW_AD_METHOD = "S2"
    const val SPLASH_LOGIC_CLASS = "ze1.b0"
    const val RUNTIME_SHOW_SPLASH = "j2"
    const val INJECT_CLASS = "ps1.b3"
    const val READER_METHOD = "t"
    const val JS_OPERATE_CLASS = "xp1.g"
    const val BASE_TRANSFER_CLASS = "f12.d"
    const val OFFICIAL_DISPATCH_CLASS = "com.tencent.mm.modelbase.o1"
    const val FINDER_COMMENT_STORAGE_METHOD = "q0"
    val FINDER_MENU_CREATE_CLASSES = listOf(
        "com.tencent.mm.plugin.finder.feed.ja",
        "com.tencent.mm.plugin.finder.feed.pp"
    )
    val FINDER_MENU_SELECT_CLASSES = listOf(
        "com.tencent.mm.plugin.finder.feed.wa",
        "com.tencent.mm.plugin.finder.feed.wp"
    )
}

internal class WeKitPortRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val qrPrefs = host.getSharedPreferences(WeKitPortKeys.QR_PREFS, Context.MODE_PRIVATE)
    private data class HiddenItemState(val visibility: Int, val height: Int?)
    private val hiddenItemViews: MutableMap<View, HiddenItemState> =
        Collections.synchronizedMap(WeakHashMap())

    private fun on(key: String): Boolean = runCatching { prefs?.getBoolean(key, false) == true }.getOrDefault(false)

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        runCatching { hookMomentsVideo(loader) }.onFailure { report("wekit.moments_video.install_failed", it) }
        runCatching { hookExperiment(loader) }.onFailure { report("wekit.experiment.install_failed", it) }
        runCatching { hookQrRecord(loader) }.onFailure { report("wekit.qr.install_failed", it) }
        runCatching { hookCallLimits(loader) }.onFailure { report("wekit.calls.install_failed", it) }
        runCatching { hookMiniAppSplash(loader) }.onFailure { report("wekit.miniapp_splash.install_failed", it) }
        runCatching { hookMiniAppVideoAds(loader) }.onFailure { report("wekit.miniapp_video.install_failed", it) }
        runCatching { hookMiniAppRewarded(loader) }.onFailure { report("wekit.miniapp_rewarded.install_failed", it) }
        runCatching { hookMiniAppEmbedded(loader) }.onFailure { report("wekit.miniapp_embedded.install_failed", it) }
        runCatching { hookFinderCommentAds(loader) }.onFailure { report("wekit.finder_comment.install_failed", it) }
        runCatching { hookHomeSidePanel(loader) }.onFailure { report("wekit.home_panel.install_failed", it) }
        // Do not resolve or hook either feature on a default/disabled startup.
        if (on(WeKitPortKeys.FORCE_TABLET_MODE)) {
            runCatching { hookForceTabletMode(loader) }.onFailure { report("wekit.tablet.install_failed", it) }
            runCatching { hookLoginOtherDeviceButton(loader) }.onFailure { report("wekit.tablet.login_button.install_failed", it) }
        }
        if (on(WeKitPortKeys.DISABLE_HOST_HOT_UPDATES)) {
            runCatching { hookDisableHostHotUpdates(loader) }.onFailure { report("wekit.hot_updates.install_failed", it) }
        }
        // Disabled in this build: the callback proxy is isolated from Finder
        // URIs, but it can still make the host report a transient network error
        // before the video-channel feed is rendered. Keep the implementation for
        // a later separately verified port; do not install it in the stable path.
        runCatching { hookFinderDownload(loader) }.onFailure { report("wekit.finder_download.install_failed", it) }
        report("wekit.port.installed", null)
    }

    /** Force the reviewed inTabletEnv result, while preserving the chat-input exception from WeKit. */
    private fun hookForceTabletMode(loader: ClassLoader) {
        val tabletClass = loader.loadClass(Host.TABLET_CLASS)
        val tablet = tabletClass.declaredMethods.singleOrNull { method ->
            method.name == Host.TABLET_METHOD && Modifier.isStatic(method.modifiers) &&
                method.returnType == Boolean::class.javaPrimitiveType && method.parameterTypes.size == 1 &&
                method.parameterTypes[0].name == Host.TABLET_ARGUMENT
        }?.apply { isAccessible = true } ?: error("${Host.TABLET_CLASS}.${Host.TABLET_METHOD} tablet predicate not found")
        api.hook(tablet).setId("blackearstud.wekit.force_tablet").intercept { chain ->
            if (!on(WeKitPortKeys.FORCE_TABLET_MODE)) return@intercept chain.proceed()
            chain.proceed() // Run the original method once and propagate native failures.
            Throwable().stackTrace.none { it.className.startsWith("com.tencent.mm.pluginsdk.ui.chat") }
        }
    }

    private fun hookLoginOtherDeviceButton(loader: ClassLoader) {
        val loginClass = loader.loadClass(Host.LOGIN_BUTTON_CLASS)
        val login = loginClass.declaredMethods.singleOrNull { method ->
            method.name == Host.LOGIN_BUTTON_METHOD && !Modifier.isStatic(method.modifiers) &&
                method.returnType == Void.TYPE && method.parameterTypes.size == 3 &&
                method.parameterTypes[0] == View::class.java &&
                method.parameterTypes[1].name == "androidx.lifecycle.y" &&
                method.parameterTypes[2] == Runnable::class.java
        }?.apply { isAccessible = true } ?: error("${Host.LOGIN_BUTTON_CLASS}.${Host.LOGIN_BUTTON_METHOD} login helper not found")
        api.hook(login).setId("blackearstud.wekit.force_tablet.login_button").intercept { chain ->
            if (on(WeKitPortKeys.FORCE_TABLET_MODE)) {
                (chain.args.getOrNull(0) as? Button)?.let { if (it.visibility == View.GONE) it.visibility = View.VISIBLE }
            }
            chain.proceed()
        }
    }

    /** Disable only the reviewed Tinker boolean gates; do not delete patches or components. */
    private fun hookDisableHostHotUpdates(loader: ClassLoader) {
        val cls = loader.loadClass(Host.TINKER_CLASS)
        val firstHit = AtomicBoolean(true)
        Host.TINKER_GATE_METHODS.forEach { name ->
            runCatching {
                val method = cls.getDeclaredMethod(name, Int::class.javaPrimitiveType)
                check(Modifier.isStatic(method.modifiers) && method.returnType == Boolean::class.javaPrimitiveType)
                method.isAccessible = true
                api.hook(method).setId("blackearstud.wekit.hot_updates.$name").intercept { chain ->
                    if (!on(WeKitPortKeys.DISABLE_HOST_HOT_UPDATES)) return@intercept chain.proceed()
                    if (firstHit.compareAndSet(true, false)) runCatching { report("wekit.hot_updates.intercepted", null) }
                    false
                }
            }.onFailure { report("wekit.hot_updates.$name.install_failed", it) }
        }
    }

    // ---------------------------------------------------------------- moments

    private fun hookMomentsVideo(loader: ClassLoader) {
        val cls = loader.loadClass("com.tencent.mm.plugin.sns.ui.SnsOnlineVideoActivity\$\$g")
        val m = cls.declaredMethods.firstOrNull { it.name == "onTouch" && it.parameterCount == 2 } ?: return
        m.isAccessible = true
        api.hook(m).setId("blackearstud.wekit.moments.no_close_video").intercept { chain ->
            if (!on(WeKitPortKeys.MOMENTS_NO_CLOSE_VIDEO)) return@intercept chain.proceed()
            val ev = chain.args.getOrNull(1) as? MotionEvent
            if (ev?.actionMasked == MotionEvent.ACTION_UP) runCatching { performExpandClick(chain.thisObject, loader) }
            false
        }
    }

    private fun performExpandClick(listener: Any?, loader: ClassLoader) {
        val obj = listener ?: return
        val actClass = loader.loadClass("com.tencent.mm.plugin.sns.ui.SnsOnlineVideoActivity")
        val act = obj.javaClass.declaredFields.firstOrNull { actClass.isAssignableFrom(it.type) }?.apply {
            isAccessible = true
        }?.get(obj) ?: return
        val ctrlField = act.javaClass.declaredFields.firstOrNull { f ->
            f.type.declaredMethods.any { it.name == "getExpandBarBtn" }
        } ?: return
        ctrlField.isAccessible = true
        val ctrl = ctrlField.get(act) ?: return
        val btn = ctrl.javaClass.declaredMethods.firstOrNull {
            it.name == "getExpandBarBtn" && it.parameterCount == 0
        }?.let { runCatching { it.invoke(ctrl) as? View }.getOrNull() }
        btn?.performClick()
    }

    // -------------------------------------------------------------- experiment

    private fun hookExperiment(loader: ClassLoader) {
        val cls = loader.loadClass(Host.EXPT_CLASS)
        val m = cls.declaredMethods.firstOrNull {
            it.name == Host.EXPT_METHOD && it.parameterCount == 3 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == String::class.java &&
                it.parameterTypes[2] == Boolean::class.javaPrimitiveType
        } ?: return
        m.isAccessible = true
        api.hook(m).setId("blackearstud.wekit.experiment").intercept { chain ->
            val key = chain.args.getOrNull(0) as? String
            if (key == "clicfg_sns_ws_un_fold_total_switch" && on(WeKitPortKeys.MOMENTS_DISABLE_FOLD)) return@intercept "1"
            if (key != null && key in LIVE_PHOTO_KEYS && on(WeKitPortKeys.LIVE_PHOTO_FORCE)) return@intercept "1"
            chain.proceed()
        }
    }

    // --------------------------------------------------------------------- qr

    private fun hookQrRecord(loader: ClassLoader) {
        val cls = loader.loadClass(Host.QR_CLASS)
        val methods = cls.declaredMethods.filter {
            it.name == "g" && it.parameterCount >= 8 &&
                it.parameterTypes[1] == String::class.java
        }
        for (m in methods) {
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.qr.record.${m.parameterCount}").intercept { chain ->
                if (on(WeKitPortKeys.QR_CODE_RECORD)) {
                    runCatching {
                        val url = chain.args.getOrNull(1) as? String
                        if (!url.isNullOrBlank()) saveQr(url)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun saveQr(url: String) {
        synchronized(qrPrefs) {
            val arr = runCatching { JSONArray(qrPrefs.getString(WeKitPortKeys.QR_RECORDS, "[]")) }
                .getOrElse { JSONArray() }
            val out = JSONArray()
            out.put(JSONObject().put("url", url).put("time", System.currentTimeMillis()))
            for (i in 0 until minOf(arr.length(), 199)) {
                arr.optJSONObject(i)?.let { out.put(it) }
            }
            qrPrefs.edit().putString(WeKitPortKeys.QR_RECORDS, out.toString()).commit()
        }
    }

    // ------------------------------------------------------------------- call

    private fun hookCallLimits(loader: ClassLoader) {
        val cls = loader.loadClass(Host.CALL_CLASS)
        val methods = cls.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.name in Host.CALL_METHODS
        }
        for (m in methods) {
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.call.${m.name}").intercept { chain ->
                if (on(WeKitPortKeys.CALL_REMOVE_LIMITS)) false else chain.proceed()
            }
        }
    }

    // --------------------------------------------------------------- miniapp

    private fun hookMiniAppSplash(loader: ClassLoader) {
        val runtime = loader.loadClass("com.tencent.mm.plugin.appbrand.AppBrandRuntime")
        val showSplash = runtime.declaredMethods.firstOrNull {
            it.name == Host.RUNTIME_SHOW_SPLASH && it.parameterCount == 0
        }
        if (showSplash != null) {
            showSplash.isAccessible = true
            api.hook(showSplash).setId("blackearstud.wekit.miniapp.skip_splash").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_SKIP_SPLASH)) null else chain.proceed()
            }
        }

        // isAdContact
        runCatching {
            val cls = loader.loadClass(Host.AD_UTILS_CLASS)
            val m = cls.declaredMethods.firstOrNull {
                it.name == "a" && it.parameterCount == 1 &&
                    it.returnType == Boolean::class.javaPrimitiveType &&
                    it.parameterTypes[0].name.endsWith("AppBrandInitConfigWC")
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.is_ad_contact").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) false else chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.is_ad_contact.failed", it) }

        // checkCanShowAd
        runCatching {
            val cls = loader.loadClass(Host.CAN_SHOW_AD_CLASS)
            val m = cls.declaredMethods.firstOrNull {
                it.name == Host.CAN_SHOW_AD_METHOD && it.parameterCount == 1 &&
                    it.returnType == Boolean::class.javaPrimitiveType
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.can_show_ad").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) false else chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.can_show_ad.failed", it) }

        // JsApiAdOperateWXData callback
        runCatching {
            val cls = loader.loadClass("com.tencent.mm.plugin.appbrand.jsapi.auth.q0")
            val m = cls.declaredMethods.firstOrNull { it.name == "a" && it.parameterCount == 4 } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.ad_operate_callback").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) null else chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.ad_operate_callback.failed", it) }

        // sendShouldShowAd
        runCatching {
            val cls = loader.loadClass(Host.SPLASH_LOGIC_CLASS)
            val m = cls.declaredMethods.firstOrNull {
                it.name == "l" && it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.should_show_ad").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) {
                    val v = chain.args.getOrNull(0) as? Int
                    if (v != null && v != 2) chain.proceed() else null
                } else chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.should_show_ad.failed", it) }

        // JsApiShowSplashAd
        runCatching {
            val cls = loader.loadClass("com.tencent.mm.plugin.appbrand.ad.jsapi.u")
            val m = cls.declaredMethods.firstOrNull {
                it.name == "A" && it.parameterCount == 3 && it.parameterTypes[1] == JSONObject::class.java
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.show_splash_ad").intercept { chain ->
                if (!on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) return@intercept chain.proceed()
                val args = chain.args.toTypedArray()
                val json = args.getOrNull(1) as? JSONObject
                if (json != null) {
                    json.put("show", false)
                    args[1] = json
                }
                chain.proceed(args)
            }
        }.onFailure { report("wekit.miniapp.show_splash_ad.failed", it) }

        // AppBrandAdUI: don't display the ad page
        runCatching {
            val cls = loader.loadClass("com.tencent.mm.plugin.appbrand.ad.ui.AppBrandAdUI")
            val m = cls.getDeclaredMethod("onCreate", Bundle::class.java)
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.ad_ui").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS)) {
                    (chain.thisObject as? Activity)?.finish()
                    null
                } else chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.ad_ui.failed", it) }
    }

    private fun hookMiniAppVideoAds(loader: ClassLoader) {
        val cls = loader.loadClass("com.tencent.mm.appbrand.commonjni.AppBrandJsBridgeBinding")
        val m = cls.declaredMethods.firstOrNull {
            it.name == "subscribeHandler" && it.parameterCount == 4 &&
                it.parameterTypes[0] == String::class.java && it.parameterTypes[1] == String::class.java
        } ?: return
        m.isAccessible = true
        api.hook(m).setId("blackearstud.wekit.miniapp.video_ads").intercept { chain ->
            if (!on(WeKitPortKeys.MINIAPP_REMOVE_VIDEO_ADS)) return@intercept chain.proceed()
            if (chain.args.getOrNull(0) as? String != "onVideoTimeUpdate") return@intercept chain.proceed()
            val raw = chain.args.getOrNull(1) as? String ?: return@intercept chain.proceed()
            val patched = runCatching {
                val json = JSONObject(raw)
                json.put("position", 60)
                json.put("duration", 1)
                json.toString()
            }.getOrNull() ?: return@intercept chain.proceed()
            val args = chain.args.toTypedArray()
            args[1] = patched
            chain.proceed(args)
        }
    }

    private fun hookMiniAppRewarded(loader: ClassLoader) {
        // Force the string-loading path for the ad SDK so the injector below can patch it.
        runCatching {
            val pkg = loader.loadClass("com.tencent.mm.plugin.appbrand.appcache.WxaCommLibRuntimeReader\$PkgReader")
            val asset = loader.loadClass("com.tencent.mm.plugin.appbrand.appcache.AssetReader")
            for (target in listOf(pkg, asset)) {
                val m = target.declaredMethods.firstOrNull {
                    it.name == Host.READER_METHOD && it.parameterCount == 1 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.returnType.name == "android.content.res.AssetFileDescriptor"
                } ?: continue
                m.isAccessible = true
                api.hook(m).setId("blackearstud.wekit.miniapp.reader.${target.simpleName}").intercept { chain ->
                    val path = chain.args.getOrNull(0) as? String
                    if (on(WeKitPortKeys.MINIAPP_SKIP_REWARDED_ADS) && path != null && isSdkCandidate(path)) null
                    else chain.proceed()
                }
            }
        }.onFailure { report("wekit.miniapp.rewarded_readers.failed", it) }

        runCatching {
            val cls = loader.loadClass(Host.INJECT_CLASS)
            val m = cls.declaredMethods.firstOrNull {
                it.name == "h" && it.parameterCount == 9 &&
                    it.parameterTypes[2] == String::class.java && it.parameterTypes[6] == String::class.java
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.rewarded_injector").intercept { chain ->
                if (!on(WeKitPortKeys.MINIAPP_SKIP_REWARDED_ADS)) return@intercept chain.proceed()
                val path = chain.args.getOrNull(2) as? String
                val script = chain.args.getOrNull(6) as? String
                if (path == null || script == null || !isSdkCandidate(path)) return@intercept chain.proceed()
                val patched = patchRewardedScript(script)
                if (patched == script) return@intercept chain.proceed()
                val args = chain.args.toTypedArray()
                args[6] = patched
                chain.proceed(args)
            }
        }.onFailure { report("wekit.miniapp.rewarded_injector.failed", it) }
    }

    private fun hookMiniAppEmbedded(loader: ClassLoader) {
        runCatching {
            val cls = loader.loadClass(Host.JS_OPERATE_CLASS)
            val ctors = cls.declaredConstructors.filter { it.parameterCount == 15 }
            for (ctor in ctors) {
                ctor.isAccessible = true
                api.hook(ctor).setId("blackearstud.wekit.miniapp.operate_data").intercept { chain ->
                    if (!on(WeKitPortKeys.MINIAPP_REMOVE_EMBEDDED_ADS)) return@intercept chain.proceed()
                    val args = chain.args.toTypedArray()
                    var changed = false
                    for (i in args.indices) {
                        val s = args[i] as? String ?: continue
                        val patched = runCatching {
                            val json = JSONObject(s)
                            if (json.optString("api_name") != "webapi_getadvert") return@runCatching null
                            val data = json.optJSONObject("data") ?: return@runCatching null
                            val posId = data.optString("pos_id")
                            if (posId.isBlank() || posId in REWARDED_AD_POS_IDS) return@runCatching null
                            data.put("ad_unit_id", "")
                            json.toString()
                        }.getOrNull() ?: continue
                        args[i] = patched
                        changed = true
                    }
                    if (changed) chain.proceed(args) else chain.proceed()
                }
            }
        }.onFailure { report("wekit.miniapp.operate_data.failed", it) }

        runCatching {
            val cls = loader.loadClass(Host.BASE_TRANSFER_CLASS)
            val m = cls.declaredMethods.firstOrNull {
                it.parameterCount == 1 && it.parameterTypes[0].name.endsWith("TransferResultInfo")
            } ?: return@runCatching
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.miniapp.transfer_ad_slot").intercept { chain ->
                if (on(WeKitPortKeys.MINIAPP_REMOVE_EMBEDDED_ADS)) {
                    runCatching { clearAdSlotData(chain.args.getOrNull(0)) }
                }
                chain.proceed()
            }
        }.onFailure { report("wekit.miniapp.transfer_ad_slot.failed", it) }
    }

    private fun clearAdSlotData(obj: Any?) {
        if (obj == null) return
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            for (f in c.declaredFields) {
                if (f.type != String::class.java || Modifier.isStatic(f.modifiers)) continue
                f.isAccessible = true
                val s = runCatching { f.get(obj) as? String }.getOrNull() ?: continue
                if (s.isBlank() || !s.contains("ad_slot_data")) continue
                val json = runCatching { JSONObject(s) }.getOrNull() ?: continue
                if (json.has("ad_slot_data")) runCatching { f.set(obj, "{}") }
            }
            c = c.superclass
        }
    }

    private fun isSdkCandidate(path: String): Boolean {
        val name = path.substringAfterLast('/')
        if (name in SDK_CANDIDATES) return true
        return name.contains("ad", ignoreCase = true)
    }

    private fun patchRewardedScript(content: String): String {
        val ox = Regex("""($ID)="PLAYABLE_FIRST_FRAME_READY"""").find(content)?.groupValues?.get(1) ?: return content
        val reward = Regex("""($ID)=function\(e,t=!1\)\{var a=$ID\(this\)""")
            .findAll(content).firstOrNull { m ->
                val frag = content.substring(m.range.last, minOf(m.range.last + 400, content.length))
                frag.contains("isRewarded=!0") && frag.contains("countDown")
            }?.groupValues?.get(1) ?: return content
        val close = Regex("""($ID)=async function\(e=0\)\{if\($ID\.call\(this\)\)throw""")
            .findAll(content).firstOrNull { m ->
                val frag = content.substring(m.range.last, minOf(m.range.last + 6000, content.length))
                frag.contains("lastAdIsEnded")
            }?.groupValues?.get(1) ?: return content
        if (!content.contains(".mbId") || !Regex("""\.mb=new $ID\(""").containsMatchIn(content)) return content
        val req = Regex(
            """await ($ID)\(\{apiName:"webapi_getadvert",reqData:\{action:"weapp_comm",""" +
                """request_data:JSON\.stringify\(\{rpc_method:"VerifyAdRewardEligibility""""
        ).find(content)?.groupValues?.get(1)
        val marker = if (req != null) {
            "$req({apiName:\"webapi_getadvert\",reqData:{action:\"weapp_comm\"," +
                "request_data:JSON.stringify({rpc_method:\"WEKIT_PLAYABLE_CLOSE\",traceid:id})}});"
        } else ""
        val skip = "setTimeout((()=>{try{var w=globalThis;w.__wekitPlayable=w.__wekitPlayable||{};" +
            "var id=t.adProxy?.data?.traceid;" +
            "if(!w.__wekitPlayable[id]){w.__wekitPlayable[id]=1;$marker" +
            "var q=t.mb;if(q&&q.mbId){t.isEnded=!0," +
            "$reward.call(this,0,!0),Promise.resolve($close.call(this)).catch(function(){})," +
            "q.destroy().catch(function(){})}}}catch(_){}}),$SKIP_DELAY_MS)"
        val siteRegex = Regex("""emitter\.emit\(""" + Regex.escape(ox) + """\);break;""")
        if (siteRegex.findAll(content).none()) return content
        return siteRegex.replace(content) { it.value.replace(";break;", ",$skip;break;") }
    }

    // ---------------------------------------------------------------- finder

    private fun hookFinderCommentAds(loader: ClassLoader) {
        val cls = loader.loadClass("com.tencent.mm.plugin.finder.convert.u4")
        val m = cls.declaredMethods.firstOrNull {
            it.name == "X" && it.parameterCount == 6 && it.returnType == Void.TYPE
        } ?: return
        m.isAccessible = true
        api.hook(m).setId("blackearstud.wekit.finder.comment_ads").intercept { chain ->
            val itemView = holderItemView(chain.args.getOrNull(0))
            if (itemView != null) restoreItemView(itemView)
            val result = chain.proceed()
            if (itemView != null) runCatching {
                if (on(WeKitPortKeys.FINDER_REMOVE_COMMENT_ADS) &&
                    hasFinderCommentAd(chain.args.getOrNull(1))) {
                    hideItemView(itemView)
                }
            }
            result
        }
    }

    private fun holderItemView(holder: Any?): View? {
        val owner = holder ?: return null
        return runCatching { findField(owner.javaClass, "itemView")?.get(owner) as? View }.getOrNull()
    }

    private fun hasFinderCommentAd(item: Any?): Boolean {
        val storage = invokeNoArg(item, "b") ?: return false
        val storageObject = invokeNoArg(storage, Host.FINDER_COMMENT_STORAGE_METHOD) ?: return false
        return invokeNoArg(storageObject, "getAdvertisement_info") != null
    }

    private fun hideItemView(view: View) {
        if (!hiddenItemViews.containsKey(view)) {
            hiddenItemViews[view] = HiddenItemState(view.visibility, view.layoutParams?.height)
        }
        view.visibility = View.GONE
        val lp = view.layoutParams
        if (lp != null && lp.height != 0) {
            lp.height = 0
            view.layoutParams = lp
        }
    }

    private fun restoreItemView(view: View) {
        val state = hiddenItemViews.remove(view) ?: return
        view.visibility = state.visibility
        val lp = view.layoutParams
        if (lp != null && state.height != null && lp.height != state.height) {
            lp.height = state.height
            view.layoutParams = lp
        }
    }

    // ------------------------------------------------------------ home panel

    private fun hookHomeSidePanel(loader: ClassLoader) {
        DrawerBridge(api, host, { on(WeKitPortKeys.HOME_SIDE_PANEL) }, report).install(loader)
    }

    // ------------------------------------------------------- official account ads

    private fun hookOfficialAccountAds(loader: ClassLoader) {
        val cls = loader.loadClass(Host.OFFICIAL_DISPATCH_CLASS)
        val m = cls.declaredMethods.firstOrNull { it.name == "dispatch" && it.parameterCount == 3 } ?: return
        m.isAccessible = true
        api.hook(m).setId("blackearstud.wekit.official_ads.dispatch").intercept { chain ->
            if (!on(WeKitPortKeys.OFFICIAL_ACCOUNT_ADS)) return@intercept chain.proceed()
            val request = chain.args.getOrNull(1) ?: return@intercept chain.proceed()
            val callback = chain.args.getOrNull(2) ?: return@intercept chain.proceed()
            val uri = invokeNoArg(request, "getUri") as? String ?: return@intercept chain.proceed()
            if (uri !in OFFICIAL_AD_URIS) return@intercept chain.proceed()
            if (Proxy.isProxyClass(callback.javaClass)) return@intercept chain.proceed()
            val args = chain.args.toTypedArray()
            args[2] = wrapOfficialCallback(loader, callback)
            chain.proceed(args)
        }
    }

    private fun wrapOfficialCallback(loader: ClassLoader, original: Any): Any {
        val iface = loader.loadClass("com.tencent.mm.network.l0")
        return Proxy.newProxyInstance(loader, arrayOf(iface)) { _, method, args ->
            when (method.name) {
                "hashCode" -> original.hashCode()
                "toString" -> original.toString()
                "equals" -> original == args?.getOrNull(0)
                "onGYNetEnd" -> {
                    runCatching { filterOfficialResponse(args) }
                        .onFailure { report("wekit.official_ads.tamper_failed", it) }
                    val a = args ?: emptyArray<Any?>()
                    method.invoke(original, *a)
                }
                else -> {
                    val a = args ?: emptyArray<Any?>()
                    method.invoke(original, *a)
                }
            }
        }
    }

    private fun filterOfficialResponse(args: Array<out Any?>?) {
        val respObj = args?.getOrNull(4) ?: return
        val respWrapper = findField(respObj.javaClass, "b")?.get(respObj)
            ?: invokeNoArg(respObj, "getRespObj")
            ?: return
        val pbObj = findField(respWrapper.javaClass, "a")?.get(respWrapper) ?: return
        val toBytes = findMethod(pbObj.javaClass, "toByteArray", 0) ?: return
        val original = toBytes.invoke(pbObj) as? ByteArray ?: return
        val modified = filterAdProtobuf(original) ?: return
        val parseFrom = findMethod(pbObj.javaClass, "parseFrom", 1, ByteArray::class.java) ?: return
        parseFrom.invoke(pbObj, modified)
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var c: Class<*>? = cls
        while (c != null) {
            c.declaredFields.firstOrNull { it.name == name }?.let {
                it.isAccessible = true
                return it
            }
            c = c.superclass
        }
        return null
    }

    private fun findMethod(cls: Class<*>, name: String, paramCount: Int, vararg paramTypes: Class<*>): Method? {
        var c: Class<*>? = cls
        while (c != null) {
            val m = c.declaredMethods.firstOrNull { candidate ->
                candidate.name == name && candidate.parameterCount == paramCount &&
                    (paramTypes.isEmpty() || candidate.parameterTypes.contentEquals(paramTypes))
            }
            if (m != null) {
                m.isAccessible = true
                return m
            }
            c = c.superclass
        }
        return cls.methods.firstOrNull { candidate ->
            candidate.name == name && candidate.parameterCount == paramCount &&
                (paramTypes.isEmpty() || candidate.parameterTypes.contentEquals(paramTypes))
        }
    }

    private fun invokeNoArg(obj: Any?, name: String): Any? {
        val o = obj ?: return null
        val m = findMethod(o.javaClass, name, 0) ?: return null
        return m.invoke(o)
    }

    private data class PbField(val number: Int, val wireType: Int, val raw: ByteArray, val payload: ByteArray?)

    private fun filterAdProtobuf(input: ByteArray): ByteArray? {
        if (input.isEmpty()) return null
        val hasPrefix = input.size >= 4 && (input[0].toInt() and 0xFF) == 0
        val prefixSize = if (hasPrefix) 4 else 0
        val body = if (hasPrefix) input.copyOfRange(4, input.size) else input
        val processed = filterAdMessage(body, 0) ?: return null
        if (!processed.second) return null
        val out = ByteArray(prefixSize + processed.first.size)
        System.arraycopy(input, 0, out, 0, prefixSize)
        System.arraycopy(processed.first, 0, out, prefixSize, processed.first.size)
        return out
    }

    private fun parsePbFields(data: ByteArray): List<PbField>? {
        val fields = ArrayList<PbField>()
        var pos = 0
        while (pos < data.size) {
            val start = pos
            val tag = readVarint(data, pos, data.size) ?: return null
            val number = (tag.first ushr 3).toInt()
            val wire = (tag.first and 7L).toInt()
            if (number <= 0) return null
            pos = tag.second
            var payload: ByteArray? = null
            when (wire) {
                0 -> pos = readVarint(data, pos, data.size)?.second ?: return null
                1 -> {
                    if (pos + 8 > data.size) return null
                    pos += 8
                }
                2 -> {
                    val len = readVarint(data, pos, data.size) ?: return null
                    val length = len.first
                    if (length < 0 || length > (data.size - len.second).toLong()) return null
                    pos = len.second
                    val intLen = length.toInt()
                    payload = data.copyOfRange(pos, pos + intLen)
                    pos += intLen
                }
                5 -> {
                    if (pos + 4 > data.size) return null
                    pos += 4
                }
                else -> return null
            }
            fields.add(PbField(number, wire, data.copyOfRange(start, pos), payload))
        }
        return fields
    }

    private fun readVarint(data: ByteArray, start: Int, end: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var pos = start
        while (pos < end && shift < 64) {
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
        }
        return null
    }

    private fun writeVarint(value: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var v = value
        while (true) {
            val b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v == 0L) {
                out.write(b)
                break
            }
            out.write(b or 0x80)
        }
        return out.toByteArray()
    }

    private fun writeDelimitedField(number: Int, payload: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(writeVarint(((number shl 3) or 2).toLong()))
        out.write(writeVarint(payload.size.toLong()))
        out.write(payload)
        return out.toByteArray()
    }

    private fun filterAdMessage(data: ByteArray, depth: Int): Pair<ByteArray, Boolean>? {
        if (depth > 20) return null
        val fields = parsePbFields(data) ?: return null
        val out = java.io.ByteArrayOutputStream()
        var changed = false
        for (f in fields) {
            val payload = f.payload
            if (f.wireType == 2 && payload != null) {
                val text = decodeUtf8(payload)
                if (text != null) {
                    val json = asAdControlJsonOrNull(text)
                    if (json != null) {
                        var modified = neutralizeAdKeys(json)
                        if (neutralizeEmbeddedAdJson(json)) modified = true
                        if (modified) {
                            out.write(writeDelimitedField(f.number, json.toString().toByteArray(Charsets.UTF_8)))
                            changed = true
                            continue
                        }
                    }
                }
                if (hasDirectAdCreative(payload)) {
                    changed = true
                    continue
                }
                if (text == null) {
                    val sub = filterAdMessage(payload, depth + 1)
                    if (sub != null && sub.second) {
                        out.write(writeDelimitedField(f.number, sub.first))
                        changed = true
                        continue
                    }
                }
            }
            out.write(f.raw)
        }
        return out.toByteArray() to changed
    }

    private fun hasDirectAdCreative(data: ByteArray): Boolean {
        val fields = parsePbFields(data) ?: return false
        return fields.any { it.wireType == 2 && it.payload != null && isAdCreativeMessage(it.payload) }
    }

    private fun isAdCreativeMessage(data: ByteArray): Boolean {
        val fields = parsePbFields(data) ?: return false
        val field = fields.firstOrNull { it.number == 1 && it.wireType == 2 } ?: return false
        val text = decodeUtf8(field.payload ?: return false) ?: return false
        return text.startsWith("ad_card")
    }

    private fun decodeUtf8(data: ByteArray): String? = runCatching {
        val s = String(data, Charsets.UTF_8)
        if (s.toByteArray(Charsets.UTF_8).contentEquals(data)) s else null
    }.getOrNull()

    private fun asAdControlJsonOrNull(text: String): JSONObject? {
        val s = text.trim()
        if (!s.startsWith("{") || !s.endsWith("}")) return null
        if (AD_JSON_KEYS.none { s.contains("\"$it\"") }) return null
        return runCatching { JSONObject(s) }.getOrNull()
    }

    private fun neutralizeAdKeys(json: JSONObject): Boolean {
        var modified = false
        for (key in AD_ARRAY_KEYS) {
            if (json.has(key)) {
                json.put(key, JSONArray())
                modified = true
            }
        }
        if (json.has(AD_NUM_KEY)) {
            json.put(AD_NUM_KEY, 0)
            modified = true
        }
        if (json.has(AD_CHECK_KEY)) {
            json.put(AD_CHECK_KEY, JSONObject(CHECK_AD_RESP_EMPTY))
            modified = true
        }
        return modified
    }

    private fun neutralizeEmbeddedAdJson(node: Any): Boolean {
        var modified = false
        when (node) {
            is JSONObject -> {
                val keys = ArrayList<String>()
                val it = node.keys()
                while (it.hasNext()) keys.add(it.next())
                for (key in keys) {
                    val value = node.opt(key)
                    if (value is String) {
                        val nested = asAdControlJsonOrNull(value)
                        if (nested != null) {
                            var m = neutralizeAdKeys(nested)
                            if (neutralizeEmbeddedAdJson(nested)) m = true
                            if (m) {
                                node.put(key, nested.toString())
                                modified = true
                            }
                        }
                    } else if (value is JSONObject || value is JSONArray) {
                        if (neutralizeEmbeddedAdJson(value)) modified = true
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val value = node.opt(i)
                    if (value is String) {
                        val nested = asAdControlJsonOrNull(value)
                        if (nested != null) {
                            var m = neutralizeAdKeys(nested)
                            if (neutralizeEmbeddedAdJson(nested)) m = true
                            if (m) {
                                node.put(i, nested.toString())
                                modified = true
                            }
                        }
                    } else if (value is JSONObject || value is JSONArray) {
                        if (neutralizeEmbeddedAdJson(value)) modified = true
                    }
                }
            }
        }
        return modified
    }

    // ------------------------------------------------------- finder download

    private fun hookFinderDownload(loader: ClassLoader) {
        for (name in Host.FINDER_MENU_CREATE_CLASSES) {
            val cls = runCatching { loader.loadClass(name) }.getOrNull() ?: continue
            val m = cls.declaredMethods.firstOrNull { it.name == "onCreateMMMenu" && it.parameterCount == 1 } ?: continue
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.finder.create.${cls.simpleName}").intercept { chain ->
                val result = chain.proceed()
                if (on(WeKitPortKeys.FINDER_DOWNLOAD_MEDIA)) {
                    val menu = chain.args.getOrNull(0) as? ContextMenu
                    if (menu != null) {
                        runCatching { addFinderMenu(menu) }.onFailure { report("wekit.finder.menu_failed", it) }
                    }
                }
                result
            }
        }
        for (selectName in Host.FINDER_MENU_SELECT_CLASSES) {
            val cls = runCatching { loader.loadClass(selectName) }.getOrNull() ?: continue
            val m = cls.declaredMethods.firstOrNull { it.name == "onMMMenuItemSelected" && it.parameterCount == 2 } ?: continue
            m.isAccessible = true
            api.hook(m).setId("blackearstud.wekit.finder.select.${cls.simpleName}").intercept { chain ->
                if (!on(WeKitPortKeys.FINDER_DOWNLOAD_MEDIA)) return@intercept chain.proceed()
                val item = chain.args.getOrNull(0) as? MenuItem
                if (item != null && (item.itemId == FINDER_DOWNLOAD_ID || item.itemId == FINDER_COPY_ID)) {
                    val feed = findFinderFeed(chain.thisObject, loader)
                    if (feed != null) {
                        runCatching { handleFinderMenu(item.itemId, feed, loader) }
                            .onFailure { report("wekit.finder.action_failed", it) }
                    }
                    return@intercept null
                }
                chain.proceed()
            }
        }
    }

    private fun addFinderMenu(menu: ContextMenu) {
        for (i in 0 until menu.size()) {
            if (menu.getItem(i).itemId == FINDER_DOWNLOAD_ID) return
        }
        menu.add(0, FINDER_COPY_ID, menu.size(), "复制链接")
        menu.add(0, FINDER_DOWNLOAD_ID, menu.size(), "下载媒体")
    }

    private fun findMenuAddMethod(cls: Class<*>): Method? {
        var c: Class<*>? = cls
        while (c != null) {
            c.declaredMethods.firstOrNull { m ->
                m.parameterCount == 3 && m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[1] == CharSequence::class.java &&
                    Drawable::class.java.isAssignableFrom(m.parameterTypes[2])
            }?.let {
                it.isAccessible = true
                return it
            }
            c = c.superclass
        }
        return null
    }

    private fun findFinderFeed(thisObj: Any?, loader: ClassLoader): Any? {
        val obj = thisObj ?: return null
        val baseClass = runCatching { loader.loadClass("com.tencent.mm.plugin.finder.model.BaseFinderFeed") }.getOrNull() ?: return null
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (baseClass.isAssignableFrom(f.type)) {
                    f.isAccessible = true
                    return f.get(obj)
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun handleFinderMenu(itemId: Int, feed: Any, loader: ClassLoader) {
        val feedObj = findField(feed.javaClass, "feedObject")?.get(feed) ?: return
        val mediaType = invokeNoArg(feedObj, "getMediaType") as? Int ?: return
        val mediaList = invokeNoArg(feedObj, "getMediaList") as? List<*> ?: emptyList<Any?>()
        val jsonList = mediaList.mapNotNull { media ->
            runCatching { invokeNoArg(media, "toJSON") as? JSONObject }.getOrNull()
        }
        if (jsonList.isEmpty()) return
        if (itemId == FINDER_COPY_ID) {
            val text = if (mediaType == 2) {
                jsonList.mapNotNull { json ->
                    val base = json.optString("url")
                    if (base.isEmpty()) null else base + json.optString("url_token")
                }.joinToString("\n")
            } else if (mediaType == 4) {
                val json = jsonList[0]
                val pcdn = json.optJSONObject("media_cdn_info")?.optString("pcdn_url").orEmpty()
                if (pcdn.isNotEmpty()) {
                    "链接: $pcdn"
                } else {
                    val url = json.optString("url") + json.optString("url_token")
                    val key = json.optString("decodeKey")
                    "链接: $url\n密钥: $key"
                }
            } else {
                ""
            }
            if (text.isNotEmpty()) {
                val cm = host.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Finder", text))
                toast("已复制链接")
            }
        } else if (itemId == FINDER_DOWNLOAD_ID) {
            if (mediaType == 2) {
                val urls = jsonList.mapNotNull { json ->
                    val base = json.optString("url")
                    if (base.isEmpty()) null else base + json.optString("url_token")
                }
                if (urls.isNotEmpty()) {
                    toast("开始下载图片")
                    downloadExecutor.execute {
                        var ok = 0
                        for (url in urls) {
                            if (downloadAndPublish(url, "image_${System.currentTimeMillis()}.png", "image/png", null)) ok++
                        }
                        toast(if (ok > 0) "图片已保存到 Downloads/黑耳钉" else "图片下载失败")
                    }
                }
            } else if (mediaType == 4) {
                val json = jsonList[0]
                val pcdn = json.optJSONObject("media_cdn_info")?.optString("pcdn_url").orEmpty()
                if (pcdn.isNotEmpty()) {
                    toast("开始下载视频")
                    downloadExecutor.execute {
                        val ok = downloadAndPublish(pcdn, "video_${System.currentTimeMillis()}.mp4", "video/mp4", null)
                        toast(if (ok) "视频已保存到 Downloads/黑耳钉" else "视频下载失败")
                    }
                } else {
                    val url = json.optString("url")
                    val token = json.optString("url_token")
                    val key = json.optString("decodeKey")
                    if (url.isNotEmpty() && key.isNotEmpty()) {
                        toast("开始下载并解密视频")
                        downloadExecutor.execute {
                            val ok = runCatching {
                                val bigKey = BigInteger(key)
                                downloadAndPublish(preferCompatibleVideoFormat(url + token),
                                    "video_${System.currentTimeMillis()}.mp4", "video/mp4", bigKey)
                            }.onFailure { report("wekit.finder.video_failed", it) }.getOrDefault(false)
                            toast(if (ok) "视频已保存到 Downloads/黑耳钉" else "视频下载失败")
                        }
                    } else {
                        toast("视频地址或密钥缺失")
                    }
                }
            } else {
                toast("暂不支持该媒体类型")
            }
        }
    }

    private fun toast(message: String) {
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(host, message, Toast.LENGTH_SHORT).show() }
        }
    }

    private val downloadExecutor: java.util.concurrent.ExecutorService =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "blackearstud-wekit-download").apply { isDaemon = true }
        }

    private fun downloadAndPublish(url: String, fileName: String, mime: String, decryptKey: BigInteger?): Boolean {
        val temp = File(host.cacheDir, "wekit_${System.nanoTime()}.part")
        return try {
            downloadToFile(url, temp)
            publishToDownloads(fileName, mime, temp, decryptKey)
        } catch (t: Throwable) {
            report("wekit.finder.download_failed", t)
            false
        } finally {
            runCatching { temp.delete() }
        }
    }

    private fun downloadToFile(url: String, target: File) {
        val conn = URL(url).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
    }

    private fun publishToDownloads(fileName: String, mime: String, source: File, decryptKey: BigInteger?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/黑耳钉")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = host.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            return try {
                val out = host.contentResolver.openOutputStream(uri) ?: run {
                    host.contentResolver.delete(uri, null, null)
                    return false
                }
                out.use { writeToFinal(source, it, decryptKey) }
                host.contentResolver.update(uri, ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }, null, null)
                true
            } catch (t: Throwable) {
                report("wekit.finder.publish_failed", t)
                runCatching { host.contentResolver.delete(uri, null, null) }
                false
            }
        }
        return try {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "黑耳钉")
            if (!dir.exists()) dir.mkdirs()
            File(dir, fileName).outputStream().use { writeToFinal(source, it, decryptKey) }
            true
        } catch (t: Throwable) {
            report("wekit.finder.publish_failed", t)
            false
        }
    }

    private fun writeToFinal(source: File, out: OutputStream, decryptKey: BigInteger?) {
        if (decryptKey == null) {
            source.inputStream().use { it.copyTo(out) }
            return
        }
        source.inputStream().use { input ->
            val prefix = ByteArray(ENCRYPTED_PREFIX_SIZE)
            var read = 0
            while (read < prefix.size) {
                val n = input.read(prefix, read, prefix.size - read)
                if (n < 0) break
                read += n
            }
            if (read > 0) {
                if (read >= ENCRYPTED_PREFIX_SIZE) decryptBuffer(prefix, decryptKey)
                out.write(prefix, 0, read)
            }
            input.copyTo(out)
        }
    }

    private fun preferCompatibleVideoFormat(url: String): String {
        return runCatching {
            val uri = Uri.parse(url)
            val baseData = uri.getQueryParameter("basedata") ?: return url
            val decoded = Base64.decode(baseData, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            if (decoded.size < 2 || decoded[0] != 0x08.toByte() || decoded[1].toInt() != VIDEO_FORMAT_H266) return url
            decoded[1] = VIDEO_FORMAT_H265.toByte()
            val replacement = Base64.encodeToString(decoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val encodedQuery = uri.encodedQuery ?: return url
            val oldParameter = "basedata=${Uri.encode(baseData)}"
            val newParameter = "basedata=${Uri.encode(replacement)}"
            val newQuery = encodedQuery.replaceFirst(oldParameter, newParameter)
            if (newQuery == encodedQuery) url else uri.buildUpon().encodedQuery(newQuery).build().toString()
        }.getOrDefault(url)
    }

    private fun decryptBuffer(buffer: ByteArray, key: BigInteger) {
        if (buffer.isEmpty() || buffer.size < ENCRYPTED_PREFIX_SIZE) return
        val cryptoState = CryptoState(key)
        val limit = ENCRYPTED_PREFIX_SIZE
        for (i in 0 until limit step 8) {
            val f = cryptoState.f
            val keyBlock = cryptoState.c[f]
            if (f == 0) {
                cryptoState.updateState()
                cryptoState.f = 255
            } else {
                cryptoState.f = f - 1
            }
            val keyBytes = ByteArray(8)
            for (j in 0 until 8) {
                val shifted = keyBlock.shiftRight(j * 8)
                val masked = shifted.and(BigInteger.valueOf(255))
                keyBytes[7 - j] = (masked.toByteArray().lastOrNull() ?: 0).toByte()
            }
            for (j in 0 until 8) {
                val bufferIndex = i + j
                if (bufferIndex >= limit) return
                buffer[bufferIndex] = (buffer[bufferIndex].toInt() xor keyBytes[j].toInt()).toByte()
            }
        }
    }

    private class CryptoState(bigInteger: BigInteger) {
        private val mask = BigInteger("ffffffffffffffff", 16)
        val b: Array<BigInteger> = Array(8) { BigInteger("9e3779b97f4a7c13", 16) }
        val c: Array<BigInteger> = Array(256) { BigInteger.ZERO }
        val d: Array<BigInteger> = Array(256) { BigInteger.ZERO }
        val e: Array<BigInteger> = Array(256) { BigInteger.ZERO }
        var f: Int = 255

        init {
            c[0] = bigInteger
            repeat(4) { mix(b) }
            var i6 = 0
            while (i6 < 256) {
                for (j in 0 until 8) b[j] = b[j].add(c[i6 + j]).and(mask)
                mix(b)
                for (j in 0 until 8) d[i6 + j] = b[j]
                i6 += 8
            }
            var i11 = 0
            while (i11 < 256) {
                for (j in 0 until 8) b[j] = b[j].add(d[i11 + j]).and(mask)
                mix(b)
                for (j in 0 until 8) d[i11 + j] = b[j]
                i11 += 8
            }
            updateState()
        }

        private fun mix(state: Array<BigInteger>) {
            state[0] = state[0].subtract(state[4]).and(mask)
            state[5] = state[5].xor(state[7].shiftRight(9)).and(mask)
            state[7] = state[7].add(state[0]).and(mask)
            state[1] = state[1].subtract(state[5]).and(mask)
            state[6] = state[6].xor(state[0].shiftLeft(9)).and(mask)
            state[0] = state[0].add(state[1]).and(mask)
            state[2] = state[2].subtract(state[6]).and(mask)
            state[7] = state[7].xor(state[1].shiftRight(23)).and(mask)
            state[1] = state[1].add(state[2]).and(mask)
            state[3] = state[3].subtract(state[7]).and(mask)
            state[0] = state[0].xor(state[2].shiftLeft(15)).and(mask)
            state[2] = state[2].add(state[3]).and(mask)
            state[4] = state[4].subtract(state[0]).and(mask)
            state[1] = state[1].xor(state[3].shiftRight(14)).and(mask)
            state[3] = state[3].add(state[4]).and(mask)
            state[5] = state[5].subtract(state[1]).and(mask)
            state[2] = state[2].xor(state[4].shiftLeft(20)).and(mask)
            state[4] = state[4].add(state[5]).and(mask)
            state[6] = state[6].subtract(state[2]).and(mask)
            state[3] = state[3].xor(state[5].shiftRight(17)).and(mask)
            state[5] = state[5].add(state[6]).and(mask)
            state[7] = state[7].subtract(state[3]).and(mask)
            state[4] = state[4].xor(state[6].shiftLeft(14)).and(mask)
            state[6] = state[6].add(state[7]).and(mask)
        }

        fun updateState() {
            e[2] = e[2].add(BigInteger.ONE).and(mask)
            e[1] = e[1].add(e[2]).and(mask)
            for (i in 0 until 256) {
                when (i % 4) {
                    0 -> e[0] = e[0].xor(e[0].shiftLeft(21)).not().and(mask)
                    1 -> e[0] = e[0].xor(e[0].shiftRight(5))
                    2 -> e[0] = e[0].xor(e[0].shiftLeft(12))
                    3 -> e[0] = e[0].xor(e[0].shiftRight(33))
                }
                e[0] = e[0].add(d[(i + 128) % 256]).and(mask)
                val di = d[i]
                val index1 = di.shiftRight(3).mod(BigInteger.valueOf(256)).toInt()
                val s = d[index1].add(e[0]).add(e[1]).and(mask)
                d[i] = s
                val index2 = s.shiftRight(11).mod(BigInteger.valueOf(256)).toInt()
                e[1] = d[index2].add(di).and(mask)
                c[i] = e[1]
            }
        }
    }

    companion object {
        private const val ID = "[A-Za-z_$][A-Za-z0-9_$]*"
        private const val SKIP_DELAY_MS = 200
        private val SDK_CANDIDATES = listOf(
            "WAAppAd.js", "WAGameAd.js", "WASplashAdFloatWindow.js", "WASplashadWorker.js",
            "app-ad.js", "app-ad", "WAAd.js", "WASdkAd.js"
        )
        private val REWARDED_AD_POS_IDS = setOf(
            "1030436212907001", "5010365819466098", "7090665964306299"
        )
        private val LIVE_PHOTO_KEYS = setOf(
            "clicfg_live_photo_switch", "clicfg_live_photo_extra_manufacturer",
            "clicfg_chatting_c2c_live_send_v4", "clicfg_chatting_c2c_live_preview_v2",
            "clicfg_sns_publish_live_photo_v2", "clicfg_sns_check_sys_live_photo",
            "clicfg_sns_save_live_photo"
        )
        private val OFFICIAL_AD_URIS = setOf(
            "/cgi-bin/mmbiz-bin/timeline/bizmsgresortv2",
            "/cgi-bin/mmbiz-bin/timeline/getrecommendfeedsv2",
            "/cgi-bin/mmbiz-bin/batchgetmsglist",
        )
        private val AD_ARRAY_KEYS = setOf("ad_slot_data", "advertisement_info", "no_ad_indicator_info")
        private const val AD_NUM_KEY = "advertisement_num"
        private const val AD_CHECK_KEY = "check_ad_resp"
        private val AD_JSON_KEYS = AD_ARRAY_KEYS + setOf(AD_NUM_KEY, AD_CHECK_KEY)
        private const val CHECK_AD_RESP_EMPTY = "{\"aid\":\"0\",\"del_aid\":[],\"offline_aid\":[],\"online_aid\":[]}"
        private const val ENCRYPTED_PREFIX_SIZE = 128 * 1024
        private const val VIDEO_FORMAT_H265 = 2
        private const val VIDEO_FORMAT_H266 = 3
        private const val FINDER_DOWNLOAD_ID = 777007
        private const val FINDER_COPY_ID = 777004
    }
}
