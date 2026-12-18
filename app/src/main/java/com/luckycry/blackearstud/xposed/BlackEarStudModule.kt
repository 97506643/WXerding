package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.concurrent.atomic.AtomicBoolean

/** The root owns framework callbacks; a single selected engine owns feature hooks. */
interface HostEngineRuntime {
    fun bootstrap(host: Application)
}

class BlackEarStudModule : XposedModule() {
    @Volatile private var processName: String? = null
    @Volatile private var engine: HostEngineRuntime? = null
    private val attachRegistered = AtomicBoolean(false)
    private val selectedOnce = AtomicBoolean(false)

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
        processName = param.processName
        log(Log.INFO, TAG, "module.loaded process=$processName api=$apiVersion")
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        super.onPackageReady(param)
        if (!HostVersionRouting.acceptsProcess(param.packageName, processName)) return
        if (!attachRegistered.compareAndSet(false, true)) return
        runCatching {
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            hook(attach).setId("blackearstud.bootstrap").intercept { chain ->
                // Native errors propagate. Route only after attach and Tinker's loader setup.
                val result = chain.proceed()
                val host = chain.thisObject as? Application
                if (host?.packageName == HostVersionRouting.WECHAT_PACKAGE) selectAndBootstrap(host)
                result
            }
        }.onFailure {
            attachRegistered.set(false)
            log(Log.ERROR, TAG, "bootstrap.hook_failed", IllegalStateException(it.javaClass.name))
        }
    }

    @Suppress("DEPRECATION")
    private fun selectAndBootstrap(host: Application) {
        // Mark before constructing an engine. Partial installs must never cause cross-version
        // fallback, retries or a second set of listeners in this process.
        if (!selectedOnce.compareAndSet(false, true)) return
        runCatching {
            val info = host.packageManager.getPackageInfo(HostVersionRouting.WECHAT_PACKAGE, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            val selected = HostVersionRouting.select(host.packageName, processName,
                info.versionName, code, Process.is64Bit(), Build.SUPPORTED_ABIS)
            if (selected == null) {
                log(Log.ERROR, TAG, "host.unsupported version=${info.versionName}/$code；仅适配8.0.80/3220与8.0.81/3240 arm64")
                return@runCatching
            }
            // Optional read-only legacy seed is main-only, after exact host selection.
            val legacy: SharedPreferences? = if (processName == HostVersionRouting.WECHAT_PACKAGE)
                runCatching { getRemotePreferences("blackearstud.settings.v1") }.getOrNull() else null
            val type = Class.forName(selected.engineClass, false, javaClass.classLoader)
            check(HostEngineRuntime::class.java.isAssignableFrom(type))
            val selectedEngine = type.getConstructor(XposedInterface::class.java,
                String::class.java, SharedPreferences::class.java)
                .newInstance(this, processName, legacy) as HostEngineRuntime
            engine = selectedEngine // Keep only this engine alive, including during async startup.
            log(Log.INFO, TAG, "host.selected version=${selected.versionName}/${selected.versionCode}")
            selectedEngine.bootstrap(host)
        }.onFailure {
            // Async/per-feature failures keep their original handling inside the selected engine.
            // Do not construct another engine after an unknown partial initialization.
            log(Log.ERROR, TAG, "bootstrap.failed", IllegalStateException(it.javaClass.name))
        }
    }

    companion object { private const val TAG = "BlackEarStud" }
}
