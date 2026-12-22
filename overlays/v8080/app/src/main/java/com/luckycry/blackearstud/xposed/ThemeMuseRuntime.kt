package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dalvik.system.DexClassLoader
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs the original themeMuse (com.thememuse 0.1.0) DEX bytecode, packaged
 * unchanged under assets/thememuse, in an isolated ClassLoader. The original
 * Entry/Boot wiring is reproduced without UiEntry (no WeChat settings-row
 * injection); its SettingsDialog is replaced by HostSettingsScreen's page.
 */
internal object ThemeMuseRuntime {
    private const val TAG = "BlackEarStud"
    private const val DEX_ASSET = "assets/thememuse/classes"
    private const val LIB_ENTRY = "lib/arm64-v8a/libdexkit.so"
    private const val KEY_VERBOSE = "verbose"
    private const val KEY_THEME_SPLASH = "theme_splash"
    private const val KEY_DEX_PROBE_VERSION = "dex_probe_version"
    private const val KEY_DEX_PROBE_ON_BOOT = "probe_dex_on_boot"
    private const val KEY_BEAUTY_FONT = "feat_beauty_font"
    private const val KEY_FONT = "font"
    private const val KEY_THEME_NAME = "theme_name"
    private const val KEY_THEME_INFO = "theme_info"
    private const val THEME_DIR = "imm_theme"
    private const val HISTORY_DIR = "thememuse_saved"
    private const val HISTORY_INDEX = "index.json"
    const val MAX_SAVED = 10

    private val started = AtomicBoolean(false)
    @Volatile private var dexLoader: ClassLoader? = null
    @Volatile private var apiRef: XposedInterface? = null
    @Volatile private var hostRef: Application? = null
    @Volatile private var moduleApk: String? = null
    @Volatile private var lastError: String? = null
    @Volatile private var initDone = false
    @Volatile private var mainProcess = false
    @Volatile private var historyLoaded = false
    @Volatile private var suppressHistorySync = false
    private val historyLock = Any()
    private val historyEntries = mutableListOf<HistoryEntry>()

