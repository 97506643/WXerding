package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.Date
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Official 8.0.80/3220: f2.l5(long,SnsInfo) checks c5(id), then A5(update) or y5(insert).
 * Observe successful new cache inserts AND the verified new-object SNS sync/red-dot
 * runnable z2.run, which receives author/ID/time before the timeline body is stored.
 * Never fetch, poll, scan or publish Moments. No callback means no notification:
 * this is not an autonomous server subscription or a promise of real-time delivery.
 * Start/re-enable/account change sets a fresh time gate; old feed is not backfilled.
 */
internal class MomentsPostNotifyRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        { task -> Thread(task, "BlackEarStud-moments-notify").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val lock = Any()
    private val active = Collections.newSetFromMap(IdentityHashMap<Activity, Boolean>())
    private var enabledAt = System.currentTimeMillis()
    private var account = ""
    private var generation = 0L
    private var wasEnabled = enabled()
    private var currentAccount: () -> String = { "" }
    private var disk: SharedPreferences? = null // worker thread only
    private val seen = LinkedHashMap<String, Long>() // worker thread only
    private val burst = ArrayDeque<Long>() // worker thread only
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY || key.startsWith("moments_notify_")) synchronized(lock) {
            val next = enabled()
            if (next != wasEnabled) { wasEnabled = next; enabledAt = System.currentTimeMillis() }
            generation++ // Selection/templates changing must invalidate queued effects too.
        }
    }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) { synchronized(active) { active.add(activity) } }
        override fun onActivityPaused(activity: Activity) { synchronized(active) { active.remove(activity) } }
        override fun onActivityDestroyed(activity: Activity) { synchronized(active) { active.remove(activity) } }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val info = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
            val base = loader.loadClass("lm.ua")
            check(base.isAssignableFrom(info))
            val owner = loader.loadClass("com.tencent.mm.plugin.sns.storage.f2")
            val store = owner.getDeclaredMethod("l5", Long::class.javaPrimitiveType, info).apply {
                check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)); isAccessible = true
            }
            val exists = owner.getDeclaredMethod("c5", Long::class.javaPrimitiveType).apply {
                check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)); isAccessible = true
            }
            val self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply {
                check(returnType == String::class.java && Modifier.isStatic(modifiers)); isAccessible = true
            }
            currentAccount = { runCatching { self.invoke(null) as? String ?: "" }.getOrDefault("") }
            val snsId = base.getDeclaredField("field_snsId").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
            val postType = base.getDeclaredField("field_type").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
            val user = info.getDeclaredMethod("getUserName").apply { check(returnType == String::class.java) }
            val created = info.getDeclaredMethod("getCreateTime").apply { check(returnType == Int::class.javaPrimitiveType) }
            val isAd = info.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
            val timelineClass = loader.loadClass("com.tencent.mm.protocal.protobuf.TimeLineObject")
            val timeline = info.getDeclaredMethod("getTimeLine").apply { check(returnType == timelineClass) }
            val author = timelineClass.getDeclaredField("UserName").apply { check(type == String::class.java) }
            val time = timelineClass.getDeclaredField("CreateTime").apply { check(type == Int::class.javaPrimitiveType) }
            val id = timelineClass.getDeclaredField("Id").apply { check(type == String::class.java) }
            val desc = timelineClass.getDeclaredField("ContentDesc").apply { check(type == String::class.java) }
            val content = timelineClass.getDeclaredField("ContentObj").apply { check(type.name == "gd5.na0") }
            handles += api.hook(store).setId("blackearstud.moments.post_notify.new_store").intercept { chain ->
                RuntimeDiagnostics.hit("sns_notify.cache_entered")
                // Existence lookup is a narrow read on this same storage, never an all-feed scan.
                val fresh = if (enabled()) runCatching {
                    val original = chain.args.getOrNull(0) as? Long
                    original != null && original != 0L && exists.invoke(chain.thisObject, original) == false
                }.getOrElse { failure("existence_unknown", it); false } else false
                val result = chain.proceed() // original exception identity and single invocation are preserved
                if (result != true || !fresh || !enabled()) {
                    RuntimeDiagnostics.hit("sns_notify.cache_skipped")
                    return@intercept result
                }
                RuntimeDiagnostics.hit("sns_notify.cache_new")
                try {
                    val row = chain.args.getOrNull(1)?.takeIf(info::isInstance) ?: return@intercept result
                    if (isAd.invoke(row) == true) return@intercept result
                    val current = self.invoke(null) as? String ?: return@intercept result
                    val publisher = user.invoke(row) as? String ?: return@intercept result
                    val rowId = snsId.getLong(row)
                    val seconds = (created.invoke(row) as Int).toLong() and 0xffffffffL
                    if (!MomentsPostNoticeRules.id(current) || !MomentsPostNoticeRules.id(publisher) || publisher == current ||
                        rowId == 0L || chain.args.getOrNull(0) != rowId) return@intercept result
                    val state = synchronized(lock) {
                        val next = enabled()
                        if (next != wasEnabled || account != current) {
                            wasEnabled = next; account = current; enabledAt = System.currentTimeMillis(); generation++
                        }
                        generation to enabledAt
                    }
                    if (!MomentsPostNoticeRules.recent(seconds, state.second, System.currentTimeMillis())) {
                        RuntimeDiagnostics.hit("sns_notify.old"); return@intercept result
                    }
                    val options = options() ?: return@intercept result
                    if (publisher !in options.users || (!options.system && !options.toast)) {
                        RuntimeDiagnostics.hit("sns_notify.unselected"); return@intercept result
                    }
                    RuntimeDiagnostics.hit("sns_notify.selected")
                    val line = timeline.invoke(row) ?: return@intercept result
                    if (content.get(line) == null || author.get(line) != publisher ||
                        ((time.getInt(line).toLong() and 0xffffffffL) != seconds) ||
                        runCatching { java.lang.Long.parseUnsignedLong(id.get(line) as? String ?: "") }.getOrNull() != rowId) return@intercept result
                    val nativeType = postType.getInt(row)
                    if (nativeType !in 1..1024) return@intercept result
                    val post = MomentsPostNoticeRules.Post(rowId, publisher, seconds, nativeType,
                        (desc.get(line) as? String).orEmpty().take(1024))
                    submit {
                        if (!validGeneration(state.first, current)) return@submit
                        process(post, current, state.first, options)
                    }
                } catch (error: Throwable) { failure("snapshot_failed", error) }
                result
            }
            // NetSceneSnsSync.processSnsObject (b3.run) skips already-cached IDs,
            // then posts z2(f3,SnsObject,n3).run. This runnable updates red-dot
            // user/id/time cache, but never calls f2.l5 to store a timeline body.
            // Observe it directly instead of waiting for the user to open Moments.
            // Keep this stage independent: missing/changed sync ABI leaves the
            // original cache observer available rather than blocking notifications.
            runCatching {
                val proto = loader.loadClass("com.tencent.mm.protocal.protobuf.SnsObject")
                val syncClass = loader.loadClass("com.tencent.mm.plugin.sns.model.z2")
                check(Runnable::class.java.isAssignableFrom(syncClass))
                val syncObject = syncClass.getDeclaredField("d").apply { check(type == proto); isAccessible = true }
                val syncId = proto.getDeclaredField("Id").apply { check(type == Long::class.javaPrimitiveType) }
                val syncAuthor = proto.getDeclaredField("Username").apply { check(type == String::class.java) }
                val syncTime = proto.getDeclaredField("CreateTime").apply { check(type == Int::class.javaPrimitiveType) }
                val deleted = proto.getDeclaredField("DeleteFlag").apply { check(type == Int::class.javaPrimitiveType) }
                val unchanged = proto.getDeclaredField("NoChange").apply { check(type == Int::class.javaPrimitiveType) }
                val commercial = proto.getDeclaredField("WeiShangFeedType").apply { check(type == Int::class.javaPrimitiveType) }
                val run = syncClass.getDeclaredMethod("run").apply {
                    check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)); isAccessible = true
                }
                handles += api.hook(run).setId("blackearstud.moments.post_notify.new_sync").intercept { chain ->
                    RuntimeDiagnostics.hit("sns_notify.sync_entered")
                    val captured = if (enabled()) currentAccount() else null
                    // Copy the small primitive snapshot before native code can mutate
                    // or release this runnable/proto. Never retain the host object.
                    val snapshot = if (captured.isNullOrEmpty()) null else try {
                        val value = chain.thisObject?.takeIf { it.javaClass == syncClass }?.let(syncObject::get)
                        val publisher = value?.let { syncAuthor.get(it) as? String }
                        val postId = value?.let(syncId::getLong) ?: 0L
                        val seconds = value?.let { syncTime.getInt(it).toLong() and 0xffffffffL } ?: 0L
                        if (value == null || publisher == null || !MomentsPostNoticeRules.id(captured) ||
                            !MomentsPostNoticeRules.id(publisher) || publisher == captured || postId == 0L ||
                            deleted.getInt(value) != 0 || unchanged.getInt(value) != 0 || commercial.getInt(value) != 0) {
                            RuntimeDiagnostics.hit("sns_notify.sync_invalid"); null
                        } else MomentsPostNoticeRules.Post(postId, publisher, seconds, 0, "正文待同步")
                    } catch (error: Throwable) { failure("sync_snapshot_failed", error); null }
                    val result = chain.proceed() // native exceptions are not caught/replayed
                    if (captured.isNullOrEmpty() || snapshot == null || !enabled()) return@intercept result
                    try {
                        if (currentAccount() != captured) return@intercept result
                        val publisher = snapshot.author
                        val seconds = snapshot.seconds
                        val state = synchronized(lock) {
                            val next = enabled()
                            if (next != wasEnabled || account != captured) {
                                wasEnabled = next; account = captured; enabledAt = System.currentTimeMillis(); generation++
                            }
                            generation to enabledAt
                        }
                        if (!MomentsPostNoticeRules.recent(seconds, state.second, System.currentTimeMillis())) {
                            RuntimeDiagnostics.hit("sns_notify.old"); return@intercept result
                        }
                        val options = options() ?: return@intercept result
                        if (publisher !in options.users || (!options.system && !options.toast)) {
                            RuntimeDiagnostics.hit("sns_notify.unselected"); return@intercept result
                        }
                        RuntimeDiagnostics.hit("sns_notify.selected")
                        // The sync metadata proves the post identity, NOT its body
                        // or media type. Do not parse/fetch/claim text we have not seen.
                        submit {
                            if (validGeneration(state.first, captured)) process(snapshot, captured, state.first, options)
                        }
                    } catch (error: Throwable) { failure("sync_snapshot_failed", error) }
                    result
                }
                safeReport("moments_notify.installed.native_sync_metadata")
            }.onFailure { failure("sync_install_failed", it) }
            host.registerActivityLifecycleCallbacks(lifecycle)
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            // Establish account/start gate at installation, not at the first new friend post.
            synchronized(lock) { account = runCatching { self.invoke(null) as? String ?: "" }.getOrDefault("") }
            safeReport("moments_notify.installed.new_local_cache_only")
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            runCatching { host.unregisterActivityLifecycleCallbacks(lifecycle) }
            runCatching { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
            installed.set(false)
            failure("install_failed", error)
        }
    }

    private fun process(post: MomentsPostNoticeRules.Post, current: String, token: Long, options: Options) {
        if (!validGeneration(token, current)) return
        val now = System.currentTimeMillis()
        if (disk == null) {
            disk = try { host.getSharedPreferences("blackearstud.moments.notify.seen.v1", Context.MODE_PRIVATE) }
                catch (error: Exception) { failure("dedup_read_failed", error); return }
            try {
                disk!!.all.entries.take(MAX_SEEN).forEach { (key, value) ->
                    if (key.matches(Regex("[a-f0-9]{64}")) && value is Long && now - value in 0..TTL) seen[key] = value
                }
            } catch (error: Exception) { disk = null; failure("dedup_read_failed", error); return }
        }
        val key = MomentsPostNoticeRules.hash(current + "\u0000" + java.lang.Long.toUnsignedString(post.id))
        if (seen.containsKey(key)) { RuntimeDiagnostics.hit("sns_notify.duplicate"); return }
        seen.entries.removeIf { now - it.value !in 0..TTL }
        seen[key] = now
        while (seen.size > MAX_SEEN) seen.remove(seen.keys.first())
        // Mark before effects. Unknown notification/Toast results are never replayed.
        try {
            val editor = disk!!.edit().clear()
            seen.forEach { (id, at) -> editor.putLong(id, at) }
            if (!editor.commit()) failure("dedup_commit_failed_no_retry")
        } catch (error: Exception) { failure("dedup_commit_failed_no_retry", error) }
        while (burst.isNotEmpty() && now - checkNotNull(burst.peekFirst()) >= 5_000L) burst.removeFirst()
        if (burst.size >= 2) { safeReport("moments_notify.rate_limited"); return }
        burst.addLast(now)
        if (!validGeneration(token, current)) return
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(post.seconds * 1000L))
        val title = MomentsPostNoticeRules.render(options.title, post, time, "朋友圈发布通知", 128)
        val text = MomentsPostNoticeRules.render(options.content, post, time, "{发布者} 发布了{类型}朋友圈：{内容}", 1024)
        if (options.system) notify(title, text)
        if (options.toast) {
            val toast = MomentsPostNoticeRules.render(options.toastText, post, time, "{发布者} 发布了{类型}朋友圈", 256)
            main.post {
                if (validGeneration(token, current) && synchronized(active) { active.any { !it.isFinishing && !it.isDestroyed } }) {
                    runCatching { Toast.makeText(host, toast, Toast.LENGTH_SHORT).show(); RuntimeDiagnostics.hit("sns_notify.toast_shown") }.onFailure { failure("toast_failed", it) }
                } else { RuntimeDiagnostics.hit("sns_notify.toast_no_foreground")
                }
            }
        }
    }

    private fun notify(title: String, text: String) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && host.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                RuntimeDiagnostics.hit("sns_notify.system_blocked"); safeReport("moments_notify.notification_permission_denied"); return
            }
            val manager = host.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (!manager.areNotificationsEnabled()) { RuntimeDiagnostics.hit("sns_notify.system_blocked"); safeReport("moments_notify.notifications_disabled"); return }
            val existing = manager.getNotificationChannel(CHANNEL)
            if (existing == null) manager.createNotificationChannel(NotificationChannel(CHANNEL, "朋友圈发布通知", NotificationManager.IMPORTANCE_DEFAULT))
            else if (existing.importance == NotificationManager.IMPORTANCE_NONE) { RuntimeDiagnostics.hit("sns_notify.system_blocked"); safeReport("moments_notify.channel_disabled"); return }
            val icon = host.applicationInfo.icon
            if (icon <= 0) { safeReport("moments_notify.small_icon_missing"); return }
            val notification = Notification.Builder(host, CHANNEL).setSmallIcon(icon).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_SOCIAL).build()
            // One stable slot bounds notification state; no unverified click destination.
            manager.notify("BlackEarStud.Moments", 0x42455311, notification)
            RuntimeDiagnostics.hit("sns_notify.system_sent")
        } catch (error: Throwable) { failure("system_notification_failed", error) }
    }

    private data class Options(val users: Set<String>, val system: Boolean, val toast: Boolean,
                               val title: String, val content: String, val toastText: String)
    private fun options(): Options? = try {
        val raw = prefs?.getString("moments_notify_users", "").orEmpty()
        if (raw.length > 65_536) null else {
            val users = raw.lineSequence().map(String::trim).filter(String::isNotBlank).toList()
            if (users.size > 512 || users.any { !MomentsPostNoticeRules.id(it) }) null else {
                val templates = listOf("moments_notify_title", "moments_notify_content", "moments_notify_toast_text")
                    .map { prefs?.getString(it, "").orEmpty() }
                if (templates.any { it.length > 2048 }) null else Options(users.toSet(),
                    prefs?.getBoolean("moments_notify_system", true) != false,
                    prefs?.getBoolean("moments_notify_toast", true) != false, templates[0], templates[1], templates[2])
            }
        }
    } catch (error: Exception) { failure("options_invalid", error); null }
    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun validGeneration(token: Long, user: String): Boolean {
        if (currentAccount() != user) return false
        return synchronized(lock) { enabled() && wasEnabled && token == generation && user == account }
    }
    private fun submit(action: () -> Unit) {
        try { worker.execute { RuntimeDiagnostics.hit("sns_notify.queued"); try { action() } catch (error: Throwable) { failure("worker_failed", error) } } }
        catch (error: java.util.concurrent.RejectedExecutionException) { failure("queue_full", error) }
    }
    private fun failure(stage: String, error: Throwable? = null) {
        RuntimeDiagnostics.hit("sns_notify.error")
        safeReport("moments_notify.$stage", error)
    }
    private fun safeReport(stage: String, error: Throwable? = null) {
        if (warned.add(stage)) runCatching { report(if (error == null) stage else "$stage type=${error.javaClass.name}", null) }
    }
    companion object {
        private const val KEY = "moments_post_notify_enabled"
        private const val CHANNEL = "blackearstud.moments.posts.v1"
        private const val MAX_SEEN = 2048
        private const val TTL = 30L * 24 * 60 * 60 * 1000
    }
}

/** Pure validated primitives/template substitution; does not execute code or fetch content. */
internal object MomentsPostNoticeRules {
    data class Post(val id: Long, val author: String, val seconds: Long, val type: Int, val text: String)
    fun id(value: String) = value.length in 1..256 && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@" }
    fun recent(seconds: Long, enabledAt: Long, now: Long) = seconds > 0 && seconds * 1000L >= enabledAt && seconds * 1000L <= now + 60_000L
    fun render(template: String, post: Post, time: String, fallback: String, limit: Int): String {
        val values = mapOf("发布者" to post.author, "发布者ID" to post.author, "类型" to if (post.type == 0) "动态（内容待同步）" else "动态（类型${post.type}）",
            "内容" to post.text.take(1024), "时间" to time)
        val input = template.take(2048).ifBlank { fallback }
        // One-pass replacement: tokens inside an author's content are not expanded again.
        return Regex("\\{(发布者|发布者ID|类型|内容|时间)\\}").replace(input) { values.getValue(it.groupValues[1]) }.take(limit)
    }
    fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
}
