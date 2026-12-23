package com.luckycry.plugin

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.luckycry.plugin.engine.PluginScriptEngine
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/** Object exposed to BeanShell scripts through the prelude. */
class PluginScriptApi(
    private val context: Context,
    private val hostContext: Context,
    private val classLoader: ClassLoader,
    val pluginId: String,
    val pluginName: String,
    val pluginDir: File,
    val cacheDir: File,
    val hostVersionName: String,
    val hostVersionCode: Long,
    private val xposed: XposedInterface,
    private val info: PluginStore.PluginInfo,
    private val report: (String, Throwable?) -> Unit,
    private val requestReload: () -> Unit
) {
    @Volatile var engine: PluginScriptEngine? = null
    private val configLock = Any()
    private val config = PluginStore.readConfig(info)
    private val handleSequence = AtomicLong(0)
    private val handles = CopyOnWriteArrayList<XposedInterface.HookHandle>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun log(message: Any?) {
        val text = message?.toString().orEmpty().take(4096)
        PluginStore.appendLog(info, text)
        runCatching { android.util.Log.i("BlackEarStud/Plugin", "[$pluginName] $text") }
    }

    fun toast(message: String?) {
        val text = message?.toString().orEmpty().take(400)
        if (text.isEmpty()) return
        mainHandler.post {
            runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
        }
    }

    fun getString(key: String?, defValue: String?): String? {
        val name = key?.takeIf { it.isNotEmpty() } ?: return defValue
        return synchronized(configLock) { config.getProperty(name, defValue) }
    }

    fun putString(key: String?, value: String?) {
        val name = key?.takeIf { it.isNotEmpty() } ?: return
        synchronized(configLock) {
            config.setProperty(name, value.orEmpty())
            if (!PluginStore.writeConfig(info, config)) log("保存 config.prop 失败")
        }
    }

    fun getStringSet(key: String?, defValue: Set<*>?): Set<String>? {
        val name = key?.takeIf { it.isNotEmpty() } ?: return defValue?.mapNotNull { it?.toString() }?.toSet()
        val raw = synchronized(configLock) { config.getProperty(name, null) } ?: return defValue?.mapNotNull { it?.toString() }?.toSet()
        if (raw.isEmpty()) return emptySet()
        return raw.split('\n').filter { it.isNotEmpty() }.toCollection(LinkedHashSet())
    }

    fun putStringSet(key: String?, value: Set<*>?) {
        val name = key?.takeIf { it.isNotEmpty() } ?: return
        val encoded = value?.mapNotNull { it?.toString() }?.joinToString("\n").orEmpty()
        synchronized(configLock) {
            config.setProperty(name, encoded)
            if (!PluginStore.writeConfig(info, config)) log("保存 config.prop 失败")
        }
    }

    fun findClass(className: String?): Class<*>? {
        val name = className?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Class.forName(name, false, classLoader) }.getOrNull()
            ?: runCatching { classLoader.loadClass(name) }.getOrNull()
    }

    private fun targetClass(instance: Any?): Class<*>? = when (instance) {
        null -> null
        is Class<*> -> instance
        else -> instance.javaClass
    }

    private fun allMethods(clazz: Class<*>): List<Method> {
        val result = LinkedHashMap<String, Method>()
        var current: Class<*>? = clazz
        while (current != null) {
            for (method in runCatching { current.declaredMethods }.getOrDefault(emptyArray())) {
                val key = method.name + method.parameterTypes.joinToString(",") { it.name }
                result.putIfAbsent(key, method)
            }
            current = current.superclass
        }
        for (method in runCatching { clazz.methods }.getOrDefault(emptyArray())) {
            val key = method.name + method.parameterTypes.joinToString(",") { it.name }
            result.putIfAbsent(key, method)
        }
        return result.values.toList()
    }

    fun firstMethod(instance: Any?, methodName: String?): Method? = firstMethod(instance, methodName, -1)

    fun firstMethod(instance: Any?, methodName: String?, paramCount: Int): Method? {
        val clazz = targetClass(instance) ?: return null
        val name = methodName ?: return null
        return allMethods(clazz).firstOrNull {
            it.name == name && (paramCount < 0 || it.parameterTypes.size == paramCount)
        }?.also { runCatching { it.isAccessible = true } }
    }

    fun firstConstructor(instance: Any?, paramCount: Int): Constructor<*>? {
        val clazz = targetClass(instance) ?: return null
        return runCatching { clazz.declaredConstructors }
            .getOrDefault(emptyArray())
            .firstOrNull { paramCount < 0 || it.parameterTypes.size == paramCount }
            ?.also { runCatching { it.isAccessible = true } }
    }

    fun firstField(instance: Any?, fieldName: String?): Field? {
        val clazz = targetClass(instance) ?: return null
        val name = fieldName ?: return null
        var current: Class<*>? = clazz
        while (current != null) {
            runCatching { current.declaredFields }.getOrDefault(emptyArray()).firstOrNull { it.name == name }
                ?.let { field ->
                    runCatching { field.isAccessible = true }
                    return field
                }
            current = current.superclass
        }
        return null
    }

    private fun wrap(type: Class<*>): Class<*> = when (type) {
        Boolean::class.javaPrimitiveType -> Boolean::class.javaObjectType
        Byte::class.javaPrimitiveType -> Byte::class.javaObjectType
        Char::class.javaPrimitiveType -> Char::class.javaObjectType
        Short::class.javaPrimitiveType -> Short::class.javaObjectType
        Int::class.javaPrimitiveType -> Int::class.javaObjectType
        Long::class.javaPrimitiveType -> Long::class.javaObjectType
        Float::class.javaPrimitiveType -> Float::class.javaObjectType
        Double::class.javaPrimitiveType -> Double::class.javaObjectType
        else -> type
    }

    private fun argsMatch(params: Array<Class<*>>, args: Array<Any?>): Boolean {
        if (params.size != args.size) return false
        for (i in params.indices) {
            val arg = args[i] ?: if (params[i].isPrimitive) return false else continue
            if (!wrap(params[i]).isAssignableFrom(arg.javaClass)) return false
        }
        return true
    }

    fun invokeMethod(instance: Any?, methodName: String?): Any? = invokeMethod(instance, methodName, 0, emptyArray())

    fun invokeMethod(instance: Any?, methodName: String?, paramCount: Int): Any? {
        if (paramCount != 0) return null
        return invokeMethod(instance, methodName, 0, emptyArray())
    }

    fun invokeMethod(instance: Any?, methodName: String?, params: Array<Any?>?): Any? =
        invokeMethod(instance, methodName, params?.size ?: 0, params)

    fun invokeMethod(instance: Any?, methodName: String?, paramCount: Int, params: Array<Any?>?): Any? {
        val clazz = targetClass(instance) ?: return null
        val args = params ?: emptyArray()
        val name = methodName ?: return null
        val method = allMethods(clazz).firstOrNull {
            it.name == name && (it.parameterTypes.size == paramCount) && argsMatch(it.parameterTypes, args)
        } ?: allMethods(clazz).firstOrNull { it.name == name && it.parameterTypes.size == paramCount }
            ?: return null
        runCatching { method.isAccessible = true }
        val receiver = if (Modifier.isStatic(method.modifiers)) null else instance
        return invokeReflective(method, receiver, args)
    }

    fun createInstance(instance: Any?, paramCount: Int, params: Array<Any?>?): Any? {
        val clazz = targetClass(instance) ?: return null
        val args = params ?: emptyArray()
        val constructors = runCatching { clazz.declaredConstructors }.getOrDefault(emptyArray())
        val constructor = constructors.firstOrNull { it.parameterTypes.size == paramCount && argsMatch(it.parameterTypes, args) }
            ?: constructors.firstOrNull { it.parameterTypes.size == paramCount } ?: return null
        runCatching { constructor.isAccessible = true }
        return invokeReflective(constructor, null, args)
    }

    fun getField(instance: Any?, fieldName: String?): Any? {
        val field = firstField(instance, fieldName) ?: return null
        val receiver = if (Modifier.isStatic(field.modifiers) || instance is Class<*>) null else instance
        return runCatching { field.get(receiver) }.getOrElse { log("读取字段 $fieldName 失败: ${it.message}"); null }
    }

    fun setField(instance: Any?, fieldName: String?, value: Any?) {
        val field = firstField(instance, fieldName) ?: return
        val receiver = if (Modifier.isStatic(field.modifiers) || instance is Class<*>) null else instance
        runCatching { field.set(receiver, value) }.onFailure { log("写入字段 $fieldName 失败: ${it.message}") }
    }

    private fun invokeReflective(target: java.lang.reflect.AccessibleObject, receiver: Any?, args: Array<Any?>): Any? {
        return try {
            when (target) {
                is Method -> target.invoke(receiver, *args)
                is Constructor<*> -> target.newInstance(*args)
                else -> null
            }
        } catch (error: InvocationTargetException) {
            val cause = error.targetException ?: error
            throw IllegalStateException("反射调用失败: ${cause.javaClass.simpleName}: ${cause.message}", cause)
        }
    }

    fun loadJava(path: String?) {
        val name = path?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val file = File(name).let { if (it.isAbsolute) it else File(pluginDir, name) }
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return
        val base = runCatching { pluginDir.canonicalFile }.getOrNull() ?: return
        if (!canonical.toPath().startsWith(base.toPath())) {
            log("拒绝加载插件目录之外的脚本: $name")
            return
        }
        if (!canonical.isFile) {
            log("脚本文件不存在: $name")
            return
        }
        engine?.source(canonical.absolutePath)
    }

    fun eval(code: String?) {
        if (code == null) return
        engine?.eval(code)
    }

    fun useCallback(callbackName: String?, methodName: String?) {
        val callback = callbackName?.trim().orEmpty()
        val method = methodName?.trim().orEmpty()
        if (!method.matches(Regex("[A-Za-z_$][A-Za-z0-9_$]*"))) {
            log("useCallback 方法名不合法: $method")
            return
        }
        val wrapper = when (callback) {
            "onLoad" -> "void onLoad() { $method(); }"
            "onUnload" -> "void onUnload() { $method(); }"
            "openSettings" -> "void openSettings() { $method(); }"
            "onHandleMsg" -> "void onHandleMsg(Object msg) { $method(msg); }"
            "onClickSendBtn" -> "boolean onClickSendBtn(String text) { return Boolean.TRUE.equals($method(text)); }"
            else -> {
                log("不支持的 useCallback 回调: $callback")
                return
            }
        }
        engine?.eval(wrapper)
    }

    fun reloadPlugin() {
        requestReload()
    }

    fun hookBefore(member: Any?, callback: Any?): Any? = installHook(member, callback, HookMode.BEFORE)
    fun hookAfter(member: Any?, callback: Any?): Any? = installHook(member, callback, HookMode.AFTER)
    fun hookReplace(member: Any?, callback: Any?): Any? = installHook(member, callback, HookMode.REPLACE)

    private enum class HookMode { BEFORE, AFTER, REPLACE }

    private fun installHook(member: Any?, callback: Any?, mode: HookMode): Any? {
        val executable = member as? Executable
        if (executable == null) {
            log("hook 目标不是 Method/Constructor")
            return null
        }
        runCatching { executable.isAccessible = true }
        return runCatching {
            val handle = xposed.hook(executable)
                .setId("blackearstud.plugin.$pluginId.hook.${handleSequence.incrementAndGet()}")
                .intercept { chain ->
                    val original = chain.args.toTypedArray()
                    val param = PluginHookParam(chain.thisObject, original.copyOf(), chain.executable)
                    fun changed(): Boolean {
                        val args = param.args
                        if (args.size != original.size) return true
                        for (i in args.indices) if (args[i] !== original[i]) return true
                        return false
                    }
                    when (mode) {
                        HookMode.BEFORE -> {
                            invokeConsumer(callback, param)
                            if (param.throwable != null) throw param.throwable!!
                            if (param.isResultSet) return@intercept param.result
                            if (changed()) chain.proceed(param.args) else chain.proceed()
                        }
                        HookMode.AFTER -> {
                            val result = if (changed()) chain.proceed(param.args) else chain.proceed()
                            param.result = result
                            invokeConsumer(callback, param)
                            if (param.throwable != null) throw param.throwable!!
                            if (param.isResultSet) param.result else result
                        }
                        HookMode.REPLACE -> {
                            val replacement = invokeFunction(callback, param)
                            if (param.throwable != null) throw param.throwable!!
                            if (param.isResultSet) param.result else replacement
                        }
                    }
                }
            handles += handle
            PluginHookHandle(handle)
        }.onFailure { log("安装 Hook 失败: ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()
    }

    private fun invokeConsumer(callback: Any?, param: PluginHookParam) {
        if (callback == null) return
        try {
            @Suppress("UNCHECKED_CAST")
            when (callback) {
                is java.util.function.Consumer<*> -> (callback as java.util.function.Consumer<Any?>).accept(param)
                else -> {
                    val method = callback.javaClass.methods.firstOrNull { it.name == "accept" && it.parameterCount == 1 }
                    if (method == null) { log("钩子回调不支持: ${callback.javaClass.name}"); return }
                    runCatching { method.isAccessible = true }
                    method.invoke(callback, param)
                }
            }
        } catch (error: Throwable) {
            val cause = (error as? InvocationTargetException)?.targetException ?: error
            log("钩子回调执行失败: ${cause.javaClass.simpleName}: ${cause.message}")
            report("plugin_hook_callback", cause)
        }
    }

    private fun invokeFunction(callback: Any?, param: PluginHookParam): Any? {
        if (callback == null) return null
        return try {
            @Suppress("UNCHECKED_CAST")
            when (callback) {
                is java.util.function.Function<*, *> -> (callback as java.util.function.Function<Any?, Any?>).apply(param)
                else -> {
                    val method = callback.javaClass.methods.firstOrNull { it.name == "apply" && it.parameterCount == 1 }
                    if (method == null) { log("钩子替换回调不支持: ${callback.javaClass.name}"); return null }
                    runCatching { method.isAccessible = true }
                    method.invoke(callback, param)
                }
            }
        } catch (error: Throwable) {
            val cause = (error as? InvocationTargetException)?.targetException ?: error
            log("钩子替换回调执行失败: ${cause.javaClass.simpleName}: ${cause.message}")
            report("plugin_hook_replace", cause)
            null
        }
    }

    fun unhook(handle: Any?) {
        if (handle is PluginHookHandle) {
            handle.unhook()
            handles.remove(handle.raw)
        }
    }

    fun unhookAll() {
        for (handle in handles.toList()) {
            handles.remove(handle)
            runCatching { handle.unhook() }
        }
    }
}

class PluginHookHandle(internal val raw: XposedInterface.HookHandle) {
    fun unhook() {
        runCatching { raw.unhook() }
    }
}
