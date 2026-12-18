package com.luckycry.blackearstud.xposed

import android.app.Application
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Private, bounded recall markers only. No message body or configuration is stored here. */
internal class RecallLedger(
    app: Application,
    private val keyOf: (Any) -> String?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Mark(val actor: String, val at: Long)
    private val context = app.applicationContext
    private val marks = ConcurrentHashMap<String, Mark>()
    private val dirty = AtomicBoolean(false)
    private val scheduled = AtomicBoolean(false)
    private val failureStreak = AtomicInteger(0)
    private val main = Handler(Looper.getMainLooper())
    private val io = ScheduledThreadPoolExecutor(1) { runnable ->
        Thread(runnable, "BlackEarStud-RecallMarkers").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }
    @Volatile private var refreshed: (() -> Unit)? = null
    @Volatile private var loaded = false

    init {
        io.execute {
            try {
                val stored = context.getSharedPreferences(STORE, 0).getString("records", "{}") ?: "{}"
                if (stored.length <= MAX_SERIALIZED) {
                    val root = JSONObject(stored)
                    val keys = root.keys()
                    val now = System.currentTimeMillis()
                    var count = 0
                    while (keys.hasNext() && count++ < LIMIT) {
                        val key = keys.next()
                        if (!key.matches(Regex("[a-f0-9]{64}"))) continue
                        val value = root.optJSONObject(key) ?: continue
                        val at = value.optLong("at", 0L)
                        val actor = clean(value.optString("actor", "有人"))
                        if (at > 0L && now - at in 0..MAX_AGE) marks.putIfAbsent(key, Mark(actor, at))
                    }
                }
            } catch (error: Exception) { safeReport("recall.markers_read_failed", error) }
            finally {
                loaded = true
                if (dirty.get()) scheduleFlush()
                main.post { refreshed?.invoke() }
            }
        }
    }

    fun onChanged(action: () -> Unit) { refreshed = action }

    /** Hot row-binding path: memory only; never waits for a disk or Binder lock. */
    fun actorFor(message: Any): String? {
        val rawKey = keyOf(message) ?: return null
        val key = hash(rawKey)
        val mark = marks[key] ?: return null
        if (System.currentTimeMillis() - mark.at !in 0..MAX_AGE) {
            if (marks.remove(key, mark)) {
                dirty.set(true)
                failureStreak.set(0)
                if (loaded) scheduleFlush()
            }
            return null
        }
        return mark.actor
    }

    /** Called for a verified incoming original before its revoke operation is skipped. */
    fun record(message: Any, actor: String) {
        val rawKey = keyOf(message) ?: error("Cannot identify recall marker")
        marks[hash(rawKey)] = Mark(clean(actor), System.currentTimeMillis())
        trim()
        dirty.set(true)
        failureStreak.set(0)
        if (loaded) scheduleFlush()
        main.post { refreshed?.invoke() }
    }

    private fun scheduleFlush(delayMillis: Long = 250L) {
        if (!scheduled.compareAndSet(false, true)) return
        io.schedule({
            dirty.set(false)
            var success = false
            try {
                trim()
                val result = JSONObject()
                for ((key, value) in marks) result.put(key, JSONObject().put("actor", value.actor).put("at", value.at))
                success = context.getSharedPreferences(STORE, 0).edit().putString("records", result.toString()).commit()
                if (!success) safeReport("recall.markers_write_failed", null)
            } catch (error: Exception) { safeReport("recall.markers_write_failed", error) }
            finally {
                val failures = if (success) { failureStreak.set(0); 0 } else {
                    dirty.set(true)
                    failureStreak.incrementAndGet()
                }
                scheduled.set(false)
                // Preserve dirty state on failure, but never spin on a full disk.
                // A later new recall also starts a fresh bounded retry budget.
                if (dirty.get() && failures <= 3) scheduleFlush(if (success) 250L else 500L shl failures)
                else if (!success) safeReport("recall.markers_retry_exhausted", null)
            }
        }, delayMillis, TimeUnit.MILLISECONDS)
    }

    private fun safeReport(code: String, error: Throwable?) {
        // JSON parse errors can include source fragments; never log a nickname or
        // marker serialization. Retain only the failure stage and exception type.
        try { report(code, error?.let { IllegalStateException(it.javaClass.name) }) } catch (_: Exception) { }
    }

    private fun trim() {
        val now = System.currentTimeMillis()
        marks.entries.removeIf { now - it.value.at > MAX_AGE }
        if (marks.size > LIMIT) marks.entries.sortedBy { it.value.at }.take(marks.size - LIMIT).forEach {
            marks.remove(it.key, it.value)
        }
    }

    private fun clean(value: String): String = value.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(80).ifEmpty { "有人" }
    private fun hash(value: String): String {
        // ChatMessageAccess already returns a content-free SHA-256 key. Avoid
        // hashing/formatting it again for every RecyclerView row bind.
        if (value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }) return value
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        return CharArray(bytes.size * 2).also { out ->
            bytes.forEachIndexed { i, byte ->
                val v = byte.toInt() and 255
                out[i * 2] = hex[v ushr 4]; out[i * 2 + 1] = hex[v and 15]
            }
        }.concatToString()
    }

    companion object {
        private const val STORE = "blackearstud.recall.markers.v1"
        private const val LIMIT = 2048
        private const val MAX_SERIALIZED = 1024 * 1024
        private const val MAX_AGE = 90L * 24 * 60 * 60 * 1000
    }
}