    /** Called once per process from BlackEarStudModule.bootstrap (off the host main thread). */
    fun install(api: XposedInterface, host: Application, modulePath: String?) {
        if (!started.compareAndSet(false, true)) return
        try {
            val path = modulePath ?: throw IllegalStateException("module sourceDir unknown")
            val loader = createClassLoader(host, path)
            this.dexLoader = loader
            this.apiRef = api
            this.hostRef = host
            this.moduleApk = path
            val bridge = loadClass(loader, "com.immx.xp.XposedBridge")
            val bridgeInstance = bridge.getField("INSTANCE").get(null)
            bridge.getMethod("setApi", XposedInterface::class.java).invoke(bridgeInstance, api)
            val info = loadClass(loader, "com.immx.core.ModuleInfo")
            val infoInstance = info.getField("INSTANCE").get(null)
            info.getMethod("setModulePath", String::class.java).invoke(infoInstance, path)
            val prefs = store(loader, "com.immx.core.Prefs")
            prefs.javaClass.getMethod("init", android.content.Context::class.java).invoke(prefs, host)
            val hostContext = store(loader, "com.immx.core.HostContext")
            hostContext.javaClass.getMethod("set", android.content.Context::class.java).invoke(hostContext, host)
            val xlog = store(loader, "com.immx.core.XLog")
            val verbose = prefs.javaClass.getMethod("getBool", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(prefs, KEY_VERBOSE, false) as? Boolean ?: false
            xlog.javaClass.getMethod("setVerbose", Boolean::class.javaPrimitiveType).invoke(xlog, verbose)
            var hostVersionName = "?"
            var hostVersionCode = -1L
            try {
                val pi: PackageInfo = host.packageManager.getPackageInfo("com.tencent.mm", 0)
                hostVersionName = pi.versionName ?: "?"
                @Suppress("DEPRECATION")
                hostVersionCode = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            } catch (t: Throwable) {
                xlogWarn(xlog, "读取宿主版本失败: " + t.message)
            }
            info.getMethod("setHostVersionName", String::class.java).invoke(infoInstance, hostVersionName)
            info.getMethod("setHostVersionCode", Long::class.javaPrimitiveType).invoke(infoInstance, hostVersionCode)
            val proc = readProcessName()
            info.getMethod("setProcessName", String::class.java).invoke(infoInstance, proc)
            val isMain = !proc.contains(':')
            mainProcess = isMain
            if (isMain) runCatching { initHistory(host) }.onFailure { xlogWarn(xlog, "主题历史初始化失败: " + it.message) }
            xlogInfo(xlog, "boot host=com.tencent.mm v=$hostVersionName($hostVersionCode) proc=$proc pid=${Process.myPid()} module=$path verbose=$verbose")
            logLoaderProbe(host.classLoader, loader, xlog)
            val selfCheck = store(loader, "com.immx.core.SelfCheck")
            record(selfCheck, "module", "模块加载", "OK", "-", 0L, "proc=$proc")
            val paramType = loadClass(loader, "com.immx.xp.callbacks.XC_LoadPackage\$LoadPackageParam")
            val lpparam = paramType.getConstructor(
                String::class.java, ClassLoader::class.java, String::class.java,
                ApplicationInfo::class.java, Boolean::class.javaPrimitiveType
            ).newInstance("com.tencent.mm", host.classLoader, proc, host.applicationInfo, true)
            if (isMain) startWatchdog()
            val boot = Thread({
                val t0 = SystemClock.elapsedRealtime()
                try {
                    val manager = store(loader, "com.immx.core.FeatureManager")
                    manager.javaClass.getMethod("initAll", paramType).invoke(manager, lpparam)
                } catch (t: Throwable) {
                    xlogError(xlog, "initAll 异常", t)
                } finally {
                    initDone = true
                }
                xlogInfo(xlog, "boot 完成，耗时 " + (SystemClock.elapsedRealtime() - t0) + "ms（后台线程）")
            }, "themeMuse-Boot")
            boot.isDaemon = true
            boot.start()
            if (isMain) {
                // Original UiEntry.install(lpparam) is intentionally not called: the
                // themeMuse entry is exposed from BlackEarStud's Beauty > Theme page.
                val probedFor = prefs.javaClass.getMethod("getLong", String::class.java, Long::class.javaPrimitiveType)
                    .invoke(prefs, KEY_DEX_PROBE_VERSION, -1L) as Long
                val probeOnBoot = prefs.javaClass.getMethod("getBool", String::class.java, Boolean::class.javaPrimitiveType)
                    .invoke(prefs, KEY_DEX_PROBE_ON_BOOT, false) as Boolean
                val needProbe = probeOnBoot || (hostVersionCode > 0L && probedFor != hostVersionCode)
                if (needProbe) {
                    prepareNativeFallback(host, path, loader)
                    val probe = Thread({
                        try {
                            probeDexKit(loader, paramType, lpparam, hostVersionCode, prefs, xlog, selfCheck)
                        } catch (t: Throwable) {
                            xlogError(xlog, "DexKit 自检异常", t)
                        }
                    }, "themeMuse-DexProbe")
                    probe.isDaemon = true
                    probe.start()
                } else {
                    runCatching {
                        val dexHelper = store(loader, "com.immx.core.DexHelper")
                        dexHelper.javaClass.getMethod("markCached", Long::class.javaPrimitiveType).invoke(dexHelper, probedFor)
                        record(selfCheck, "dexkit", "DexKit 解析能力", "OK", "DexKit", 0L,
                            "缓存命中 v$probedFor（微信版本未变，本次跳过探针）")
                    }.onFailure { xlogWarn(xlog, "DexKit 缓存记录失败: " + it.message) }
                }
            }
            xlogInfo(xlog, "boot 主流程完成")
            if (isMain) runCatching { selfCheck.javaClass.getMethod("flush").invoke(selfCheck) }
        } catch (t: Throwable) {
            lastError = t.javaClass.name + ": " + t.message
            Log.e(TAG, "thememuse.install_failed", t)
        }
    }

    private fun createClassLoader(host: Application, modulePath: String): ClassLoader {
        val parent = ThemeMuseRuntime::class.java.classLoader ?: javaClass.classLoader ?: ClassLoader.getSystemClassLoader()
        val dexNames = (1..7).map { if (it == 1) DEX_ASSET + ".dex" else DEX_ASSET + it + ".dex" }
        val bytes = ZipFile(modulePath).use { apk ->
            dexNames.map { name ->
                val entry = requireNotNull(apk.getEntry(name)) { "缺少 $name" }
                apk.getInputStream(entry).use { it.readBytes() }
            }
        }
        if (Build.VERSION.SDK_INT >= 27) {
            val buffers = Array<ByteBuffer>(bytes.size) { ByteBuffer.wrap(bytes[it]) }
            @Suppress("NewApi")
            return dalvik.system.InMemoryDexClassLoader(buffers, parent)
        }
        val dir = File(host.codeCacheDir, "thememuse_dex").apply { mkdirs() }
        val paths = bytes.mapIndexed { index, data ->
            val file = File(dir, if (index == 0) "classes.dex" else "classes${index + 1}.dex")
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeBytes(data)
            if (!tmp.renameTo(file)) { file.writeBytes(data); tmp.delete() }
            file.absolutePath
        }
        @Suppress("DEPRECATION")
        return DexClassLoader(paths.joinToString(File.pathSeparator), dir.absolutePath, null, parent)
    }

    private fun loadClass(loader: ClassLoader, name: String): Class<*> =
        Class.forName(name, true, loader)

    private fun store(loader: ClassLoader, name: String): Any =
        loadClass(loader, name).getField("INSTANCE").get(null) ?: error("缺少 INSTANCE: " + name)

    private fun readProcessName(): String = try {
        File("/proc/self/cmdline").readText().trim('\u0000', '\n', ' ')
    } catch (t: Throwable) {
        "unknown"
    }

    private fun logLoaderProbe(hostLoader: ClassLoader, loader: ClassLoader, xlog: Any) {
        try {
            val a = runCatching { Class.forName("com.tencent.mm.storage.i9", false, hostLoader) }.getOrNull()
            val b = runCatching { Class.forName("com.tencent.mm.storage.i9", false, loader) }.getOrNull()
            xlogInfo(xlog, "loader probe: lpparam->${a?.classLoader?.javaClass?.simpleName}@${Integer.toHexString(System.identityHashCode(a?.classLoader))} ctx->${b?.classLoader?.javaClass?.simpleName}@${Integer.toHexString(System.identityHashCode(b?.classLoader))} identical=${a === b}")
        } catch (t: Throwable) {
            xlogWarn(xlog, "loader probe 失败: " + t.message)
        }
    }

    private fun startWatchdog() {
        val thread = Thread({
            try {
                Thread.sleep(15000L)
            } catch (_: InterruptedException) {
                return@Thread
            }
            if (initDone) return@Thread
            Log.w("ImmX", "boot 看门狗: initAll 超过 15s 未完成，dump 相关线程栈")
            for ((thread, stack) in Thread.getAllStackTraces()) {
                if (stack.any { it.className.startsWith("com.immx") }) {
                    Log.w("ImmX", "thread[${thread.name}] " + stack.take(14).joinToString(" <- ") {
                        it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber
                    })
                }
            }
        }, "themeMuse-BootWatch")
        thread.isDaemon = true
        thread.start()
    }

    private fun probeDexKit(loader: ClassLoader, paramType: Class<*>, lpparam: Any, hostVersionCode: Long,
                            prefs: Any, xlog: Any, selfCheck: Any) {
        val t1 = SystemClock.elapsedRealtime()
        var result = ""
        val dexHelper = store(loader, "com.immx.core.DexHelper")
        try {
            result = dexHelper.javaClass.getMethod("probe", paramType).invoke(dexHelper, lpparam) as? String ?: ""
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            result = "DexKit 失败: " + cause.javaClass.simpleName + ": " + cause.message
        }
        val ms = SystemClock.elapsedRealtime() - t1
        val ok = result.startsWith("DexKit OK")
        val detail = result.replace("\n", " | ")
        record(selfCheck, "dexkit", "DexKit 解析能力", if (ok) "OK" else "FAIL", "DexKit", ms, detail)
        xlogInfo(xlog, "DexKit 自检: $detail")
        if (ok) {
            runCatching {
                prefs.javaClass.getMethod("putLong", String::class.java, Long::class.javaPrimitiveType)
                    .invoke(prefs, KEY_DEX_PROBE_VERSION, hostVersionCode)
            }
        }
        runCatching { selfCheck.javaClass.getMethod("flush").invoke(selfCheck) }
    }

    /**
     * Primary native lookup stays the original DexHelper search under the module
     * APK's installed lib directory. If the installer did not extract libdexkit.so
     * (extractNativeLibs disabled), extract the APK entry to the host's private files
     * directory and mark DexHelper's loaded-native cache after System.load succeeds.
     */
    private fun prepareNativeFallback(host: Application, modulePath: String, loader: ClassLoader) {
        val apkDir = File(modulePath).parentFile ?: return
        val abis = if (Process.is64Bit()) listOf("arm64", "arm") else listOf("arm", "arm64")
        val candidates = LinkedHashSet<String>()
        for (abi in abis) {
            candidates.add(File(apkDir, "lib/$abi/libdexkit.so").absolutePath)
            candidates.add(File(apkDir, "lib/armeabi-v7a/libdexkit.so").absolutePath)
        }
        if (candidates.any { File(it).isFile }) return
        runCatching {
            val targetDir = File(host.filesDir, "thememuse_native").apply { mkdirs() }
            val target = File(targetDir, "libdexkit.so")
            ZipFile(modulePath).use { apk ->
                val entry = requireNotNull(apk.getEntry(LIB_ENTRY)) { "缺少 $LIB_ENTRY" }
                val data = apk.getInputStream(entry).use { it.readBytes() }
                if (!target.isFile || target.length() != data.size.toLong()) {
                    val tmp = File(targetDir, "libdexkit.so.tmp")
                    tmp.writeBytes(data)
                    if (!tmp.renameTo(target)) { target.writeBytes(data); tmp.delete() }
                }
            }
            target.setReadable(true, true)
            System.load(target.absolutePath)
            val helper = loadClass(loader, "com.immx.core.DexHelper")
            val loaded = helper.getDeclaredField("nativeLoaded").apply { isAccessible = true }
            val nativePath = helper.getDeclaredField("nativePath").apply { isAccessible = true }
            loaded.setBoolean(null, true)
            nativePath.set(null, target.absolutePath)
        }.onFailure { Log.w("ImmX", "DexKit 原生库回退加载失败: " + it.message) }
    }

    private fun record(selfCheck: Any, id: String, title: String, status: String, layer: String, ms: Long, detail: String) {
        selfCheck.javaClass.getMethod("record", String::class.java, String::class.java, String::class.java,
            String::class.java, Long::class.javaPrimitiveType, String::class.java)
            .invoke(selfCheck, id, title, status, layer, ms, detail)
    }

    private fun xlogInfo(xlog: Any, message: String) {
        runCatching { xlog.javaClass.getMethod("i", String::class.java).invoke(xlog, message) }
            .onFailure { Log.i("ImmX", message) }
    }

    private fun xlogWarn(xlog: Any, message: String) {
        runCatching { xlog.javaClass.getMethod("w", String::class.java).invoke(xlog, message) }
            .onFailure { Log.w("ImmX", message) }
    }

    private fun xlogError(xlog: Any, message: String, error: Throwable) {
        runCatching { xlog.javaClass.getMethod("e", String::class.java, Throwable::class.java).invoke(xlog, message, error) }
            .onFailure { Log.e("ImmX", message, error) }
    }

    // ---- UI bridge (same reads/writes as the original SettingsDialog) ----

    fun isReady(): Boolean = dexLoader != null

    fun themeStatus(): String {
        val loader = dexLoader ?: return "点击选择单个主题 zip"
        return runCatching {
            val store = store(loader, "com.immx.core.ThemeStore")
            val importing = store.javaClass.getMethod("getImporting").invoke(store) as? Boolean ?: false
            if (importing) return@runCatching "导入中…"
            val name = currentThemeName()
            val count = store.javaClass.getMethod("assetCount").invoke(store) as? Int ?: 0
            if (name.isNotEmpty() && count > 0) "当前：$name（$count 个资源）· 长按清除"
            else "点击选择单个主题 zip"
        }.getOrDefault("点击选择单个主题 zip")
    }

    fun isImporting(): Boolean {
        val loader = dexLoader ?: return false
        return runCatching {
            val store = store(loader, "com.immx.core.ThemeStore")
            store.javaClass.getMethod("getImporting").invoke(store) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun fontStatus(): String {
        val loader = dexLoader ?: return "点击选择 TTF / OTF"
        return runCatching {
            val store = store(loader, "com.immx.core.BeautyStore")
            val path = store.javaClass.getMethod("path", String::class.java).invoke(store, KEY_FONT) as? String
            if (path != null) "已设置 · 长按清除" else "点击选择 TTF / OTF"
        }.getOrDefault("点击选择 TTF / OTF")
    }

    fun pickTheme(activity: Activity): Boolean {
        val loader = dexLoader ?: return false
        return runCatching {
            val store = store(loader, "com.immx.core.ThemeStore")
            store.javaClass.getMethod("launch", Activity::class.java).invoke(store, activity) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun clearTheme(activity: Activity) {
        val loader = dexLoader ?: return
        runCatching {
            val store = store(loader, "com.immx.core.ThemeStore")
            store.javaClass.getMethod("clear", android.content.Context::class.java).invoke(store, activity)
        }.onFailure { Log.w(TAG, "thememuse.clear_theme_failed", it) }
    }

    fun pickFont(activity: Activity): Boolean {
        val loader = dexLoader ?: return false
        return runCatching {
            val store = store(loader, "com.immx.core.BeautyStore")
            store.javaClass.getMethod("launchFont", Activity::class.java).invoke(store, activity) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun clearFont() {
        val loader = dexLoader ?: return
        runCatching {
            val store = store(loader, "com.immx.core.BeautyStore")
            store.javaClass.getMethod("clear", String::class.java).invoke(store, KEY_FONT)
        }.onFailure { Log.w(TAG, "thememuse.clear_font_failed", it) }
    }

    fun splashEnabled(): Boolean {
        val loader = dexLoader ?: return true
        return runCatching {
            val prefs = store(loader, "com.immx.core.Prefs")
            prefs.javaClass.getMethod("getBool", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(prefs, KEY_THEME_SPLASH, true) as? Boolean ?: true
        }.getOrDefault(true)
    }

    fun setSplash(enabled: Boolean) {
        val loader = dexLoader ?: return
        runCatching {
            val prefs = store(loader, "com.immx.core.Prefs")
            prefs.javaClass.getMethod("putBool", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(prefs, KEY_THEME_SPLASH, enabled)
        }.onFailure { Log.w(TAG, "thememuse.set_splash_failed", it) }
    }

    fun fontEnabled(): Boolean {
        val loader = dexLoader ?: return false
        return runCatching {
            val font = store(loader, "com.immx.features.BeautyFont")
            font.javaClass.getMethod("isEnabled").invoke(font) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun setFontEnabled(enabled: Boolean) {
        val loader = dexLoader ?: return
        runCatching {
            val font = store(loader, "com.immx.features.BeautyFont")
            val key = font.javaClass.getMethod("getPrefKey").invoke(font) as? String ?: KEY_BEAUTY_FONT
            val prefs = store(loader, "com.immx.core.Prefs")
            prefs.javaClass.getMethod("putBool", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(prefs, key, enabled)
        }.onFailure { Log.w(TAG, "thememuse.set_font_enabled_failed", it) }
    }

    /** Original stores take Kotlin Function0<Unit>; the module's Kotlin 2.4 stdlib is the parent copy. */
    private class StoreListener(private val onChange: () -> Unit) : kotlin.jvm.functions.Function0<Unit> {
        override fun invoke() { onChange() }
    }

    private class ListenerToken(val themeListener: Any, val beautyListener: Any)

    private data class HistoryEntry(
        val id: String, val name: String, val prefName: String, val info: String,
        val savedAt: Long, val count: Int
    )

    private data class CurrentTheme(val rawName: String, val info: String, val displayName: String)

    data class SavedTheme(val id: String, val name: String, val active: Boolean)

    data class ThemePreviewAsset(val label: String, val fileName: String, val path: String)

    data class ThemePreview(val name: String, val resourceCount: Int, val assets: List<ThemePreviewAsset>)

    private val previewFiles = listOf(
        "首页背景" to "full_common_bg.png",
        "聊天背景" to "full_chat_bg.png",
        "气泡（左）" to "chat_bubble_left.9.png",
        "气泡（右）" to "chat_bubble_right.9.png",
        "顶栏背景" to "home_top_bg.png",
        "底栏背景" to "home_bottom_bg.png",
        "启动图" to "launch_big_bg.png",
        "主题图标" to "icon.png",
        "红包背景" to "LuckyMoney_bg.png",
        "红包按钮" to "LuckyMoney_RoundBtn.png",
        "底栏图标" to "home_bottom_first.png",
        "底栏选中图标" to "home_bottom_first_select.png"
    )

    /**
     * Registers the UI callback with both original stores. The theme store callback
     * also snapshots the newly imported theme into the bounded history list; the
     * returned token carries both Function0 objects for removal.
     */
    fun addListener(onChange: () -> Unit): Any? {
        val loader = dexLoader ?: return null
        return runCatching {
            val host = hostRef
            val themeListener: Any = StoreListener {
                onChange()
                if (!suppressHistorySync && host != null && mainProcess) {
                    val worker = Thread({
                        runCatching { syncCurrentTheme(host, force = true) }
                        runCatching { onChange() }
                    }, "BlackEarStud-themeMuse-history")
                    worker.isDaemon = true
                    worker.start()
                }
            }
            val beautyListener: Any = StoreListener { onChange() }
            val themeStore = store(loader, "com.immx.core.ThemeStore")
            val beautyStore = store(loader, "com.immx.core.BeautyStore")
            val themeAdd = themeStore.javaClass.methods.firstOrNull { it.name == "addListener" && it.parameterTypes.size == 1 }
                ?: error("addListener missing")
            val beautyAdd = beautyStore.javaClass.methods.firstOrNull { it.name == "addListener" && it.parameterTypes.size == 1 }
                ?: error("addListener missing")
            val token = ListenerToken(themeListener, beautyListener)
            try {
                themeAdd.invoke(themeStore, themeListener)
                beautyAdd.invoke(beautyStore, beautyListener)
            } catch (t: Throwable) {
                runCatching { removeOne(themeStore, "removeListener", themeListener) }
                runCatching { removeOne(beautyStore, "removeListener", beautyListener) }
                throw t
            }
            token
        }.onFailure { Log.w(TAG, "thememuse.add_listener_failed", it) }.getOrNull()
    }

    fun removeListener(token: Any?) {
        val listener = token as? ListenerToken ?: return
        val loader = dexLoader ?: return
        runCatching {
            removeOne(store(loader, "com.immx.core.ThemeStore"), "removeListener", listener.themeListener)
            removeOne(store(loader, "com.immx.core.BeautyStore"), "removeListener", listener.beautyListener)
        }.onFailure { Log.w(TAG, "thememuse.remove_listener_failed", it) }
    }

    // ---- Saved-theme history (themes imported/selected before) ----

    fun savedThemes(): List<SavedTheme> {
        if (!mainProcess) return emptyList()
        val host = hostRef ?: return emptyList()
        val loader = dexLoader ?: return emptyList()
        return runCatching {
            synchronized(historyLock) {
                if (!historyLoaded) loadHistoryLocked(host)
                val current = currentThemeValues(loader, host)
                val currentId = current?.let { themeId(it.rawName, it.info) }
                historyEntries.map { SavedTheme(it.id, it.name, it.id == currentId) }
            }
        }.getOrDefault(emptyList())
    }

    fun currentThemeName(): String {
        val host = hostRef ?: return ""
        val loader = dexLoader ?: return ""
        return runCatching { currentThemeValues(loader, host)?.displayName ?: "" }.getOrDefault("")
    }

    fun currentThemeKey(): String {
        val host = hostRef ?: return ""
        val loader = dexLoader ?: return ""
        return runCatching {
            currentThemeValues(loader, host)?.let { themeId(it.rawName, it.info) } ?: ""
        }.getOrDefault("")
    }

    fun previewCurrentTheme(): ThemePreview? {
        val host = hostRef ?: return null
        val loader = dexLoader ?: return null
        return runCatching {
            val current = currentThemeValues(loader, host) ?: return@runCatching null
            val dir = File(host.filesDir, THEME_DIR)
            val count = dir.listFiles()?.count { it.isFile } ?: 0
            if (count <= 0) return@runCatching null
            val assets = previewFiles.mapNotNull { (label, fileName) ->
                val file = File(dir, fileName)
                if (file.isFile) ThemePreviewAsset(label, fileName, file.absolutePath) else null
            }
            ThemePreview(current.displayName, count, assets)
        }.getOrNull()
    }

    private fun initHistory(host: Application) {
        synchronized(historyLock) { if (!historyLoaded) loadHistoryLocked(host) }
        runCatching { syncCurrentTheme(host, force = false) }.onFailure { Log.w(TAG, "thememuse.history_init_failed", it) }
    }

    private fun currentThemeValues(loader: ClassLoader, host: Application): CurrentTheme? {
        val prefs = store(loader, "com.immx.core.Prefs")
        val getString = prefs.javaClass.getMethod("getString", String::class.java, String::class.java)
        val name = (getString.invoke(prefs, KEY_THEME_NAME, "") as? String ?: "").trim()
        if (name.isEmpty()) return null
        val info = getString.invoke(prefs, KEY_THEME_INFO, "") as? String ?: ""
        val files = File(host.filesDir, THEME_DIR).listFiles()?.any { it.isFile } == true
        return if (files) CurrentTheme(name, info, displayThemeName(name, info)) else null
    }

    /**
     * ThemeClub zips in the wild often keep a generic info.json "name" (e.g. 森林集)
     * and store the real per-theme name in "themeId" (which matches the zip file name).
     * Prefer themeId for display/history while preserving the original Prefs theme_name
     * separately so restoring a saved theme keeps the original ThemeStore identity.
     */
    private fun displayThemeName(fallback: String, info: String): String {
        if (info.isNotBlank()) {
            val parsed = runCatching {
                val obj = JSONObject(info)
                val themeId = obj.optString("themeId", "").trim()
                if (themeId.isNotEmpty()) themeId else obj.optString("name", "").trim()
            }.getOrDefault("")
            if (parsed.isNotEmpty()) return parsed
        }
        return fallback.trim()
    }

    private fun themeId(name: String, info: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((name + "\n" + info).toByteArray(StandardCharsets.UTF_8))
        val hex = "0123456789abcdef"
        val out = StringBuilder()
        for (i in 0 until 8) {
            val byte = digest[i].toInt() and 0xff
            out.append(hex[byte ushr 4]).append(hex[byte and 0x0f])
        }
        return out.toString()
    }

    private fun loadHistoryLocked(host: Application) {
        historyEntries.clear()
        val dir = File(host.filesDir, HISTORY_DIR)
        val index = File(dir, HISTORY_INDEX)
        var changed = false
        if (index.isFile) {
            runCatching {
                val array = JSONArray(index.readText())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val storedName = obj.optString("name")
                    val info = obj.optString("info")
                    val prefName = obj.optString("prefName").ifEmpty { storedName }
                    val savedAt = obj.optLong("savedAt", 0L)
                    val count = obj.optInt("count", 0)
                    if (id.isEmpty() || storedName.isEmpty()) continue
                    val files = File(dir, id).listFiles()?.count { it.isFile } ?: 0
                    if (files <= 0) continue
                    val displayName = displayThemeName(prefName, info)
                    if (displayName != storedName || prefName != storedName || obj.optString("prefName") != prefName) changed = true
                    historyEntries.add(HistoryEntry(id, displayName, prefName, info, savedAt, files))
                }
            }
        }
        historyEntries.sortByDescending { it.savedAt }
        historyLoaded = true
        if (changed) runCatching { writeHistoryLocked(host) }
    }

    private fun writeHistoryLocked(host: Application) {
        val dir = File(host.filesDir, HISTORY_DIR).apply { mkdirs() }
        val array = JSONArray()
        for (entry in historyEntries) {
            array.put(JSONObject().apply {
                put("id", entry.id)
                put("name", entry.name)
                put("prefName", entry.prefName)
                put("info", entry.info)
                put("savedAt", entry.savedAt)
                put("count", entry.count)
            })
        }
        val text = array.toString()
        val index = File(dir, HISTORY_INDEX)
        val tmp = File(dir, HISTORY_INDEX + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(index)) {
            index.writeText(text)
            tmp.delete()
        }
    }

    private fun syncCurrentTheme(host: Application, force: Boolean) {
        if (!mainProcess) return
        val loader = dexLoader ?: return
        val themeStore = store(loader, "com.immx.core.ThemeStore")
        val importing = runCatching {
            themeStore.javaClass.getMethod("getImporting").invoke(themeStore) as? Boolean ?: false
        }.getOrDefault(false)
        if (importing) return
        val current = currentThemeValues(loader, host) ?: return
        val id = themeId(current.rawName, current.info)
        val source = File(host.filesDir, THEME_DIR)
        val sourceFiles = source.listFiles()?.filter { it.isFile } ?: return
        if (sourceFiles.isEmpty()) return
        synchronized(historyLock) {
            if (!historyLoaded) loadHistoryLocked(host)
            if (historyEntries.any { it.id == id } && !force) return
            val dir = File(host.filesDir, HISTORY_DIR).apply { mkdirs() }
            val target = File(dir, id)
            val tmp = File(dir, id + ".tmp")
            tmp.deleteRecursively()
            if (!tmp.mkdirs()) return
            try {
                for (file in sourceFiles) file.copyTo(File(tmp, file.name), overwrite = true)
            } catch (t: Throwable) {
                tmp.deleteRecursively()
                return
            }
            target.deleteRecursively()
            if (!tmp.renameTo(target)) {
                if (!target.mkdirs()) { tmp.deleteRecursively(); return }
                for (file in tmp.listFiles().orEmpty()) {
                    if (file.isFile) runCatching { file.copyTo(File(target, file.name), overwrite = true) }
                }
            }
            tmp.deleteRecursively()
            historyEntries.removeAll { it.id == id }
            historyEntries.add(0, HistoryEntry(
                id, current.displayName, current.rawName, current.info,
                System.currentTimeMillis(), sourceFiles.size
            ))
            while (historyEntries.size > MAX_SAVED) {
                val removed = historyEntries.removeAt(historyEntries.size - 1)
                File(dir, removed.id).deleteRecursively()
            }
            writeHistoryLocked(host)
        }
    }

    fun selectSavedTheme(id: String): Boolean {
        if (!mainProcess) return false
        val host = hostRef ?: return false
        val loader = dexLoader ?: return false
        synchronized(historyLock) {
            if (!historyLoaded) loadHistoryLocked(host)
            val entry = historyEntries.firstOrNull { it.id == id } ?: return false
            val source = File(File(host.filesDir, HISTORY_DIR), id)
            val sourceFiles = source.listFiles()?.filter { it.isFile } ?: return false
            if (sourceFiles.isEmpty()) return false
            val current = currentThemeValues(loader, host)
            if (current != null && themeId(current.rawName, current.info) == id) return true
            val destination = File(host.filesDir, THEME_DIR)
            val tmp = File(destination.parentFile ?: host.filesDir, "imm_theme_restore_" + System.nanoTime())
            tmp.deleteRecursively()
            if (!tmp.mkdirs()) return false
            try {
                for (file in sourceFiles) file.copyTo(File(tmp, file.name), overwrite = true)
            } catch (t: Throwable) {
                tmp.deleteRecursively()
                return false
            }
            destination.deleteRecursively()
            if (!tmp.renameTo(destination)) {
                if (!destination.mkdirs()) { tmp.deleteRecursively(); return false }
                for (file in tmp.listFiles().orEmpty()) {
                    if (file.isFile) runCatching { file.copyTo(File(destination, file.name), overwrite = true) }
                }
            }
            tmp.deleteRecursively()
            try {
                val prefs = store(loader, "com.immx.core.Prefs")
                val putString = prefs.javaClass.getMethod("putString", String::class.java, String::class.java)
                putString.invoke(prefs, KEY_THEME_NAME, entry.prefName)
                putString.invoke(prefs, KEY_THEME_INFO, entry.info)
            } catch (t: Throwable) {
                Log.w(TAG, "thememuse.select_prefs_failed", t)
                return false
            }
            resetThemeStoreCaches(loader)
            suppressHistorySync = true
            try {
                val themeStore = store(loader, "com.immx.core.ThemeStore")
                val notify = themeStore.javaClass.getDeclaredMethod("notifyChanged").apply { isAccessible = true }
                notify.invoke(themeStore)
            } catch (t: Throwable) {
                Log.w(TAG, "thememuse.select_notify_failed", t)
            } finally {
                suppressHistorySync = false
            }
            return true
        }
    }

    private fun resetThemeStoreCaches(loader: ClassLoader) {
        val themeStore = store(loader, "com.immx.core.ThemeStore")
        runCatching {
            themeStore.javaClass.getDeclaredField("infoCache").apply { isAccessible = true }.set(null, null)
        }
        runCatching {
            val cache = themeStore.javaClass.getDeclaredField("cache").apply { isAccessible = true }.get(null)
            val evict = cache.javaClass.getMethod("evictAll")
            evict.invoke(cache)
        }
    }

    private fun removeOne(store: Any, name: String, listener: Any) {
        val method = store.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == 1 } ?: return
        method.invoke(store, listener)
    }
}
