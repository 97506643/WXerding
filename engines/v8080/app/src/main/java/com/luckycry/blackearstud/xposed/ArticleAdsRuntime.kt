package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Official 8.0.80 ABI: i65.e constructs request.e=current page URL and request.h.d=reqUrl,
 * then calls ny1.m.c(request,i65.d). That callback synchronously delivers ab4.f as
 * Map["result"] to v45.o.doCallback. Only that correlated MP-article transfer is eligible.
 *
 * Unlike the reference screenshot, never discard a mixed response. Remove only a
 * top-level structured ad_slot_data from a fresh JSON/map copy, leaving all other data.
 * No global JSON/WebView hooks, DOM injection, request interception or network I/O.
 * Requests/response schemas not passing these conservative guards remain untouched.
 */
internal class ArticleAdsRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Context(val at: Long, val callbackId: String, val function: String, val handler: WeakReference<Any>)
    // Identity-hash keys plus weak referents avoid invoking host equals/hashCode while holding a lock.
    private data class Pending(val callback: WeakReference<Any>, val context: Context)
    private val pending = HashMap<Int, Pending>()
    private val active = ThreadLocal<Context>()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private var installed = false

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val service = loader.loadClass("ny1.m")
            val request = loader.loadClass("com.tencent.mm.plugin.brandservice.api.TransferRequestInfo")
            val result = loader.loadClass("com.tencent.mm.plugin.brandservice.api.TransferResultInfo")
            val callbackType = loader.loadClass("zw1.g0")
            val callback = loader.loadClass("i65.d")
            val handler = loader.loadClass("v45.o")
            val requestBody = loader.loadClass("gd5.za4")
            check(callbackType.isInterface && callbackType.isAssignableFrom(callback))
            val page = request.getDeclaredField("e").also { check(it.type == String::class.java); it.isAccessible = true }
            val body = request.getDeclaredField("h").also { check(it.type == requestBody); it.isAccessible = true }
            val url = requestBody.getDeclaredField("d").also { check(it.type == String::class.java); it.isAccessible = true }
            val callbackId = callback.getDeclaredField("a").also { check(it.type == String::class.java); it.isAccessible = true }
            val function = callback.getDeclaredField("b").also { check(it.type == String::class.java); it.isAccessible = true }
            val target = callback.getDeclaredField("c").also { check(it.type == WeakReference::class.java); it.isAccessible = true }
            val transfer = service.getDeclaredMethod("c", request, callbackType)
            val receive = callback.getDeclaredMethod("b", result)
            val deliver = handler.getDeclaredMethod("doCallback", String::class.java, String::class.java, Map::class.java)
            for (method in listOf(transfer, receive, deliver)) {
                check(method.returnType == Void.TYPE && !Modifier.isStatic(method.modifiers))
                method.isAccessible = true
            }
            handles += api.hook(transfer).setId("blackearstud.article_ads.correlate").intercept { chain ->
                if (enabled()) try {
                    val info = chain.args.getOrNull(0)
                    val cb = chain.args.getOrNull(1)
                    if (info != null && info.javaClass == request && cb != null && cb.javaClass == callback) {
                        val origin = page.get(info) as? String
                        val endpoint = body.get(info)?.let { url.get(it) as? String }
                        val name = function.get(cb) as? String
                        val id = callbackId.get(cb) as? String
                        val owner = (target.get(cb) as? WeakReference<*>)?.get()
                        if (article(origin) && mpEndpoint(endpoint) && name in FUNCTIONS && !id.isNullOrEmpty() &&
                            id.length <= 512 && owner != null && owner.javaClass == handler) {
                            val now = System.currentTimeMillis()
                            synchronized(pending) {
                                pending.entries.removeIf { it.value.callback.get() == null || now - it.value.context.at !in 0..TTL }
                                if (pending.size >= MAX_PENDING) pending.clear()
                                pending[System.identityHashCode(cb)] = Pending(WeakReference(cb), Context(now, id, name!!, WeakReference(owner)))
                            }
                        }
                    }
                } catch (error: Throwable) { failure("correlate", error) }
                // A thrown native call is never replayed.
                chain.proceed()
            }
            handles += api.hook(receive).setId("blackearstud.article_ads.response_scope").intercept { chain ->
                val cb = chain.thisObject
                val entry = synchronized(pending) {
                    val key = System.identityHashCode(cb)
                    pending[key]?.takeIf { it.callback.get() === cb }?.also { pending.remove(key) }
                }
                if (!enabled() || entry == null || System.currentTimeMillis() - entry.context.at !in 0..TTL) {
                    return@intercept chain.proceed()
                }
                val previous = active.get()
                active.set(entry.context)
                try { chain.proceed() } finally {
                    if (previous == null) active.remove() else active.set(previous)
                }
            }
            handles += api.hook(deliver).setId("blackearstud.article_ads.payload").intercept { chain ->
                // Default-off does not inspect Map, parse JSON, or read response strings.
                if (!enabled()) return@intercept chain.proceed()
                val context = active.get() ?: return@intercept chain.proceed()
                val args = chain.args
                if (context.handler.get() !== chain.thisObject || args.getOrNull(0) != context.callbackId ||
                    args.getOrNull(1) != context.function + ":ok") return@intercept chain.proceed()
                val replacement = try {
                    val values = args.getOrNull(2) as? Map<*, *>
                    val raw = values?.get("result") as? String
                    val filtered = raw?.let(::filter)
                    if (filtered == null) null else HashMap<Any?, Any?>(values).apply { put("result", filtered) }
                } catch (error: Throwable) { failure("payload", error); null }
                if (replacement == null) chain.proceed()
                else chain.proceed(args.toTypedArray().also { it[2] = replacement })
            }
            installed = true
            safeReport("article_ads.installed.correlated_mp_transfer", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            synchronized(pending) { pending.clear() }
            throw error
        }
    }

    private fun filter(raw: String): String? {
        // Four bytes per UTF-16 unit is a conservative <=1MiB UTF-8 allocation budget.
        if (raw.length !in 2..262144 || !raw.contains("\"ad_slot_data\"") || !boundedJson(raw)) return null
        val tokener = JSONTokener(raw)
        val json = tokener.nextValue() as? JSONObject ?: return null
        if (tokener.nextClean() != '\u0000') return null
        val slot = json.opt("ad_slot_data")
        val structured = slot is JSONObject && slot.length() > 0 || slot is JSONArray && slot.length() > 0
        if (!structured) return null
        json.remove("ad_slot_data")
        return json.toString()
    }
    private fun boundedJson(raw: String): Boolean {
        var quoted = false; var escaped = false; var depth = 0
        for (c in raw) {
            if (quoted) { if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false }
            else when (c) {
                '"' -> quoted = true
                '{', '[' -> { if (++depth > 64) return false }
                '}', ']' -> { if (--depth < 0) return false }
            }
        }
        return !quoted && depth == 0
    }
    private fun enabled() = runCatching { prefs?.getBoolean(FeatureOptions.KEY_ARTICLE_ADS, false) == true }.getOrDefault(false)
    private fun article(value: String?): Boolean = uri(value)?.let { it.path == "/s" || it.path.startsWith("/s/") } == true
    private fun mpEndpoint(value: String?): Boolean = uri(value)?.path?.startsWith("/mp/") == true
    private fun uri(value: String?): URI? = try {
        if (value == null || value.length > 8192) null else URI(value).takeIf {
            it.scheme == "https" && it.host == "mp.weixin.qq.com" && it.userInfo == null && it.port == -1
        }
    } catch (_: Exception) { null }
    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) safeReport("article_ads.$stage.failed", IllegalStateException(error.javaClass.name))
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }
    companion object {
        private val FUNCTIONS = setOf("extTransfer", "webTransfer")
        private const val TTL = 120_000L
        private const val MAX_PENDING = 128
    }
}
