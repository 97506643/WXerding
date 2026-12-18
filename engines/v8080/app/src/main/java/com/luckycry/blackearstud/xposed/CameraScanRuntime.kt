package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Verified only for official WeChat 8.0.80/3220 ARM64. The module entry must
 * enforce its existing package/process/version/ABI gate before calling install.
 * Changes only the image-result source pair (1,34) to the native camera pair
 * (0,4); never rewrites QR payloads or intercepts payment confirmations/results.
 */
internal class CameraScanRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private var installed = false
    private val preferenceErrorReported = AtomicBoolean(false)
    private val firstRewriteReported = AtomicBoolean(false)

    @Synchronized
    fun install(loader: ClassLoader) {
        if (installed) return
        val owner = loader.loadClass("r84.v")
        val target = owner.declaredMethods.singleOrNull { method ->
            method.name == "g" && method.returnType == Void.TYPE &&
                Modifier.isPublic(method.modifiers) && !Modifier.isStatic(method.modifiers) &&
                !Modifier.isAbstract(method.modifiers) &&
                method.parameterTypes.map { it.name } == PARAMETER_NAMES
        }?.apply { isAccessible = true }
            ?: error("camera_scan.method_not_matched_8080")

        api.hook(target).setId("blackearstud.other.camera_scan").intercept { chain ->
            if (!enabled()) return@intercept chain.proceed()
            val args = chain.args
            if (args.size != 16 || args[0] !is Activity || args[1] !is String) {
                return@intercept chain.proceed()
            }
            // API102 exposes boxed JVM arguments. Do not narrow Long/Double or
            // arbitrary Number values, which could truncate or wrap to 1/34.
            val source = args[3] as? Int ?: return@intercept chain.proceed()
            val scene = args[4] as? Int ?: return@intercept chain.proceed()
            if (source != 1 || scene != 34) return@intercept chain.proceed()
            val modified = args.toTypedArray()
            modified[3] = 0
            modified[4] = 4
            if (firstRewriteReported.compareAndSet(false, true)) {
                safeReport("camera_scan.source_rewritten 1/34->0/4")
            }
            // Exactly one synchronous native call. All other argument objects,
            // including the payload String, Bundle and native callbacks, survive
            // by identity; no asynchronous replay, fabricated result or bypass.
            chain.proceed(modified)
        }
        installed = true
        safeReport("camera_scan.installed_8080")
    }

    private fun enabled(): Boolean = try {
        prefs?.getBoolean(KEY_ENABLED, false) == true
    } catch (error: Exception) {
        if (preferenceErrorReported.compareAndSet(false, true)) {
            // Do not forward messages/stack data from a host exception: they may
            // contain scanned content. Record only a class name and fixed stage.
            safeReport("camera_scan.preferences_failed type=${error.javaClass.name}")
        }
        false
    }

    private fun safeReport(message: String) {
        try { report(message, null) } catch (_: Exception) { }
    }

    companion object {
        private const val KEY_ENABLED = "fake_camera_scan_enabled"
        private val PARAMETER_NAMES = listOf(
            "android.app.Activity", "java.lang.String", "int", "int", "int",
            "java.lang.String", "int", "int", "b84.d",
            "com.tencent.mm.plugin.scanner.view.s", "android.os.Bundle", "boolean",
            "int", "boolean", "com.tencent.qbar.ScanIdentifyReportInfo", "gd5.tc0"
        )
    }
}
