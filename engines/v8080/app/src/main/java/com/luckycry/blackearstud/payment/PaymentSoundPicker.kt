package com.luckycry.blackearstud.payment

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import android.provider.OpenableColumns

/** User-initiated SAF: persistent audio URI, or bounded owned media copy; never plays/sends content. */
internal class PaymentDocumentPicker80(
    private val api: XposedInterface,
    private val app: Application,
    loader: ClassLoader,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Pick(val owner: WeakReference<Activity>, val account: String, val request: Int,
                            val mode: Int, val callback: (String) -> Unit)
    private val self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply {
        check(Modifier.isStatic(modifiers) && returnType == String::class.java)
        isAccessible = true
    }
    private val receivers = listOf("com.tencent.mm.ui.MMActivity", "com.tencent.mm.ui.LauncherUI")
        .map { loader.loadClass(it) }
    private val handles = ArrayList<XposedInterface.HookHandle>()
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private val main = Handler(Looper.getMainLooper())
    private val io = ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,ArrayBlockingQueue(2),
        { task -> Thread(task,"BlackEarStud-reply-media-import").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private var pending: Pick? = null // Main-thread confined; pop before processing nested result hooks.
    private var nextRequest = FIRST_REQUEST // Never reuse a code in this process: late expired results stay stale.
    private var installed = false
    private var disposed = false
    private val expire = Runnable { pending = null }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityDestroyed(activity: Activity) {
            if (pending?.owner?.get() === activity) clearPending()
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
    }

    /** Exact official80 receiver ABI, same delivery mechanism as the existing theme document picker. */
    fun install() {
        check(Looper.myLooper() === Looper.getMainLooper())
        if (installed || disposed) return
        try {
            for (type in receivers) {
                val result = type.getDeclaredMethod("onActivityResult", Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType, Intent::class.java)
                check(result.returnType == Void.TYPE && !Modifier.isStatic(result.modifiers))
                handles += api.hook(result).setId("blackearstud.payment.sound_result.${type.simpleName}")
                    .intercept { chain ->
                        val original = chain.proceed() // Native outcome/exception exactly once.
                        if (Looper.myLooper() === Looper.getMainLooper()) {
                            try {
                                val pick = pending
                                if (pick != null && chain.args[0] == pick.request && pick.owner.get() === chain.thisObject) {
                                    clearPending()
                                    accept(pick, chain.args[1] as Int, chain.args[2] as? Intent)
                                }
                            } catch (error: Throwable) { failure("result", error) }
                        }
                        original
                    }
            }
            app.registerActivityLifecycleCallbacks(lifecycle)
            installed = true
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }; handles.clear()
            failure("install", error)
        }
    }

    fun pickSound(activity: Activity, onUri: (String) -> Unit) = launch(activity,0,onUri)

    fun pickMedia(activity: Activity, mode: Int, onPath: (String) -> Unit) {
        require(mode in setOf(3,4,5,7)) { "Unsupported media picker mode" }
        launch(activity,mode,onPath)
    }

    private fun launch(activity: Activity, mode: Int, callback: (String) -> Unit) {
        check(Looper.myLooper() === Looper.getMainLooper())
        if (!installed || disposed) { toast(activity, "音频选择服务未就绪"); return }
        if (!alive(activity) || activity.packageName != app.packageName || receivers.none { it.isInstance(activity) }) return
        val prior = pending?.owner?.get()
        if (prior == null || !alive(prior)) clearPending()
        if (pending != null) { toast(activity, "上一次音频选择尚未结束"); return }
        val account = account()
        if (account.isBlank()) { toast(activity, "当前账号不可用，未打开音频选择"); return }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = when (mode) { 3 -> "image/*"; 4 -> "audio/*"; 5 -> "video/mp4"; 7 -> "*/*"; else -> "audio/*" }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (mode == 0) addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        if (nextRequest > LAST_REQUEST) { toast(activity, "音频选择次数已达本进程上限，请重启微信后再试"); return }
        val request = nextRequest++
        pending = Pick(WeakReference(activity), account, request, mode, callback)
        main.postDelayed(expire, 600_000L)
        try { activity.startActivityForResult(intent, request) }
        catch (error: Throwable) {
            clearPending(); failure("launch", error); toast(activity, "无法打开系统音频选择器")
        }
    }

    private fun accept(pick: Pick, resultCode: Int, data: Intent?) {
        val owner = pick.owner.get() ?: return
        if (disposed || !alive(owner) || account() != pick.account || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        if (uri.scheme != "content" || uri.toString().length > 16_384 || uri.authority.isNullOrBlank()) {
            toast(owner, "请选择系统文件选择器中的音频文件"); return
        }
        val flags = data.flags
        if (pick.mode != 0) {
            if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0 ||
                owner.checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                toast(owner,"文件未授予读取权限，原回复不变"); return
            }
            importMedia(pick,uri)
            return
        }
        if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0 ||
            flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION == 0) {
            failure("persistable_grant_missing", null)
            toast(owner, "此来源未授予持久读取权限，原提示音未改变"); return
        }
        try {
            // The picker runs in WeChat, so both the grant and later read belong to the host UID.
            owner.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val persisted = owner.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            val readable = owner.checkUriPermission(uri, Process.myPid(), Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
            if (!persisted || !readable) {
                failure("grant_unconfirmed", null); toast(owner, "音频读取授权未确认，原提示音未改变"); return
            }
            if (!disposed && alive(owner) && account() == pick.account) pick.callback(uri.toString())
        } catch (error: Throwable) {
            failure("grant", error); toast(owner, "无法保存音频读取授权，原提示音未改变")
        }
    }

    private fun importMedia(pick: Pick, uri: Uri) {
        try { io.execute {
            val result = runCatching {
                check(!disposed && account() == pick.account) { "Selection expired" }
                val resolver = app.contentResolver
                val mime = resolver.getType(uri).orEmpty().lowercase(java.util.Locale.ROOT)
                if (pick.mode == 3) require(mime.startsWith("image/")) { "Not an image document" }
                var name = ""
                resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val size = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (size >= 0 && !cursor.isNull(size)) require(cursor.getLong(size) in 1..MAX_FILE_BYTES) { "Media size out of range" }
                        val display = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (display >= 0) name = cursor.getString(display).orEmpty().take(512)
                    }
                }
                val bytes = ByteArrayOutputStream().use { output ->
                    resolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(32*1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buffer,0,minOf(buffer.size.toLong(),MAX_FILE_BYTES+1-total).toInt())
                            if (n < 0) break
                            require(n > 0) { "Media stream made no progress" }
                            check(!disposed && !Thread.currentThread().isInterrupted && account() == pick.account) { "Selection expired" }
                            total += n
                            require(total <= MAX_FILE_BYTES) { "Media exceeds 25 MiB" }
                            output.write(buffer,0,n)
                        }
                        require(total > 0L) { "Empty media" }
                    } ?: error("No media stream")
                    output.toByteArray()
                }
                check(!disposed && account() == pick.account) { "Selection expired" }
                val materialized=if(pick.mode==4) {
                    if(PaymentAmrNb.durationMillis(bytes)!=null)bytes
                    else {
                        val conversionStart=android.os.SystemClock.elapsedRealtime()
                        fun conversionCurrent()= !disposed && account()==pick.account &&
                            android.os.SystemClock.elapsedRealtime()-conversionStart in 0L until 65_000L
                        val pcm=PaymentPcmWave.prepare(bytes,::conversionCurrent) ?: run {
                            val decoded=PaymentAudioDecode80.decode(bytes,::conversionCurrent)
                                ?:error("Audio format or system decoder unavailable")
                            PaymentPcmWave.preparePcm16(decoded.pcm16,decoded.sampleRate,decoded.channels,::conversionCurrent)
                        }
                        val encoded=PaymentAmrEncoder.encode(pcm.pcm8kMono16,::conversionCurrent)
                        check(PaymentAmrNb.durationMillis(encoded)==pcm.durationMillis) { "Converted voice framing/duration mismatch" }
                        encoded
                    }
                }else bytes
                check(!disposed && !Thread.currentThread().isInterrupted && account()==pick.account) { "Selection expired" }
                val hash = digest(materialized)
                val ext = if(pick.mode==4)"amr" else when (mime) {
                    "image/png" -> "png"; "image/jpeg" -> "jpg"; "image/webp" -> "webp"; "image/gif" -> "gif"
                    "audio/amr", "audio/AMR" -> "amr"; "video/mp4" -> "mp4"
                    else -> name.substringAfterLast('.',"").lowercase(java.util.Locale.ROOT)
                        .takeIf { it.matches(Regex("[a-z0-9]{1,12}")) } ?: "bin"
                }
                saveOwnedMedia(materialized,hash,ext)
            }
            main.post {
                val owner = pick.owner.get()
                if (owner == null || !alive(owner) || disposed || account() != pick.account) return@post
                result.onSuccess { pick.callback(it) }.onFailure {
                    failure("media_import",it); toast(owner,if(pick.mode == 4) "语音导入失败：需60秒内AMR-NB／PCM16 WAV，或Android9+系统可解码的MP3／AAC／M4A／OGG／FLAC；需系统AMR编码器，原回复未改变" else "导入失败：单文件最多25MiB，缓存最多128MiB；原回复未改变")
                }
            }
        } } catch (error: Throwable) {
            failure("media_queue",error); pick.owner.get()?.takeIf(::alive)?.let { toast(it,"媒体导入队列忙，请稍后再试") }
        }
    }

    /** Only closed hash-named files below the host-owned directory; never overwrites a prior file. */
    private fun saveOwnedMedia(bytes: ByteArray, hash: String, ext: String): String {
        val parent = app.filesDir.canonicalFile
        val root = File(parent,"blackearstud-reply-media")
        check(root.canonicalFile == root.absoluteFile && root.parentFile == parent)
        check((root.isDirectory || root.mkdir()) && root.isDirectory)
        val target = File(root,"$hash.$ext")
        check(target.canonicalFile == target.absoluteFile && target.parentFile == root)
        if (target.exists()) {
            check(target.isFile && target.length() == bytes.size.toLong() && target.length() <= MAX_FILE_BYTES)
            val existing = MessageDigest.getInstance("SHA-256")
            target.inputStream().use { input ->
                val buffer = ByteArray(32*1024); var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n; check(total <= MAX_FILE_BYTES)
                    existing.update(buffer,0,n)
                }
                check(total == bytes.size.toLong())
            }
            check(existing.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == hash) { "Owned media hash mismatch" }
            return target.absolutePath
        }
        var used = 0L
        val entries = root.listFiles() ?: error("Cache not readable")
        require(entries.size < 4096) { "Cache entry bound exceeded" }
        for (entry in entries) {
            check(entry.canonicalFile == entry.absoluteFile && entry.isFile && entry.name.matches(Regex("[a-f0-9]{64}\\.[a-z0-9]{1,12}")))
            used = Math.addExact(used,entry.length())
        }
        require(used <= MAX_CACHE_BYTES-bytes.size) { "Cache full" }
        check(target.createNewFile()) { "Destination changed" }
        try {
            check(target.canonicalFile == target.absoluteFile && target.parentFile == root)
            target.outputStream().use { it.write(bytes); it.flush() }
            check(target.length() == bytes.size.toLong())
        } catch (error: Throwable) {
            // Only this newly created and rechecked module-private file is eligible for cleanup.
            if (target.canonicalFile == target.absoluteFile && target.parentFile == root && target.isFile) target.delete()
            throw error
        }
        return target.absolutePath
    }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun account(): String = runCatching { self.invoke(null) as? String ?: "" }.getOrDefault("")
    private fun alive(activity: Activity) = !activity.isFinishing && !activity.isDestroyed
    private fun clearPending() { pending = null; main.removeCallbacks(expire) }
    private fun toast(activity: Activity, message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    fun dispose() {
        check(Looper.myLooper() === Looper.getMainLooper())
        if (disposed) return
        disposed = true; clearPending(); io.shutdownNow()
        if (installed) app.unregisterActivityLifecycleCallbacks(lifecycle)
        installed = false
        handles.asReversed().forEach { runCatching { it.unhook() } }; handles.clear()
    }
    private fun failure(stage: String, error: Throwable?) {
        if (warnings.add(stage)) runCatching {
            report("payment_sound_picker.$stage", error?.let { IllegalStateException(it.javaClass.simpleName) })
        }
    }
    companion object {
        private const val FIRST_REQUEST = 0x5B80; private const val LAST_REQUEST = 0x5FFF
        private const val MAX_FILE_BYTES = 25L*1024*1024
        private const val MAX_CACHE_BYTES = 128L*1024*1024
    }
}
