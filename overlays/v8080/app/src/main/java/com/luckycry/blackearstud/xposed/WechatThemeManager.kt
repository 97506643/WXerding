package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.luckycry.blackearstud.core.WechatThemeArchive
import com.luckycry.blackearstud.core.WechatThemeClubArchive
import io.github.libxposed.api.XposedInterface
import com.luckycry.blackearstud.config.WechatThemeOptions
import java.io.File
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** User-chosen SAF ZIP -> bounded private data -> explicit preview/apply. No external entry extraction. */
internal class WechatThemeManager(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit
) {
    data class Preview(val token: Long, val snapshot: WechatThemeSnapshot,
        val effects: List<String>, val unsupported: List<String>)
    data class SavedTheme(val id: String, val name: String)
    private data class Candidate(val preview: Preview, val hash: String)
    private data class Pick(val activity: WeakReference<Activity>, val callback: (Preview?, String?) -> Unit)
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { r -> Thread(r, "BlackEarStud-theme-import").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy())
        .apply { allowCoreThreadTimeOut(true) }
    private val serial = AtomicLong(System.currentTimeMillis())
    private val directory = File(host.filesDir, "blackearstud-wechat-theme-v1")
    @Volatile private var current: WechatThemeSnapshot? = null
    @Volatile private var candidate: Candidate? = null
    @Volatile private var ready = false
    @Volatile private var saved: List<SavedTheme> = emptyList()
    @Volatile private var activeHash: String? = null
    private var pending: Pick? = null // main-thread only, callback owner also uses weak session
    private var metadata: SharedPreferences? = null // worker only
    var onVisualsChanged: (() -> Unit)? = null // module runtime callbacks, never an Activity
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == WechatThemeOptions.KEY_ENABLED) post { onVisualsChanged?.invoke() }
    }
    private val resultOwners = mutableListOf<Class<*>>()
    // Constructed before the theme runtimes: backup results must not depend on their installation.
    init { installResultRoutes(host.classLoader) }

    fun snapshot(): WechatThemeSnapshot? = if (runCatching { prefs.getBoolean(WechatThemeOptions.KEY_ENABLED, false) }.getOrDefault(false)) current else null
    fun name(): String = current?.name ?: if (ready) "未导入" else "正在读取"
    fun savedThemes(): List<SavedTheme> = saved.toList()
    fun activeId(): String? = activeHash

    private fun installResultRoutes(loader: ClassLoader) {
        for (name in listOf("com.tencent.mm.ui.MMActivity", "com.tencent.mm.ui.LauncherUI")) try {
            val type = loader.loadClass(name)
            val target = type.getDeclaredMethod("onActivityResult", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java)
            check(target.returnType == Void.TYPE)
            api.hook(target).setId("blackearstud.wechat_theme.result.$name").intercept { chain ->
                val result = chain.proceed()
                try {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        com.luckycry.blackearstud.ui.HostSettingsScreen.onBackupActivityResult(
                            chain.thisObject as? Activity,
                            chain.args.getOrNull(0) as? Int ?: -1,
                            chain.args.getOrNull(1) as? Int ?: Activity.RESULT_CANCELED,
                            chain.args.getOrNull(2) as? Intent
                        )
                    }
                } catch (error: Throwable) { failure("backup_result", error) }
                try { if (Looper.myLooper() == Looper.getMainLooper() && chain.args.getOrNull(0) == REQUEST) {
                    val pick = pending
                    if (pick != null && pick.activity.get() === chain.thisObject) {
                        pending = null
                        val data = chain.args.getOrNull(2) as? Intent
                        val uris = ArrayList<Uri>()
                        data?.clipData?.let { clip ->
                            for (index in 0 until clip.itemCount) clip.getItemAt(index)?.uri?.let { uris += it }
                        }
                        if (uris.isEmpty()) data?.data?.let { uris += it }
                        if (chain.args.getOrNull(1) != Activity.RESULT_OK || uris.isEmpty()) pick.callback(null, null)
                        else if (uris.any { it.scheme != "content" }) pick.callback(null, "请选择系统文件选择器中的 ZIP")
                        else enqueue({ pick.callback(null, "导入队列忙，请稍后重试") }) {
                            var parsed: Preview? = null
                            var failed = 0
                            for (uri in uris) {
                                try {
                                    parsed = importStream { host.contentResolver.openInputStream(uri) ?: error("Missing stream") }
                                } catch (error: Throwable) { failure("import", error); failed++ }
                            }
                            post {
                                val owner = pick.activity.get()
                                if (owner != null && !owner.isFinishing && !owner.isDestroyed) {
                                    if (parsed != null) pick.callback(parsed, null)
                                    else pick.callback(null, if (failed > 1) "导入失败：所选 ${uris.size} 个 ZIP 均无法读取；原主题保持不变" else "导入失败：请检查 ZIP 格式、素材或主题库；原主题保持不变")
                                }
                            }
                        }
                    }
                } } catch (error: Throwable) { failure("result", error) }
                result
            }
            resultOwners += type
            runCatching { report("wechat_theme.result_install.$name.ok", null) }
        } catch (error: Throwable) { failure("result_install.$name", error) }
        com.luckycry.blackearstud.ui.HostSettingsScreen.configureBackupResults(resultOwners.toList())
    }

    @Suppress("UNUSED_PARAMETER")
    fun install(loader: ClassLoader) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        host.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) { post { onVisualsChanged?.invoke() } }
            override fun onLowMemory() = Unit
        })
        enqueue({}) {
            try {
                ensureDirectory()
                metadata = host.getSharedPreferences("blackearstud.wechat_theme.metadata.v1", 0)
                val hash = metadata?.getString("active", null)?.takeIf(::validId)
                activeHash = hash // Confirmed startup pointer; never re-read optimistic failed commits.
                loadLibrary()
                if (hash != null) {
                    val file = themeFile(hash)
                    if (file.isFile && digest(file) == hash) current = decodeTheme(file, serial.incrementAndGet()).snapshot
                }
            } catch (error: Throwable) { failure("load", error) }
            finally { ready = true; post { onVisualsChanged?.invoke() } }
        }
    }

    fun pick(activity: Activity, callback: (Preview?, String?) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (!ready) { callback(null, "主题服务正在读取，请稍后重试"); return }
        if (resultOwners.none { it.isInstance(activity) }) {
            callback(null, "系统文件选择回调未就绪，当前页面暂不可用；请重启微信后重试")
            return
        }
        val priorOwner = pending?.activity?.get()
        if (priorOwner == null || priorOwner.isFinishing || priorOwner.isDestroyed) pending = null
        if (pending != null || activity.isFinishing || activity.isDestroyed) { callback(null, "文件选择尚未结束"); return }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        pending = Pick(WeakReference(activity), callback)
        try { activity.startActivityForResult(intent, REQUEST) }
        catch (error: Throwable) { pending = null; failure("picker", error); callback(null, "无法打开系统文件选择器") }
    }

    fun apply(preview: Preview, callback: (Boolean) -> Unit) {
        enqueue({ callback(false) }) {
            val selected = candidate
            val success = try {
                if (selected == null || selected.preview.token != preview.token) false else {
                    val file = themeFile(selected.hash)
                    check(file.isFile && digest(file) == selected.hash)
                    val raw = metadata ?: error("Metadata unavailable")
                    // Publish only after confirmed pointer commit. Failed raw in-memory values are never read back.
                    if (!raw.edit().putString("active", selected.hash).commit()) false else {
                        current = selected.preview.snapshot; activeHash = selected.hash; candidate = null; true
                    }
                }
            } catch (error: Throwable) { failure("apply", error); false }
            post { if (success) onVisualsChanged?.invoke(); callback(success) }
        }
    }

    fun discard(preview: Preview) { if (candidate?.preview?.token == preview.token) candidate = null }

    /** Selecting decodes only this archive; it does not switch/enable the current theme. */
    fun select(id: String, callback: (Preview?, String?) -> Unit) {
        enqueue({ callback(null, "主题队列忙，请稍后重试") }) {
            try {
                check(ready && saved.any { it.id == id })
                val file = themeFile(id)
                check(file.isFile && digest(file) == id)
                val decoded = decodeTheme(file, serial.incrementAndGet())
                val preview = Preview(decoded.snapshot.revision, decoded.snapshot, decoded.effects, decoded.unsupported)
                candidate = Candidate(preview, id)
                post { callback(preview, null) }
            } catch (error: Throwable) {
                failure("select", error)
                post { callback(null, "主题无法读取，原主题保持不变；可移除失效副本后重新导入") }
            }
        }
    }

    /** Explicit UI confirmation only; never deletes the original SAF document. */
    fun remove(id: String, callback: (Boolean, String?) -> Unit) {
        enqueue({ callback(false, "主题队列忙，请稍后重试") }) {
            var message: String? = null
            val success = try {
                check(ready && validId(id) && saved.any { it.id == id })
                if (id == activeHash) {
                    message = "当前主题不能移除，请先应用其它主题"
                    false
                } else {
                    val file = themeFile(id)
                    // Verify the resolved private hash-named child before deleting it.
                    check(!file.exists() || (file.isFile && file.delete()))
                    if (candidate?.hash == id) candidate = null
                    saved = saved.filterNot { it.id == id }
                    true
                }
            } catch (error: Throwable) { failure("remove", error); false }
            post { callback(success, if (success) null else message ?: "移除失败，主题列表保持不变") }
        }
    }

    private fun validId(id: String) = id.matches(Regex("[a-f0-9]{64}"))
    private fun ensureDirectory() {
        check(directory.isDirectory || directory.mkdirs())
        check(directory.canonicalFile == File(host.filesDir.canonicalFile, "blackearstud-wechat-theme-v1"))
    }
    private fun decodeTheme(file: File, revision: Long): WechatThemePackage.Decoded =
        if (WechatThemeClubArchive.isClub(file)) WechatThemeClubPackage.decode(file, revision)
        else WechatThemePackage.decode(file, revision)
    private fun themeFile(id: String): File {
        require(validId(id))
        ensureDirectory()
        val file = File(directory, "$id.zip")
        check(file.canonicalFile.parentFile == directory.canonicalFile && file.canonicalFile.name == "$id.zip")
        return file
    }
    private fun loadLibrary() {
        // Existing private copies from older versions become selectable, including
        // imports whose preview was cancelled. Decode only the active theme's bitmaps.
        val files = directory.listFiles()?.filter { validId(it.name.removeSuffix(".zip")) && it.name.endsWith(".zip") }
            ?.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })?.take(MAX_SAVED) ?: emptyList()
        saved = files.map { file ->
            val id = file.name.removeSuffix(".zip")
            val name = try {
                val owned = themeFile(id)
                check(owned.isFile && digest(owned) == id)
                if (WechatThemeClubArchive.isClub(owned)) WechatThemeClubArchive.readInfo(owned).name
                else WechatThemeArchive.read(owned).name
            } catch (_: Throwable) { "无法读取的主题 · ${id.take(8)}" }
            SavedTheme(id, name)
        }
    }

    private fun importStream(open: () -> java.io.InputStream): Preview {
        ensureDirectory()
        // Only these generated names are written. ZIP entry names never become filesystem paths.
        val temporary = File(directory, "${UUID.randomUUID()}.pending")
        try {
            open().use { input -> temporary.outputStream().use { output ->
                val bytes = ByteArray(8192); var total = 0L
                while (true) {
                    val count = input.read(bytes); if (count < 0) break
                    total += count; require(total <= WechatThemeClubArchive.MAX_ARCHIVE_BYTES) { "Archive too large" }
                    output.write(bytes, 0, count)
                }
            } }
            val decoded = decodeTheme(temporary, serial.incrementAndGet())
            val hash = digest(temporary)
            val destination = themeFile(hash)
            // A bounded private cache; never touch the user's original selected file.
            val existing = directory.listFiles()?.filter { it.name.matches(Regex("[a-f0-9]{64}\\.zip")) } ?: emptyList()
            var evicted: String? = null
            val duplicate = destination.exists()
            if (duplicate) check(destination.isFile && digest(destination) == hash)
            else {
                // FIFO is first successful import, not last selection/use. Preserve
                // active archive so cancelling this preview cannot break restart.
                check(existing.size <= MAX_SAVED)
                val oldest = if (existing.size == MAX_SAVED) existing
                    .filter { it.name.removeSuffix(".zip") != activeHash }
                    .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name }).firstOrNull()
                    ?: error("No inactive theme to replace") else null
                val victim = oldest?.let { themeFile(it.name.removeSuffix(".zip")) }
                if (victim != null) check(victim.isFile)
                check(temporary.renameTo(destination))
                try {
                    val latest = existing.maxOfOrNull { it.lastModified() } ?: 0L
                    check(latest < Long.MAX_VALUE)
                    check(destination.setLastModified(maxOf(System.currentTimeMillis(), latest + 1)))
                    if (victim != null) {
                        // Re-resolve and verify the private child immediately before deletion.
                        check(themeFile(victim.name.removeSuffix(".zip")).canonicalFile == victim.canonicalFile)
                        check(victim.delete())
                        evicted = victim.name.removeSuffix(".zip")
                    }
                } catch (error: Throwable) {
                    // The old library is not published/removed on failed replacement.
                    // Only roll back our just-created, canonical hash-named copy.
                    val rollback = themeFile(hash)
                    check(rollback.canonicalFile == destination.canonicalFile)
                    rollback.delete()
                    throw error
                }
            }
            val preview = Preview(decoded.snapshot.revision, decoded.snapshot, decoded.effects, decoded.unsupported)
            candidate = Candidate(preview, hash)
            val entry = SavedTheme(hash, decoded.snapshot.name)
            saved = if (duplicate && saved.any { it.id == hash }) saved.map { if (it.id == hash) entry else it }
                else saved.filterNot { it.id == evicted || it.id == hash } + entry
            return preview
        } finally {
            // Verify ownership before deleting our generated temporary path; never remove a chosen document.
            if (temporary.parentFile?.canonicalFile == directory.canonicalFile && temporary.name.endsWith(".pending")) temporary.delete()
        }
    }

    private fun digest(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val bytes = ByteArray(8192); while (true) { val n = input.read(bytes); if (n < 0) break; digest.update(bytes,0,n) } }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun enqueue(rejected: () -> Unit, action: () -> Unit) {
        try { worker.execute { try { action() } catch (error: Throwable) { failure("worker", error); post(rejected) } } }
        catch (error: RuntimeException) { failure("queue", error); post(rejected) }
    }
    private fun post(action: () -> Unit) { try { main.post { runCatching(action).onFailure { failure("callback", it) } } } catch (error: Throwable) { failure("post", error) } }
    private fun failure(stage: String, error: Throwable) { runCatching { report("wechat_theme.$stage", IllegalStateException(error.javaClass.name)) } }
    companion object { private const val REQUEST = 0x5B7A; const val MAX_SAVED = 10 }
}
