package io.github.libxposed.api

import android.content.SharedPreferences
import java.lang.reflect.Method

interface XposedInterface

interface XposedModuleInterface {
    interface ModuleLoadedParam { val processName: String? }
    interface PackageReadyParam { val packageName: String? }
}

enum class InstallFailure { HOOK, SET_ID, BEFORE_CAPTURE, AFTER_CAPTURE }

data class RecordedLog(val level: Int, val tag: String, val message: String, val error: Throwable?)
data class CapturedHook(val method: Method, val id: String?, val callback: (Chain) -> Any?)

class Chain(val thisObject: Any?, private val original: () -> Any?) {
    var proceeds: Int = 0
        private set
    fun proceed(): Any? {
        proceeds++
        return original()
    }
}

open class XposedModule : XposedInterface {
    val apiVersion = 102
    val hooks = mutableListOf<CapturedHook>()
    val logs = mutableListOf<RecordedLog>()
    val preferenceNames = mutableListOf<String>()
    var preferenceSeed: SharedPreferences? = null
    var preferenceFailure: Throwable? = null
    var installFailure: InstallFailure? = null
    var hookAttempts = 0
        private set

    open fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) = Unit
    open fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) = Unit

    fun hook(method: Method): HookBuilder {
        hookAttempts++
        val failure = installFailure
        installFailure = null // An injected failure affects one install attempt.
        if (failure == InstallFailure.HOOK) throw IllegalStateException("framework hook failed")
        return HookBuilder(method, failure)
    }

    inner class HookBuilder(private val method: Method, private val failure: InstallFailure?) {
        private var id: String? = null
        fun setId(value: String): HookBuilder {
            if (failure == InstallFailure.SET_ID) throw IllegalStateException("framework setId failed")
            id = value
            return this
        }
        fun intercept(callback: (Chain) -> Any?) {
            if (failure == InstallFailure.BEFORE_CAPTURE) throw IllegalStateException("framework install failed")
            hooks += CapturedHook(method, id, callback)
            if (failure == InstallFailure.AFTER_CAPTURE) throw IllegalStateException("framework failed after install")
        }
    }

    fun getRemotePreferences(name: String): SharedPreferences? {
        preferenceNames += name
        preferenceFailure?.let { throw it }
        return preferenceSeed
    }

    fun log(level: Int, tag: String, message: String, error: Throwable? = null) {
        logs += RecordedLog(level, tag, message, error)
    }
}
