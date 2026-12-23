package com.luckycry.plugin

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.util.Log
import android.view.View
import android.widget.TextView
import com.luckycry.plugin.engine.PluginScriptEngine
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Process-local plugin runtime: real BeanShell-Rust execution, lifecycle, hooks and file import. */
class PluginRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val modulePath: String?,
    private val report: (String, Throwable?) -> Unit
) {
    data class Entry(
        val id: String,
        val name: String,
        val author: String,
        val version: String,
        val process: String,
        val enabled: Boolean,
        val hasSettings: Boolean,
        val readme: String,
        val error: String?,
        val directory: String
    )

    private data class Pick(val activity: WeakReference<Activity>, val callback: (String?) -> Unit)

    private class LoadedPlugin(
        val info: PluginStore.PluginInfo,
        val engine: PluginScriptEngine,
        val scriptApi: PluginScriptApi
    ) {
        val lock = Any()
        val methods = LinkedHashSet<String>()
        @Volatile var handleMsg = false
        @Volatile var openSettings = false
        @Volatile var clickSend = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val loaded = ConcurrentHashMap<String, LoadedPlugin>()
    private val errors = ConcurrentHashMap<String, String>()
    private val hooks = CopyOnWriteArrayList<XposedInterface.HookHandle>()
    private val recentMessages = ConcurrentHashMap<String, Long>()
    private val installed = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BlackEarStud-plugin-load").apply { isDaemon = true }
    }
    private val callbackExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BlackEarStud-plugin-callback").apply { isDaemon = true }
    }
    @Volatile private var pendingPick: Pick? = null
    @Volatile private var engineReady = false
    @Volatile private var engineError: String? = null
    @Volatile private var hookSummary = "未安装"
    @Volatile private var sendHookReady = false
    private val chatFooterInputField = HashMap<Class<*>, java.lang.reflect.Field?>()
    private val hookSequence = AtomicLong(0)
    private val hostVersionName: String
    private val hostVersionCode: Long
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> reloadAsync() }

    init {
        val packageInfo = runCatching { host.packageManager.getPackageInfo(host.packageName, 0) }.getOrNull()
        hostVersionName = packageInfo?.versionName.orEmpty()
        hostVersionCode = if (packageInfo == null) 0L else if (Build.VERSION.SDK_INT >= 28) {
            runCatching { packageInfo.longVersionCode }.getOrDefault(0L)
        } else runCatching { @Suppress("DEPRECATION") packageInfo.versionCode.toLong() }.getOrDefault(0L)
    }

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        engineReady = PluginNative.prepare(host, modulePath)
        engineError = PluginNative.error()
        if (!engineReady) report("plugin.engine_unavailable", IllegalStateException(engineError ?: "unknown"))
        runCatching { installPickerResultHooks() }.onFailure { report("plugin.picker_hook", it) }
        runCatching { installMessageHooks() }.onFailure { report("plugin.message_hook", it) }
        runCatching { installSendButtonHooks() }.onFailure { report("plugin.send_hook", it) }
        runCatching {
            PluginStore.prefs(host).registerOnSharedPreferenceChangeListener(prefsListener)
        }.onFailure { report("plugin.pref_listener", it) }
        reloadAsync()
    }

    fun masterEnabled(): Boolean = PluginStore.masterEnabled(host)

    fun setMaster(enabled: Boolean): Boolean {
        val ok = PluginStore.setMasterEnabled(host, enabled)
        if (ok) reloadAsync()
        return ok
    }

    fun setEnabled(id: String, enabled: Boolean): Boolean {
        val ok = PluginStore.setEnabled(host, id, enabled)
        if (ok) reloadAsync()
        return ok
    }

    fun entries(): List<Entry> = PluginStore.list(host).map { info ->
        val runtime = loaded[info.id]
        Entry(
            id = info.id,
            name = info.name,
            author = info.author,
            version = info.version,
            process = info.process,
            enabled = info.enabled,
            hasSettings = runtime?.openSettings == true,
            readme = info.readme,
            error = errors[info.id],
            directory = info.dir.absolutePath
        )
    }

    fun status(): String {
        val engine = when {
            engineReady -> "BeanShell-Rust 引擎已就绪"
            engineError != null -> "插件引擎不可用：$engineError"
            else -> "插件引擎正在准备"
        }
        val active = loaded.size
        val send = if (sendHookReady) "发送按钮已接入" else "发送按钮未接入"
        return "$engine · 已加载 $active 个插件 · $send · 消息监控：$hookSummary"
    }

    fun rootPath(): String = PluginStore.root(host).absolutePath

    fun readme(id: String): String = PluginStore.list(host).firstOrNull { it.id == id }?.readme.orEmpty()

    fun pickImport(activity: Activity, callback: (String?) -> Unit) {
        if (!engineReady) {
            callback("插件引擎不可用：${engineError ?: "未找到 BeanShell-Rust 库"}")
            return
        }
        val prior = pendingPick?.activity?.get()
        if (prior == null || prior.isFinishing || prior.isDestroyed) pendingPick = null
        if (pendingPick != null || activity.isFinishing || activity.isDestroyed) {
            callback("文件选择尚未结束")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/zip", "application/x-zip-compressed", "application/java-archive",
                "text/plain", "text/x-java-source", "application/octet-stream"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        pendingPick = Pick(WeakReference(activity), callback)
        try {
            activity.startActivityForResult(intent, REQUEST_IMPORT)
        } catch (error: Throwable) {
            pendingPick = null
            report("plugin.picker_open", error)
            callback("无法打开系统文件选择器")
        }
    }

    fun openSettings(id: String): Boolean {
        val plugin = loaded[id] ?: return false
        if (!plugin.openSettings) return false
        return runCatching {
            invoke(plugin, "openSettings")
            true
        }.onFailure {
            recordError(plugin.info, "openSettings 失败：${it.message ?: it.javaClass.simpleName}", it)
        }.getOrDefault(false)
    }

    fun reload() {
        reloadAsync()
    }

    fun delete(id: String): Boolean {
        unloadPlugin(id)
        val ok = PluginStore.delete(host, id)
        if (ok) {
            errors.remove(id)
            reloadAsync()
        }
        return ok
    }

    private fun reloadAsync() {
        runCatching { executor.execute { reloadOnExecutor() } }.onFailure { report("plugin.reload_queue", it) }
    }

    private fun reloadOnExecutor() {
        unloadAll()
        errors.clear()
        if (!PluginStore.masterEnabled(host)) return
        if (!engineReady) {
            engineError = PluginNative.error() ?: engineError
            return
        }
        val plugins = runCatching { PluginStore.list(host) }.getOrElse {
            report("plugin.scan", it); return
        }
        for (info in plugins) {
            if (!info.enabled) continue
            val scopes = info.process.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (scopes.isNotEmpty() && "main" !in scopes) {
                errors[info.id] = "process=${info.process} 暂不支持（当前仅支持 main 进程）"
                continue
            }
            loadPlugin(info)
        }
    }

    private fun loadPlugin(info: PluginStore.PluginInfo) {
        engineReady = PluginNative.prepare(host, modulePath)
        engineError = PluginNative.error()
        if (!engineReady) {
            errors[info.id] = "插件引擎不可用：${engineError ?: "未找到 libbsh_rs.so"}"
            return
        }
        val cacheDir = File(host.cacheDir, "blackearstud-plugins/${info.id}").apply { mkdirs() }
        var plugin: LoadedPlugin? = null
        val scriptApi = PluginScriptApi(
            context = host,
            hostContext = host,
            classLoader = host.classLoader,
            pluginId = info.id,
            pluginName = info.name,
            pluginDir = info.dir,
            cacheDir = cacheDir,
            hostVersionName = hostVersionName,
            hostVersionCode = hostVersionCode,
            xposed = api,
            info = info,
            report = report,
            requestReload = { reloadAsync() }
        )
        val engine = PluginScriptEngine(sourceRoot = { info.dir }, onCallbackError = { message, error ->
            recordError(info, "回调异常：$message", error)
        })
        scriptApi.engine = engine
        try {
            engine.addClassLoader(host.classLoader)
            engine.setVariable("context", host)
            engine.setVariable("hostContext", host)
            engine.setVariable("classLoader", host.classLoader)
            engine.setVariable("pluginName", info.name)
            engine.setVariable("pluginDir", info.dir.absolutePath)
            engine.setVariable("cacheDir", cacheDir.absolutePath)
            engine.setVariable("hostVerName", hostVersionName)
            engine.setVariable("hostVerCode", hostVersionCode)
            engine.setVariable("isMainProcess", true)
            engine.setVariable("isAppBrandProcess", false)
            engine.setVariable("__blackear_plugin_api", scriptApi)
            engine.eval(PRELUDE)
            engine.evalFile(info.mainFile.absolutePath)
            val current = LoadedPlugin(info, engine, scriptApi)
            plugin = current
            refreshCallbacks(current)
            if (current.methods.contains("onLoad")) {
                synchronized(current.lock) { current.engine.invoke("onLoad") }
            }
            refreshCallbacks(current)
            loaded[info.id] = current
            errors.remove(info.id)
            report("plugin.loaded.${info.id}", null)
        } catch (error: Throwable) {
            runCatching { scriptApi.unhookAll() }
            runCatching { engine.close() }
            loaded.remove(info.id)
            recordError(info, "加载失败：${error.message ?: error.javaClass.simpleName}", error)
        }
    }

    private fun refreshCallbacks(plugin: LoadedPlugin) {
        val methods = runCatching { plugin.engine.methods() }.getOrDefault(emptySet())
        synchronized(plugin.methods) {
            plugin.methods.clear()
            plugin.methods.addAll(methods)
            plugin.handleMsg = "onHandleMsg" in plugin.methods
            plugin.openSettings = "openSettings" in plugin.methods
            plugin.clickSend = "onClickSendBtn" in plugin.methods
        }
    }

    private fun invoke(plugin: LoadedPlugin, method: String, vararg args: Any?): Any? =
        synchronized(plugin.lock) { plugin.engine.invoke(method, *args) }

    private fun unloadPlugin(id: String) {
        val plugin = loaded.remove(id) ?: return
        if (plugin.methods.contains("onUnload")) {
            runCatching { invoke(plugin, "onUnload") }.onFailure {
                runCatching { PluginStore.appendLog(plugin.info, "onUnload 异常：${it.message}") }
            }
        }
        runCatching { plugin.scriptApi.unhookAll() }
        runCatching { plugin.engine.close() }
    }

    private fun unloadAll() {
        for (id in loaded.keys.toList()) unloadPlugin(id)
    }

    private fun recordError(info: PluginStore.PluginInfo, message: String, error: Throwable?) {
        errors[info.id] = message.take(300)
        runCatching { PluginStore.appendLog(info, message.take(2000)) }
        report("plugin.${info.id}.error", error)
    }

    private fun installPickerResultHooks() {
        for (name in listOf("com.tencent.mm.ui.MMActivity", "com.tencent.mm.ui.LauncherUI")) {
            runCatching {
                val target = host.classLoader.loadClass(name).getDeclaredMethod(
                    "onActivityResult", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java)
                val handle = api.hook(target).setId("blackearstud.plugin.picker.$name").intercept { chain ->
                    val result = chain.proceed()
                    try {
                        if (Looper.myLooper() == Looper.getMainLooper() &&
                            (chain.args.getOrNull(0) as? Int) == REQUEST_IMPORT) {
                            val pick = pendingPick
                            if (pick != null && pick.activity.get() === chain.thisObject) {
                                pendingPick = null
                                val data = chain.args.getOrNull(2) as? Intent
                                val uris = ArrayList<Uri>()
                                data?.clipData?.let { clip ->
                                    for (index in 0 until clip.itemCount) clip.getItemAt(index)?.uri?.let { uris += it }
                                }
                                if (uris.isEmpty()) data?.data?.let { uris += it }
                                if ((chain.args.getOrNull(1) as? Int) != Activity.RESULT_OK || uris.isEmpty()) {
                                    pick.callback("已取消导入")
                                } else {
                                    importUris(uris, pick.callback)
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        report("plugin.picker_result", error)
                    }
                    result
                }
                hooks += handle
            }.onFailure { report("plugin.picker_hook.$name", it) }
        }
    }

    private fun importUris(uris: List<Uri>, callback: (String?) -> Unit) {
        executor.execute {
            val imported = ArrayList<String>()
            val failures = ArrayList<String>()
            for (uri in uris) {
                runCatching { PluginStore.importUri(host, uri) }
                    .onSuccess { result -> result.onSuccess { imported += it }.onFailure { failures += it.message.orEmpty() } }
                    .onFailure { failures += it.message.orEmpty() }
            }
            main.post {
                val message = when {
                    imported.isNotEmpty() && failures.isEmpty() -> null
                    imported.isNotEmpty() -> "部分导入成功：${imported.joinToString("、")}；失败：${failures.joinToString("；")}"
                    failures.isNotEmpty() -> "导入失败：${failures.joinToString("；")}"
                    else -> "未导入插件"
                }
                runCatching { callback(message) }
                if (imported.isNotEmpty()) reloadAsync()
            }
        }
    }

    private fun installMessageHooks() {
        var count = 0
        val candidates = listOf(
            "com.tencent.wcdb.database.SQLiteDatabase",
            "com.tencent.wcdb.compat.SQLiteDatabase",
            "android.database.sqlite.SQLiteDatabase"
        )
        val hooked = HashSet<String>()
        for (className in candidates) {
            val type = runCatching { host.classLoader.loadClass(className) }.getOrNull() ?: continue
            val methods = runCatching { type.declaredMethods }.getOrDefault(emptyArray())
            for (method in methods) {
                if (method.name !in INSERT_NAMES) continue
                if (method.parameterTypes.firstOrNull() != String::class.java) continue
                if (method.parameterTypes.none { ContentValues::class.java.isAssignableFrom(it) }) continue
                val key = className + "#" + method.name + method.parameterTypes.joinToString(",") { it.name }
                if (!hooked.add(key)) continue
                runCatching {
                    val handle = api.hook(method).setId("blackearstud.plugin.message.${hookSequence.incrementAndGet()}").intercept { chain ->
                        val result = chain.proceed()
                        try {
                            val rowId = (result as? Number)?.toLong() ?: -1L
                            val table = chain.args.getOrNull(0) as? String
                            val values = chain.args.firstOrNull { it is ContentValues } as? ContentValues
                            if (rowId > 0L && table != null && isMessageTable(table) && values != null) dispatchMessage(values)
                        } catch (error: Throwable) {
                            report("plugin.message_dispatch", error)
                        }
                        result
                    }
                    hooks += handle
                    count++
                }.onFailure { report("plugin.message_hook.$key", it) }
            }
        }
        hookSummary = if (count > 0) "已安装 $count 个存储监听" else "未找到可用存储监听"
    }

    private fun installSendButtonHooks() {
        val candidates = listOf("com.tencent.mm.pluginsdk.ui.chat.r2", "com.tencent.mm.pluginsdk.ui.chat.z1")
        for (name in candidates) {
            val type = runCatching { host.classLoader.loadClass(name) }.getOrNull() ?: continue
            val footerField = runCatching {
                type.declaredFields.firstOrNull { it.type.name == "com.tencent.mm.pluginsdk.ui.chat.ChatFooter" }
            }.getOrNull() ?: continue
            val method = runCatching {
                type.declaredMethods.firstOrNull {
                    it.name == "onClick" && it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == View::class.java && it.returnType == Void.TYPE
                }
            }.getOrNull() ?: continue
            runCatching {
                footerField.isAccessible = true
                method.isAccessible = true
                val handle = api.hook(method).setId("blackearstud.plugin.sendclick.${hookSequence.incrementAndGet()}").intercept { chain ->
                    val footer = runCatching { footerField.get(chain.thisObject) }.getOrNull()
                    if (footer != null && loaded.values.any { it.clickSend }) {
                        val text = runCatching { readFooterText(footer) }.getOrDefault("")
                        if (dispatchSendCallbacks(text)) {
                            runCatching { clearFooterText(footer) }
                            return@intercept null
                        }
                    }
                    chain.proceed()
                }
                hooks += handle
                sendHookReady = true
            }.onFailure { report("plugin.send_hook.$name", it) }
        }
    }

    private fun dispatchSendCallbacks(text: String): Boolean {
        for (plugin in loaded.values) {
            if (!plugin.clickSend) continue
            val result = runCatching { invoke(plugin, "onClickSendBtn", text) }
                .onFailure { recordError(plugin.info, "onClickSendBtn 异常：${it.message ?: it.javaClass.simpleName}", it) }
                .getOrNull()
            val handled = when (result) {
                is Boolean -> result
                else -> result?.toString()?.toBoolean() ?: false
            }
            if (handled) return true
        }
        return false
    }

    private fun footerInputField(footer: Any): java.lang.reflect.Field? {
        val clazz = footer.javaClass
        synchronized(chatFooterInputField) {
            if (chatFooterInputField.containsKey(clazz)) return chatFooterInputField[clazz]
        }
        var best: java.lang.reflect.Field? = null
        var bestScore = 0
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (field in runCatching { current.declaredFields }.getOrDefault(emptyArray())) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                runCatching { field.isAccessible = true }
                val value = runCatching { field.get(footer) }.getOrNull() ?: continue
                val type = value.javaClass
                var score = 0
                if (type.methods.any { it.name == "getText" && it.parameterTypes.isEmpty() }) score += 3
                if (View::class.java.isAssignableFrom(type)) score += 1
                if (TextView::class.java.isAssignableFrom(type)) score += 2
                if (score > bestScore) { best = field; bestScore = score }
            }
            current = current.superclass
        }
        val resolved = if (bestScore >= 3) best else null
        synchronized(chatFooterInputField) { chatFooterInputField[clazz] = resolved }
        return resolved
    }

    private fun readFooterText(footer: Any): String {
        val input = footerInputField(footer)?.let { runCatching { it.get(footer) }.getOrNull() }
        if (input is TextView) return input.text?.toString().orEmpty()
        if (input != null) {
            val method = runCatching {
                input.javaClass.methods.firstOrNull { it.name == "getText" && it.parameterTypes.isEmpty() }
            }.getOrNull()
            if (method != null) {
                runCatching { method.isAccessible = true }
                return runCatching { method.invoke(input) }.getOrNull()?.toString().orEmpty()
            }
        }
        return ""
    }

    private fun clearFooterText(footer: Any) {
        val input = footerInputField(footer)?.let { runCatching { it.get(footer) }.getOrNull() }
        when (input) {
            is TextView -> input.text = ""
            null -> Unit
            else -> {
                val text = runCatching {
                    input.javaClass.methods.firstOrNull { it.name == "getText" && it.parameterTypes.isEmpty() }
                        ?.let { it.isAccessible = true; it.invoke(input) }
                }.getOrNull()
                if (text is Editable) text.clear()
                else runCatching {
                    input.javaClass.methods.firstOrNull { it.name == "setText" && it.parameterTypes.size == 1 }
                        ?.let { it.isAccessible = true; it.invoke(input, "") }
                }
            }
        }
    }

    private fun isMessageTable(table: String): Boolean {
        val lower = table.lowercase()
        return lower == "message" || lower.startsWith("message_") || lower.endsWith("_message")
    }

    private fun dispatchMessage(values: ContentValues) {
        val message = runCatching { PluginMessage.from(values) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val key = buildString {
            append(message.getTalker()).append('|')
            append(message.getMsgId()).append('|')
            append(message.getMsgSvrId()).append('|')
            append(message.getMsgType()).append('|')
            append(message.isSend()).append('|')
            append(message.getCreateTime()).append('|')
            append(message.getContent().take(256))
        }
        val previous = recentMessages.put(key, now)
        if (previous != null && now - previous < 1500L) return
        if (recentMessages.size > 1024) recentMessages.entries.removeIf { now - it.value > 60_000L }
        val targets = loaded.values.filter { it.handleMsg }
        if (targets.isEmpty()) return
        runCatching {
            callbackExecutor.execute {
                for (plugin in targets) {
                    if (loaded[plugin.info.id] !== plugin) continue
                    try {
                        invoke(plugin, "onHandleMsg", message)
                        refreshCallbacks(plugin)
                    } catch (error: Throwable) {
                        recordError(plugin.info, "onHandleMsg 异常：${error.message ?: error.javaClass.simpleName}", error)
                    }
                }
            }
        }.onFailure { report("plugin.message_queue", it) }
    }

    companion object {
        private const val REQUEST_IMPORT = 0x504C
        private val INSERT_NAMES = setOf("insert", "insertOrThrow", "insertWithOnConflict", "insertOrIgnore", "replace", "replaceOrThrow")
        private val PRELUDE = """
void log(Object msg) { __blackear_plugin_api.log(msg); }
void toast(String msg) { __blackear_plugin_api.toast(msg); }
String getString(String key, String defValue) { return __blackear_plugin_api.getString(key, defValue); }
void putString(String key, String value) { __blackear_plugin_api.putString(key, value); }
Set getStringSet(String key, Set defValue) { return __blackear_plugin_api.getStringSet(key, defValue); }
void putStringSet(String key, Set value) { __blackear_plugin_api.putStringSet(key, value); }
Class findClass(String name) { return __blackear_plugin_api.findClass(name); }
Method firstMethod(Object instance, String name) { return __blackear_plugin_api.firstMethod(instance, name); }
Method firstMethod(Object instance, String name, int count) { return __blackear_plugin_api.firstMethod(instance, name, count); }
Constructor firstConstructor(Object instance, int count) { return __blackear_plugin_api.firstConstructor(instance, count); }
Field firstField(Object instance, String name) { return __blackear_plugin_api.firstField(instance, name); }
Object invokeMethod(Object instance, String name) { return __blackear_plugin_api.invokeMethod(instance, name); }
Object invokeMethod(Object instance, String name, int count) { return __blackear_plugin_api.invokeMethod(instance, name, count); }
Object invokeMethod(Object instance, String name, Object[] params) { return __blackear_plugin_api.invokeMethod(instance, name, params); }
Object invokeMethod(Object instance, String name, int count, Object[] params) { return __blackear_plugin_api.invokeMethod(instance, name, count, params); }
Object createInstance(Object instance, int count, Object[] params) { return __blackear_plugin_api.createInstance(instance, count, params); }
Object createInstance(Object instance, int count) { return __blackear_plugin_api.createInstance(instance, count, new Object[0]); }
Object getField(Object instance, String name) { return __blackear_plugin_api.getField(instance, name); }
void setField(Object instance, String name, Object value) { __blackear_plugin_api.setField(instance, name, value); }
Object hookBefore(Member member, Consumer callback) { return __blackear_plugin_api.hookBefore(member, callback); }
Object hookAfter(Member member, Consumer callback) { return __blackear_plugin_api.hookAfter(member, callback); }
Object hookReplace(Member member, Function callback) { return __blackear_plugin_api.hookReplace(member, callback); }
void unhook(Object handle) { __blackear_plugin_api.unhook(handle); }
void reloadPlugin() { __blackear_plugin_api.reloadPlugin(); }
void loadJava(String path) { __blackear_plugin_api.loadJava(path); }
void eval(String code) { __blackear_plugin_api.eval(code); }
void useCallback(String callbackName, String methodName) { __blackear_plugin_api.useCallback(callbackName, methodName); }
void useOnLoad(String methodName) { __blackear_plugin_api.useCallback("onLoad", methodName); }
void useOnUnload(String methodName) { __blackear_plugin_api.useCallback("onUnload", methodName); }
void useOpenSettings(String methodName) { __blackear_plugin_api.useCallback("openSettings", methodName); }
void useOnHandleMsg(String methodName) { __blackear_plugin_api.useCallback("onHandleMsg", methodName); }
void useOnClickSendBtn(String methodName) { __blackear_plugin_api.useCallback("onClickSendBtn", methodName); }
""".trimIndent()
    }
}
