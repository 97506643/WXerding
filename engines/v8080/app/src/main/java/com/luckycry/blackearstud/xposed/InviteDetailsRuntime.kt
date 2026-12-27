package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.luckycry.blackearstud.core.InviteDetailsRules as Rules
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Strict new invitation observations only; no network, sends, or historical database scan. */
internal class InviteDetailsRuntime(private val api: XposedInterface, private val host: Application,
    private val prefs: SharedPreferences?, private val report: (String, Throwable?) -> Unit) {
    private val installed = AtomicBoolean(false)
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val generation = AtomicLong()
    private val enabledAt = AtomicLong(System.currentTimeMillis())
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(32),
        { r -> Thread(r, "BlackEarStud-invite-details").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val seen = LinkedHashMap<String, Long>() // worker only
    private val totals = LinkedHashMap<String, Pair<Long, Long>>() // worker only: time, observed invitation occurrences
    private val links = ConcurrentHashMap<String, Link>()
    private val movements = WeakHashMap<TextView, MovementMethod?>() // main only
    private val pending = WeakHashMap<TextView, Pending>() // weak views/messages, main only
    private data class Link(val at: Long, val room: String, val ids: List<String>, val digest: String)
    private data class Pending(val key: String, val at: Long, val message: WeakReference<Any>)
    private lateinit var native: Native
    private lateinit var profile: Class<*>
    private var disk: SharedPreferences? = null
    @Volatile private var diskHealthy = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) { enabledAt.set(System.currentTimeMillis()); generation.incrementAndGet() }
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            profile = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
            check(Activity::class.java.isAssignableFrom(profile))
            enqueue { load() } // queued before observations, so no later load overwrites a new transaction
            handles += profileRows(loader)
            handles += rows(loader)
            handles += api.hook(native.insert).setId("blackearstud.invite_details.insert_observer").intercept { chain ->
                val result = chain.proceed() // never catch/replay the native method
                if (!enabled() || (result as? Long ?: 0L) <= 0) return@intercept result
                try {
                    val msg = chain.args.singleOrNull() ?: return@intercept result
                    if (!native.message.isInstance(msg) || native.type.getInt(msg) != 10000 || native.direction.getInt(msg) != 0) return@intercept result
                    val server = native.server.getLong(msg)
                    val created = native.created.getLong(msg)
                    val now = System.currentTimeMillis()
                    if (server <= 0 || created < enabledAt.get() || created > now + 60_000L) return@intercept result
                    val room = native.room.get(msg) as? String ?: return@intercept result
                    if (!Rules.room(room)) return@intercept result
                    val xml = native.content.get(msg) as? String ?: return@intercept result
                    val invite = Rules.parse(xml) ?: return@intercept result
                    val account = native.account.invoke(null) as? String ?: return@intercept result
                    if (!Rules.id(account) || Rules.room(account)) return@intercept result
                    val token = generation.get()
                    enqueue {
                        if (token == generation.get() && enabled() && native.account.invoke(null) == account) observe(account, room, server, invite)
                    }
                } catch (error: Throwable) { fail("observe", error) }
                result
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            safe("invite_details.installed.strict_native_template", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
    }

    /** Add a profile entry alongside native member-history rows; only current-room local observations are shown. */
    private fun profileRows(loader: ClassLoader): List<XposedInterface.HookHandle> {
        val preference = loader.loadClass("com.tencent.mm.ui.base.preference.Preference")
        val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0")
        val screenType = loader.loadClass("com.tencent.mm.ui.base.preference.q")
        val getScreen = profile.getMethod("getPreferenceScreen")
        check(getScreen.returnType == screenType)
        val find = adapter.getDeclaredMethod("h", String::class.java)
        val add = adapter.getDeclaredMethod("d", preference, Int::class.javaPrimitiveType)
        val count = adapter.getDeclaredMethod("getCount")
        val key = preference.getDeclaredField("q").apply { isAccessible = true }
        val setKey = preference.getDeclaredMethod("H", String::class.java)
        val title = preference.getDeclaredMethod("R", CharSequence::class.java)
        val construct = preference.getConstructor(Context::class.java)
        val click = profile.getDeclaredMethod("onPreferenceTreeClick", screenType, preference)
        check(click.returnType == Boolean::class.javaPrimitiveType)
        val result = ArrayList<XposedInterface.HookHandle>()
        try {
            for (name in listOf("initView", "onResume")) {
                val target = profile.getDeclaredMethod(name)
                result += api.hook(target).setId("blackearstud.invite_details.profile.$name").intercept { chain ->
                    val nativeResult = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    if (activity != null && enabled() && profileMember(activity) != null) {
                        try {
                            val screen = getScreen.invoke(activity)
                            if (screen != null && adapter.isInstance(screen) && find.invoke(screen, PROFILE_KEY) == null) {
                                val row = construct.newInstance(activity)
                                setKey.invoke(row, PROFILE_KEY)
                                title.invoke(row, "邀请详情")
                                add.invoke(screen, row, (count.invoke(screen) as Int).coerceAtLeast(0))
                                RuntimeDiagnostics.hit("invite_details.profile.entry")
                            }
                        } catch (error: Exception) { fail("profile_row", error) }
                    }
                    nativeResult
                }
            }
            result += api.hook(click).setId("blackearstud.invite_details.profile.open").intercept { chain ->
                val activity = chain.thisObject as? Activity
                val row = chain.args.getOrNull(1)
                if (!enabled() || activity == null || row == null || !preference.isInstance(row) || key.get(row) != PROFILE_KEY) {
                    return@intercept chain.proceed()
                }
                val member = profileMember(activity) ?: return@intercept chain.proceed()
                try {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        AlertDialog.Builder(activity).setTitle("邀请详情").setMessage(profileDetails(member.first, member.second))
                            .setPositiveButton("知道了", null).show()
                        RuntimeDiagnostics.hit("invite_details.profile.opened")
                    }
                } catch (error: Exception) { fail("profile_open", error) }
                true
            }
            return result
        } catch (error: Throwable) {
            result.asReversed().forEach { runCatching { it.unhook() } }
            throw error
        }
    }

    private fun profileMember(activity: Activity): Pair<String, String>? {
        val intent = activity.intent ?: return null
        val room = intent.getStringExtra("Contact_ChatRoomId") ?: return null
        val user = intent.getStringExtra("Contact_User") ?: return null
        if (!Rules.room(room) || !Rules.id(user) || Rules.room(user)) return null
        return room to user
    }

    private fun profileDetails(room: String, user: String): String {
        if (!diskHealthy) return "邀请记录正在加载，请稍后再试。\n仅展示本机开启功能后识别并保留的明确邀请，不代表完整历史。"
        val account = native.account.invoke(null) as? String ?: return "当前账号不可用，无法读取本机邀请记录。"
        if (!Rules.id(account) || Rules.room(account)) return "当前账号不可用，无法读取本机邀请记录。"
        val prefix = hash(account) + ":"
        val now = System.currentTimeMillis()
        val found = links.entries.asSequence()
            .filter { it.key.startsWith(prefix) && it.value.room == room && user in it.value.ids && now - it.value.at in 0..TTL }
            .map { it.value }
            .sortedByDescending { it.at }
            .toList()
        if (found.isEmpty()) return "当前设备未保存该成员在本群的明确进群邀请记录。\n仅统计开启后本机识别并保留的通知，不代表完整历史。"
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val shown = found.take(MAX_PROFILE_EVENTS)
        val body = StringBuilder("本机已识别 ${found.size} 条相关邀请记录（最多显示 $MAX_PROFILE_EVENTS 条），不代表完整历史。\n\n")
        for (link in shown) {
            val inviter = link.ids.firstOrNull() ?: continue
            val invitees = link.ids.drop(1)
            val role = if (user == inviter) "邀请者" else "被邀请者"
            val entry = "${formatter.format(Date(link.at))}\n该成员身份：$role\n邀请者：$inviter\n被邀请者：${invitees.joinToString("、")}\n\n"
            if (body.length + entry.length > MAX_PROFILE_TEXT) {
                body.append("其余记录较长，未在此窗口展开。\n")
                break
            }
            body.append(entry)
        }
        if (found.size > shown.size) body.append("较早记录已省略。\n")
        return body.toString().trimEnd()
    }

    private fun observe(account: String, room: String, server: Long, invite: Rules.Invite) {
        if (!diskHealthy) { fail("metadata_unavailable", null); return }
        val now = System.currentTimeMillis()
        prune(now)
        val event = hash("$account\u0000$room\u0000$server")
        if (seen.containsKey(event)) return
        val counter = hash("$account\u0000$room\u0000${invite.inviter}")
        val old = totals[counter]?.second ?: 0L
        if (old == Long.MAX_VALUE) return
        // One verified, deduplicated invitation event is one occurrence, even for a batch.
        val total = old + 1L
        val nextSeen = LinkedHashMap(seen).apply { put(event, now); while (size > MAX_SEEN) remove(keys.first()) }
        val nextTotals = LinkedHashMap(totals).apply { remove(counter); put(counter, now to total); while (size > MAX_COUNTERS) remove(keys.first()) }
        // Commit dedup + counter BEFORE local insert. A crash can omit a notice but must not replay it.
        if (!persist(nextSeen, nextTotals)) { fail("metadata_commit_no_insert", null); return }
        seen.clear(); seen.putAll(nextSeen); totals.clear(); totals.putAll(nextTotals)
        try {
            // Account/feature may change during the disk commit. Prefer an omitted
            // local notice over inserting identifiers into another account's room.
            if (!enabled() || native.account.invoke(null) != account) return
            val text = invite.text(total)
            val message = native.message.getConstructor().newInstance()
            native.send.invoke(message, 0); native.setRoom.invoke(message, room)
            native.status.invoke(message, 6); native.setContent.invoke(message, text)
            native.setCreated.invoke(message, native.time.invoke(null, room, now / 1000L))
            native.setType.invoke(message, 10000); native.server.setLong(message, 0L)
            val service = native.locator.invoke(null, native.serviceType)
            val storage = native.storage.invoke(service)
            if (!enabled() || native.account.invoke(null) != account) return
            val local = native.insert.invoke(storage, message) as Long
            if (local <= 0) { fail("local_insert_rejected_no_retry", null); return }
            val key = hash(account) + ":" + local
            links[key] = Link(now, room, invite.ids(), hash(text))
            prune(now)
            if (!persist(seen, totals)) fail("link_commit_no_retry", null)
            main.post {
                pending.entries.toList().forEach { (view, candidate) ->
                    if (candidate.key == key && System.currentTimeMillis() - candidate.at in 0..10_000L) {
                        runCatching { candidate.message.get()?.let { apply(view, it, key) } }.onFailure { fail("pending_bind", it) }
                    }
                }
            }
        } catch (error: Throwable) { fail("local_insert_failed_no_retry", error) }
    }

    private fun rows(loader: ClassLoader): XposedInterface.HookHandle {
        val item = loader.loadClass("androidx.recyclerview.widget.k3").getDeclaredField("itemView").apply { isAccessible = true }
        val holder = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
        val convert = holder.getDeclaredField("convertView").apply { isAccessible = true }
        val wrapper = loader.loadClass("qm5.d")
        val data = wrapper.getDeclaredField("d").apply { isAccessible = true }
        val message = loader.loadClass("xn5.a").getDeclaredField("b").apply { isAccessible = true }
        val bind = loader.loadClass("nm5.g").getDeclaredMethod("h", loader.loadClass("qw5.s0"), loader.loadClass("qw5.c"),
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java)
        check(bind.returnType == Void.TYPE)
        fun root(args: List<Any?>): View? = runCatching {
            val outer = item.get(args.getOrNull(0)) as? View
            outer?.tag?.takeIf(holder::isInstance)?.let { convert.get(it) as? View }
        }.getOrNull()
        return api.hook(bind).setId("blackearstud.invite_details.own_row").intercept { chain ->
            runCatching { root(chain.args)?.let { row -> for (view in texts(row)) {
                pending.remove(view)
                if (movements.containsKey(view)) {
                    val original = movements.remove(view)
                    val value = view.text
                    if (value is Spanned && value.getSpans(0, value.length, ProfileSpan::class.java).isNotEmpty()) view.text = value.toString()
                    view.movementMethod = original
                }
            } } }.onFailure { fail("row_cleanup", it) }
            val result = chain.proceed()
            if (!enabled()) return@intercept result
            try {
                val wrap = chain.args.getOrNull(1)?.takeIf(wrapper::isInstance) ?: return@intercept result
                val msg = data.get(wrap)?.let(message::get) ?: return@intercept result
                if (!native.message.isInstance(msg) || native.type.getInt(msg) != 10000 || native.direction.getInt(msg) != 0 || native.server.getLong(msg) != 0L) return@intercept result
                val text = native.content.get(msg) as? String ?: return@intercept result
                if (!text.startsWith(Rules.PREFIX)) return@intercept result
                val local = native.local.invoke(msg) as Long
                if (local <= 0) return@intercept result
                val account = native.account.invoke(null) as? String ?: return@intercept result
                val key = hash(account) + ":" + local
                val label = root(chain.args)?.let(::texts)?.firstOrNull { it.text.toString() == text } ?: return@intercept result
                if (links.containsKey(key)) apply(label, msg, key)
                else {
                    pending.entries.removeIf { System.currentTimeMillis() - it.value.at !in 0..10_000L || it.value.message.get() == null }
                    if (pending.size >= 32) pending.clear()
                    pending[label] = Pending(key, System.currentTimeMillis(), WeakReference(msg))
                }
            } catch (error: Throwable) { fail("row", error) }
            result
        }
    }

    private fun apply(view: TextView, message: Any, key: String) {
        val own = links[key] ?: return
        val accountHash = hash(native.account.invoke(null) as? String ?: "")
        val text = native.content.get(message) as? String ?: return
        if (!enabled() || key != "$accountHash:${native.local.invoke(message)}" || native.server.getLong(message) != 0L ||
            native.type.getInt(message) != 10000 || native.direction.getInt(message) != 0 || own.room != native.room.get(message) ||
            System.currentTimeMillis() - own.at !in 0..TTL || own.digest != hash(text) || view.text.toString() != text) return
        val styled = SpannableString(text)
        var cursor = Rules.PREFIX.length
        for (id in own.ids) {
            val start = text.indexOf(id, cursor)
            if (start < 0) return
            styled.setSpan(ProfileSpan(accountHash, key, own, id), start, start + id.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            cursor = start + id.length
        }
        if (!movements.containsKey(view)) movements[view] = view.movementMethod
        view.text = styled; view.movementMethod = LinkMovementMethod.getInstance()
    }
    private inner class ProfileSpan(val account: String, val key: String, val link: Link, val member: String) : ClickableSpan() {
        override fun onClick(widget: View) {
            if (!enabled() || links[key] !== link || System.currentTimeMillis() - link.at !in 0..TTL ||
                runCatching { hash(native.account.invoke(null) as? String ?: "") != account }.getOrDefault(true)) return
            var context: Context? = widget.context
            repeat(12) {
                val current = context
                if (current is Activity) {
                    if (!current.isFinishing && !current.isDestroyed) runCatching {
                        current.startActivity(Intent(current, profile).putExtra("Contact_User", member).putExtra("Contact_ChatRoomId", link.room))
                    }.onFailure { fail("profile", it) }
                    return
                }
                context = (current as? ContextWrapper)?.baseContext
            }
        }
    }
    private fun texts(root: View): List<TextView> {
        val found = ArrayList<TextView>(); val queue = java.util.ArrayDeque<View>(); queue.add(root)
        var budget = 160
        while (queue.isNotEmpty() && budget-- > 0) {
            val view = queue.removeFirst()
            if (view is TextView) found.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount.coerceAtMost(80)) queue.add(view.getChildAt(i))
        }
        return found
    }
    private fun load() {
        try {
            disk = host.getSharedPreferences("blackearstud.invite_details.metadata.v1", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            for ((key, raw) in disk!!.all.entries.take(MAX_SEEN + MAX_COUNTERS + MAX_LINKS)) {
                val parts = (raw as? String)?.split('|') ?: continue
                val time = parts.firstOrNull()?.toLongOrNull() ?: continue
                if (now - time !in 0..TTL) continue
                when {
                    key.matches(Regex("s:[a-f0-9]{64}")) && parts.size == 1 -> seen[key.substring(2)] = time
                    key.matches(Regex("c:[a-f0-9]{64}")) && parts.size == 2 -> parts[1].toLongOrNull()?.takeIf { it >= 0 }?.let { totals[key.substring(2)] = time to it }
                    key.matches(Regex("l:[a-f0-9]{64}:[1-9][0-9]*")) && parts.size == 4 && Rules.room(parts[1]) -> {
                        val ids = parts[2].split(',')
                        if (ids.size in 2..Rules.MAX_INVITEES + 1 && ids.all { Rules.id(it) && !Rules.room(it) } && parts[3].matches(Regex("[a-f0-9]{64}")))
                            links[key.substring(2)] = Link(time, parts[1], ids, parts[3])
                    }
                }
            }
            prune(now); diskHealthy = true
        } catch (error: Throwable) { fail("metadata_read", error) }
    }
    private fun prune(now: Long) {
        seen.entries.removeIf { now - it.value !in 0..TTL }
        totals.entries.removeIf { now - it.value.first !in 0..TTL }
        links.entries.removeIf { now - it.value.at !in 0..TTL }
        while (seen.size > MAX_SEEN) seen.remove(seen.keys.first())
        while (totals.size > MAX_COUNTERS) totals.remove(totals.keys.first())
        while (links.size > MAX_LINKS) links.entries.minByOrNull { it.value.at }?.let { links.remove(it.key) }
    }
    private fun persist(nextSeen: Map<String, Long>, nextTotals: Map<String, Pair<Long, Long>>): Boolean = try {
        val editor = checkNotNull(disk).edit().clear()
        nextSeen.forEach { (key, at) -> editor.putString("s:$key", at.toString()) }
        nextTotals.forEach { (key, value) -> editor.putString("c:$key", "${value.first}|${value.second}") }
        links.forEach { (key, value) -> editor.putString("l:$key", "${value.at}|${value.room}|${value.ids.joinToString(",")}|${value.digest}") }
        editor.commit()
    } catch (_: Exception) { false }
    private fun enqueue(task: () -> Unit) {
        try { worker.execute { try { task() } catch (error: Throwable) { fail("worker", error) } } }
        catch (error: java.util.concurrent.RejectedExecutionException) { generation.incrementAndGet(); fail("queue_full", error) }
    }
    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun fail(stage: String, error: Throwable?) { if (warned.add(stage)) safe("invite_details.$stage", error?.let { IllegalStateException(it.javaClass.name) }) }
    private fun safe(stage: String, error: Throwable?) { runCatching { report(stage, error) } }
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    private class Native(loader: ClassLoader) {
        val message = loader.loadClass("com.tencent.mm.storage.f9")
        private val base = loader.loadClass("lm.d8")
        val insert = loader.loadClass("com.tencent.mm.storage.g9").getDeclaredMethod("Zb", message).apply {
            check(returnType == Long::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
        }
        val account = loader.loadClass("w41.z1").getDeclaredMethod("u").apply { check(returnType == String::class.java && Modifier.isStatic(modifiers)) }
        private fun field(name: String, expected: Class<*>) = base.getDeclaredField(name).apply { check(type == expected); isAccessible = true }
        val type = field("field_type", Int::class.javaPrimitiveType!!)
        val direction = field("field_isSend", Int::class.javaPrimitiveType!!)
        val server = field("field_msgSvrId", Long::class.javaPrimitiveType!!)
        val created = field("field_createTime", Long::class.javaPrimitiveType!!)
        val content = field("field_content", String::class.java)
        val room = field("field_talker", String::class.java)
        val local = base.getDeclaredMethod("getMsgId")
        val send = base.getDeclaredMethod("j1", Int::class.javaPrimitiveType)
        val setRoom = base.getDeclaredMethod("t1", String::class.java)
        val status = message.getDeclaredMethod("s1", Int::class.javaPrimitiveType)
        val setContent = message.getDeclaredMethod("a1", String::class.java)
        val setCreated = base.getDeclaredMethod("d1", Long::class.javaPrimitiveType)
        val setType = base.getDeclaredMethod("setType", Int::class.javaPrimitiveType)
        val time = loader.loadClass("w41.ba").getDeclaredMethod("o", String::class.java, Long::class.javaPrimitiveType)
        val serviceType = loader.loadClass("gp3.c4")
        val locator = loader.loadClass("zp0.j1").getDeclaredMethod("v", Class::class.java)
        val storage = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("Oj")
    }
    companion object {
        private const val KEY = "group_invite_details_enabled"
        private const val PROFILE_KEY = "blackearstud.profile.invite_details.v1"
        private const val MAX_PROFILE_EVENTS = 20
        private const val MAX_PROFILE_TEXT = 12_000
        private const val TTL = 30L * 24 * 60 * 60 * 1000
        private const val MAX_SEEN = 2048
        private const val MAX_COUNTERS = 512
        private const val MAX_LINKS = 512
    }
}
