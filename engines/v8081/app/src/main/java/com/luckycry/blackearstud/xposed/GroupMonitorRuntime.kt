package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.view.ViewTreeObserver
import android.text.method.LinkMovementMethod
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.luckycry.blackearstud.core.GroupMonitorRules
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Official 8.0.80/3220 main-process ABI. Only local type10000 inserts, never a send API. */
internal class GroupMonitorRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val epoch = AtomicLong()
    private val rules = GroupMonitorRules()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val executor = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "BlackEarStud-group-monitor").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val ledger = ConcurrentHashMap<String, Entry>()
    private data class Decoration(val movement: MovementMethod?, val linksClickable: Boolean)
    private val movement = WeakHashMap<TextView, Decoration>() // main-thread only, values never capture Views
    private val pending = ArrayList<Pending>()
    private val bound = WeakHashMap<TextView, Pending>() // native reuse invalidates pending candidates
    private val main = Handler(Looper.getMainLooper())
    private class Pending(val key: String, val at: Long, val generation: Long, label: TextView, message: Any,
                          val current: () -> Boolean) {
        val label = WeakReference(label)
        val message = WeakReference(message)
        var observer: WeakReference<ViewTreeObserver>? = null
        var renderPass: ViewTreeObserver.OnPreDrawListener? = null
    }
    private lateinit var self: Method
    private lateinit var native: Native
    private lateinit var profile: Class<*>
    private var disk: SharedPreferences? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) {
            epoch.incrementAndGet(); rules.clear()
            main.post { bound.keys.toList().forEach(::clearSpans); pending.clear() }
        }
    }
    private data class Entry(val at: Long, val room: String, val member: String, val digest: String)

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            self = loader.loadClass("o61.z1").getDeclaredMethod("u").apply {
                check(returnType == String::class.java && Modifier.isStatic(modifiers)); isAccessible = true
            }
            native = Native(loader)
            profile = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
            check(Activity::class.java.isAssignableFrom(profile))
            val record = loader.loadClass("com.tencent.mm.storage.b3")
            val base = loader.loadClass("tm.y1")
            val room = base.field("field_chatroomname", String::class.java)
            val members = base.field("field_memberlist", String::class.java)
            val data = base.field("field_roomdata", ByteArray::class.java)
            val proto = loader.loadClass("dp.a")
            val member = loader.loadClass("dp.b")
            val parse = loader.loadClass("com.tencent.mm.protobuf.f").getMethod("parseFrom", ByteArray::class.java)
            check(parse.returnType.name == "com.tencent.mm.protobuf.f")
            val memberRows = proto.field("d", java.util.LinkedList::class.java)
            val memberId = member.field("d", String::class.java)
            val memberName = member.field("e", String::class.java)
            val target = loader.loadClass("com.tencent.mm.storage.c3").getDeclaredMethod("n2", record, Boolean::class.javaPrimitiveType)
            check(target.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(target.modifiers))
            // Queue disk load before exposing event hooks, so later serial insert work follows it.
            enqueue { loadLedger() }
            // Installing the narrow renderer first prevents creating permanently inert blue labels.
            handles += installRows(loader)
            handles += api.hook(target).setId("blackearstud.group_monitor.room_replace").intercept { chain ->
                val result = chain.proceed() // outside inspection catch; original failures propagate once
                if (!enabled()) { epoch.incrementAndGet(); rules.clear(); return@intercept result }
                if (result != true) return@intercept result
                try {
                    val row = chain.args.getOrNull(0)
                    val account = self.invoke(null) as? String ?: ""
                    val group = if (row != null && record.isInstance(row)) room.get(row) as? String else null
                    val raw = row?.let { members.get(it) as? String }
                    val bytes = row?.let { data.get(it) as? ByteArray }
                    val ids = raw?.takeIf { it.length <= 1_500_000 }?.split(';').orEmpty()
                    val snapshot = if (group != null && GroupMonitorRules.room(group) && bytes != null && bytes.size in 1..2_000_000 &&
                        ids.size in 2..GroupMonitorRules.MAX_MEMBERS && ids.size == ids.toSet().size) {
                        // Parse a private object; do not call mutating getters on the native stored row.
                        val parsed = parse.invoke(proto.getConstructor().newInstance(), bytes.copyOf())
                        val entries = memberRows.get(parsed) as? List<*> ?: emptyList<Any>()
                        val names = LinkedHashMap<String, String>()
                        var valid = entries.size == ids.size
                        for (item in entries) {
                            if (item == null || !member.isInstance(item)) { valid = false; break }
                            val id = memberId.get(item) as? String ?: ""
                            val name = memberName.get(item) as? String ?: ""
                            if (names.put(id, name) != null) { valid = false; break }
                        }
                        if (valid && names.keys == ids.toSet()) GroupMonitorRules.Snapshot(account, group, names) else null
                    } else null
                    val generation = epoch.get()
                    enqueue {
                        if (generation != epoch.get()) return@enqueue
                        for (event in rules.observe(snapshot, enabled(), System.currentTimeMillis())) {
                            if (generation != epoch.get() || !enabled() || self.invoke(null) != event.account) { rules.clear(); break }
                            insert(event)
                        }
                    }
                } catch (error: Throwable) { rules.clear(); failure("snapshot", error) }
                result
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            safeReport("group_monitor.installed.local_only", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
    }

    private fun insert(event: GroupMonitorRules.Event) {
        // One attempt only. Native insert can have succeeded before throwing: never replay it.
        try {
            val text = event.text()
            val message = native.newMessage()
            native.isSend.invoke(message, 0); native.talker.invoke(message, event.room)
            native.status.invoke(message, 6); native.content.invoke(message, text)
            val time = native.time.invoke(null, event.room, System.currentTimeMillis() / 1000L) as Long
            native.created.invoke(message, time); native.type.invoke(message, 10000)
            // No reserved, source or bit flags are appropriated. Fresh message server ID is explicitly zero.
            native.server.setLong(message, 0L)
            val service = native.locator.invoke(null, native.serviceType)
            val storage = native.storage.invoke(service)
            val localId = native.insert.invoke(storage, message) as Long
            if (localId <= 0) { failure("insert_rejected", null); return }
            val key = hash(event.account) + ":" + localId
            ledger[key] = Entry(System.currentTimeMillis(), event.room, event.member, hash(text))
            main.post { completeCandidates(key) }
            persistLedger()
        } catch (error: Throwable) { failure("insert_failed_no_retry", error) }
    }

    private fun installRows(loader: ClassLoader): XposedInterface.HookHandle {
        val item = loader.loadClass("androidx.recyclerview.widget.k3").getDeclaredField("itemView").apply { isAccessible = true }
        val holder = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
        val convert = holder.getDeclaredField("convertView").apply { isAccessible = true }
        val wrapper = loader.loadClass("nr5.d")
        val wrapped = wrapper.getDeclaredField("d").apply { isAccessible = true }
        val nativeRow = loader.loadClass("us5.a")
        val message = nativeRow.getDeclaredField("b").apply { isAccessible = true }
        val chatting = nativeRow.getDeclaredField("a").apply { check(type.name == "sp5.d"); isAccessible = true }
        val currentTalker = loader.loadClass("sp5.d").getDeclaredMethod("x").apply { check(returnType == String::class.java); isAccessible = true }
        val bind = loader.loadClass("kr5.g").getDeclaredMethod("h", loader.loadClass("p16.s0"), loader.loadClass("p16.c"),
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java)
        check(bind.returnType == Void.TYPE)
        fun root(args: List<Any?>): View? = runCatching {
            val outer = item.get(args.getOrNull(0)) as? View
            outer?.tag?.takeIf(holder::isInstance)?.let { convert.get(it) as? View }
        }.getOrNull()
        return api.hook(bind).setId("blackearstud.group_monitor.own_system_tip").intercept { chain ->
            // Shared row binding, but no global TextView setter and no modification of any non-owned message.
            runCatching { root(chain.args)?.let(::clearSpans) }.onFailure { failure("cleanup", it) }
            val result = chain.proceed()
            if (!enabled()) return@intercept result
            try {
                val data = chain.args.getOrNull(1)?.takeIf(wrapper::isInstance)?.let(wrapped::get)
                val msg = data?.let(message::get) ?: return@intercept result
                if (!native.message.isInstance(msg) || native.typeField.getInt(msg) != 10000 ||
                    native.server.getLong(msg) != 0L || native.sendField.getInt(msg) != 0) return@intercept result
                val text = native.contentField.get(msg) as? String ?: return@intercept result
                if (!text.startsWith(GroupMonitorRules.PREFIX)) return@intercept result
                val account = self.invoke(null) as? String ?: return@intercept result
                val id = native.localId.invoke(msg) as Long
                val ownershipKey = hash(account) + ":" + id
                val row = root(chain.args) ?: return@intercept result
                val label = findOwnedLabel(row, text, ledger[ownershipKey]?.member) ?: return@intercept result
                if (id <= 0) return@intercept result
                val outer = item.get(chain.args.getOrNull(0)) as? View ?: return@intercept result
                val holderValue = outer.tag?.takeIf(holder::isInstance) ?: return@intercept result
                val wrapperValue = chain.args.getOrNull(1)?.takeIf(wrapper::isInstance) ?: return@intercept result
                val weakOuter = WeakReference(outer); val weakHolder = WeakReference(holderValue)
                val weakRow = WeakReference(row); val weakWrapper = WeakReference(wrapperValue)
                val chattingValue = chatting.get(data) ?: return@intercept result
                val weakChatting = WeakReference(chattingValue)
                val weakMessage = WeakReference(msg); val weakData = WeakReference(data); val weakLabel = WeakReference(label)
                val generation = epoch.get()
                val candidate = Pending(ownershipKey, System.currentTimeMillis(), generation, label, msg) {
                    runCatching {
                        val o = weakOuter.get() ?: return@runCatching false
                        val h = weakHolder.get() ?: return@runCatching false
                        val r = weakRow.get() ?: return@runCatching false
                        val w = weakWrapper.get() ?: return@runCatching false
                        val m = weakMessage.get() ?: return@runCatching false
                        val l = weakLabel.get() ?: return@runCatching false
                        val d = weakData.get() ?: return@runCatching false
                        val context = weakChatting.get() ?: return@runCatching false
                        o.tag === h && convert.get(h) === r && wrapped.get(w) === d && chatting.get(d) === context &&
                            message.get(d) === m && currentTalker.invoke(context) == native.talkerField.get(m) &&
                            textViews(r).any { it === l }
                    }.getOrDefault(false)
                }
                bound[label] = candidate
                if (ledger.containsKey(ownershipKey)) applyOwned(candidate)
                else {
                    // A synchronous insert notification or the first render after process start can
                    // precede the insert ID confirmation / private ledger load. Until then keep plain.
                    pending.removeAll { it.label.get() == null || System.currentTimeMillis() - it.at !in 0..10_000L }
                    while (pending.size >= 32) pending.removeAt(0)
                    pending.add(candidate)
                }
                scheduleRenderPass(candidate)
            } catch (error: Throwable) { failure("bind", error) }
            result
        }
    }

    /**
     * Native message binders may normalize XML entities, trim the prefix space, or replace the
     * TextView text while constructing the system-tip row.  Exact full-string lookup therefore
     * misses an owned row.  We still fail closed: the candidate must be uniquely identifiable by
     * the exact owned prefix, member-ID anchor and event shape; a prefix alone is never trusted.
     */
    private data class DisplayAnchor(val member: String, val start: Int, val end: Int)

    private fun compact(value: String): String = buildString(value.length) {
        for (ch in value) if (!ch.isWhitespace() && ch != '\u00A0') append(ch)
    }
    private fun unescape(value: String): String = value.replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    /** Anchor the explicit ID adjacent to the generated event suffix, never an ID-like nickname. */
    private fun anchor(value: String, expected: String? = null): DisplayAnchor? {
        if (!compact(value).startsWith(compact(GroupMonitorRules.PREFIX))) return null
        val matches = Regex("（([A-Za-z0-9_@.\\-]{1,256})）").findAll(value).filter { match ->
            val id = match.groupValues[1]
            if (!GroupMonitorRules.id(id) || GroupMonitorRules.room(id) || (expected != null && expected != id)) return@filter false
            val tail = compact(value.substring(match.range.last + 1))
            tail == "已离开群聊" || (tail.startsWith("将群昵称由“") && tail.contains("”改为“") && tail.endsWith("”"))
        }.toList()
        val selected = matches.singleOrNull() ?: return null
        return DisplayAnchor(selected.groupValues[1], selected.range.first + 1, selected.range.last)
    }

    private fun displayAnchor(source: String, displayed: String, expected: String): DisplayAnchor? {
        if (!source.startsWith(GroupMonitorRules.PREFIX) || anchor(source, expected) == null) return null
        // Only known formatting changes are accepted; prefix + an ID is not an ownership proof.
        val normalized = compact(displayed)
        if (normalized != compact(source) && normalized != compact(unescape(source))) return null
        return anchor(displayed, expected)
    }
    private fun findOwnedLabel(root: View, source: String, member: String?): TextView? {
        val id = member ?: anchor(source)?.member ?: return null
        return textViews(root).filter { displayAnchor(source, it.text.toString(), id) != null }.singleOrNull()
    }

    private fun completeCandidates(key: String? = null) {
        val ready = pending.filter { (key == null || it.key == key) && ledger.containsKey(it.key) }.toList()
        pending.removeAll(ready.toSet())
        ready.forEach { if (System.currentTimeMillis() - it.at in 0..10_000L) applyOwned(it) }
    }

    private fun scheduleRenderPass(candidate: Pending) {
        val label = candidate.label.get() ?: return
        val tree = label.viewTreeObserver.takeIf { it.isAlive } ?: return
        val pass = ViewTreeObserver.OnPreDrawListener {
            removeRenderPass(candidate)
            // One bounded presentation pass only. Native rendering may replace text or movement
            // after the shared binder. Recheck ownership and binding, never invoke an action here.
            if (System.currentTimeMillis() - candidate.at in 0..10_000L) applyOwned(candidate)
            true
        }
        candidate.observer = WeakReference(tree); candidate.renderPass = pass
        tree.addOnPreDrawListener(pass)
    }
    private fun removeRenderPass(candidate: Pending) {
        val pass = candidate.renderPass ?: return
        candidate.renderPass = null
        candidate.observer?.get()?.takeIf { it.isAlive }?.let { runCatching { it.removeOnPreDrawListener(pass) } }
        candidate.observer = null
    }

    private fun owns(msg: Any, key: String, own: Entry, accountHash: String): Boolean =
        enabled() && ledger[key] === own && key == "$accountHash:${native.localId.invoke(msg)}" &&
            native.typeField.getInt(msg) == 10000 && native.server.getLong(msg) == 0L && native.sendField.getInt(msg) == 0 &&
            System.currentTimeMillis() - own.at in 0..TTL && own.room == native.talkerField.get(msg) &&
            native.contentField.get(msg)?.let { it is String && it.startsWith(GroupMonitorRules.PREFIX) && own.digest == hash(it) } == true

    private fun applyOwned(candidate: Pending) {
        try {
            val label = candidate.label.get() ?: return
            val msg = candidate.message.get() ?: return
            val own = ledger[candidate.key] ?: return
            val accountHash = hash(self.invoke(null) as? String ?: "")
            if (bound[label] !== candidate || candidate.generation != epoch.get() || !candidate.current() ||
                !owns(msg, candidate.key, own, accountHash)) return
            val text = native.contentField.get(msg) as? String ?: return
            val displayed = label.text.toString()
            val target = displayAnchor(text, displayed, own.member) ?: return
            val styled = SpannableString(label.text)
            styled.getSpans(0, styled.length, MemberSpan::class.java).forEach(styled::removeSpan)
            val ranges = ArrayList<Pair<Int, Int>>()
            ranges.add(target.start to target.end)
            // With no group nickname, Event.text() visibly repeats the same ID as its leading
            // display name. Make both visible ID copies actionable, but never ID-like substrings
            // in somebody's nickname or another member's text.
            val prefixEnd = displayed.indexOf(']') + 1
            val leading = displayed.substring(prefixEnd, target.start - 1)
            if (prefixEnd > 0 && leading.trim { it.isWhitespace() || it == '\u00A0' } == own.member) {
                val start = displayed.indexOf(own.member, prefixEnd)
                if (start in prefixEnd until target.start - 1) ranges.add(start to start + own.member.length)
            }
            for ((start, end) in ranges) styled.setSpan(MemberSpan(accountHash, candidate, own, displayed), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (!movement.containsKey(label)) movement[label] = Decoration(label.movementMethod, label.linksClickable)
            label.setText(styled, TextView.BufferType.SPANNABLE)
            label.linksClickable = true
            label.movementMethod = LinkMovementMethod.getInstance()
        } catch (error: Throwable) { failure("confirmed_bind", error) }
    }

    private inner class MemberSpan(private val accountHash: String, private val candidate: Pending,
                                   private val entry: Entry, private val displayed: String) : ClickableSpan() {
        override fun updateDrawState(paint: TextPaint) {
            paint.color = 0xFF397CC6.toInt(); paint.isUnderlineText = true
        }
        override fun onClick(widget: View) {
            val label = widget as? TextView ?: return
            val msg = candidate.message.get() ?: return
            if (candidate.label.get() !== label || bound[label] !== candidate || candidate.generation != epoch.get() ||
                !candidate.current() || !label.isAttachedToWindow || !label.isShown || !label.isEnabled || label.windowToken == null ||
                label.text.toString() != displayed || (label.text as? Spanned)?.getSpans(0, label.text.length, MemberSpan::class.java)?.none { it === this } != false ||
                runCatching { hash(self.invoke(null) as? String ?: "") != accountHash || !owns(msg, candidate.key, entry, accountHash) }.getOrDefault(true)) return
            var context: Context? = widget.context
            repeat(12) {
                val current = context
                if (current is Activity) {
                    if (!current.isFinishing && !current.isDestroyed && current.hasWindowFocus()) runCatching {
                        current.startActivity(Intent(current, profile).putExtra("Contact_User", entry.member).putExtra("Contact_ChatRoomId", entry.room))
                    }.onFailure { failure("profile", it) }
                    return
                }
                context = (current as? ContextWrapper)?.baseContext
            }
        }
    }
    private fun textViews(root: View): List<TextView> {
        val result = ArrayList<TextView>(); val queue = java.util.ArrayDeque<View>(); queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 160) {
            val view = queue.removeFirst()
            if (view is TextView) result.add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount.coerceAtMost(80)) queue.add(view.getChildAt(i))
        }
        return result
    }
    private fun clearSpans(root: View) {
        for (view in textViews(root)) {
            bound.remove(view)?.let { removeRenderPass(it); pending.remove(it) }
            if (!movement.containsKey(view)) continue
            val original = movement.remove(view) ?: continue
            val text = view.text
            if (text is Spanned && text.getSpans(0, text.length, MemberSpan::class.java).isNotEmpty()) {
                val clean = SpannableString(text)
                clean.getSpans(0, clean.length, MemberSpan::class.java).forEach(clean::removeSpan)
                view.setText(clean, TextView.BufferType.SPANNABLE)
            }
            if (view.movementMethod === LinkMovementMethod.getInstance()) view.movementMethod = original.movement
            view.linksClickable = original.linksClickable
        }
    }
    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun enqueue(action: () -> Unit) {
        try { executor.execute { try { action() } catch (error: Throwable) { rules.clear(); failure("worker", error) } } }
        catch (error: java.util.concurrent.RejectedExecutionException) { epoch.incrementAndGet(); rules.clear(); failure("queue_full", error) }
    }
    private fun loadLedger() {
        try {
            disk = host.getSharedPreferences("blackearstud.group_monitor.links.v1", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            for ((key, raw) in disk!!.all.entries.take(MAX_LINKS)) {
                val pieces = (raw as? String)?.split('|') ?: continue
                if (pieces.size != 4 || !key.matches(Regex("[a-f0-9]{64}:[1-9][0-9]*"))) continue
                val at = pieces[0].toLongOrNull() ?: continue
                if (now - at !in 0..TTL || !GroupMonitorRules.room(pieces[1]) || !GroupMonitorRules.id(pieces[2]) ||
                    !pieces[3].matches(Regex("[a-f0-9]{64}"))) continue
                ledger[key] = Entry(at, pieces[1], pieces[2], pieces[3])
            }
            // A row can bind before this serial worker finishes reading the private ledger.
            // Confirmed persisted ownership must release those candidates just like a new insert.
            main.post { completeCandidates() }
        } catch (error: Throwable) { failure("links_read", error) }
    }
    private fun persistLedger() {
        val now = System.currentTimeMillis()
        ledger.entries.removeIf { now - it.value.at !in 0..TTL }
        while (ledger.size > MAX_LINKS) ledger.entries.minByOrNull { it.value.at }?.let { ledger.remove(it.key) }
        try {
            val prefs = disk ?: host.getSharedPreferences("blackearstud.group_monitor.links.v1", Context.MODE_PRIVATE).also { disk = it }
            val edit = prefs.edit().clear()
            ledger.forEach { (key, entry) -> edit.putString(key, "${entry.at}|${entry.room}|${entry.member}|${entry.digest}") }
            if (!edit.commit()) failure("links_commit_no_retry", null)
        } catch (error: Throwable) { failure("links_commit_no_retry", error) }
    }
    private fun failure(stage: String, error: Throwable?) {
        if (warned.add(stage)) safeReport("group_monitor.$stage", error?.let { IllegalStateException(it.javaClass.name) })
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }
    private fun Class<*>.field(name: String, expected: Class<*>) = getDeclaredField(name).apply { check(type == expected); isAccessible = true }
    private class Native(loader: ClassLoader) {
        val message = loader.loadClass("com.tencent.mm.storage.i9")
        private val base = loader.loadClass("tm.d8")
        val newMessage = message.getConstructor()
        fun newMessage(): Any = newMessage.newInstance()
        val isSend = base.getDeclaredMethod("i1", Int::class.javaPrimitiveType)
        val talker = base.getDeclaredMethod("r1", String::class.java)
        val status = message.getDeclaredMethod("q1", Int::class.javaPrimitiveType)
        val content = message.getDeclaredMethod("Y0", String::class.java)
        val created = base.getDeclaredMethod("a1", Long::class.javaPrimitiveType)
        val type = base.getDeclaredMethod("setType", Int::class.javaPrimitiveType)
        val localId = base.getDeclaredMethod("getMsgId")
        val time = loader.loadClass("o61.ba").getDeclaredMethod("p", String::class.java, Long::class.javaPrimitiveType)
        val serviceType = loader.loadClass("gt3.c4")
        val locator = loader.loadClass("jr0.i1").getDeclaredMethod("v", Class::class.java)
        val storage = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("hk")
        val insert = loader.loadClass("com.tencent.mm.storage.j9").getDeclaredMethod("Dc", message)
        val server: Field = base.getDeclaredField("field_msgSvrId").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
        val typeField: Field = base.getDeclaredField("field_type").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val sendField: Field = base.getDeclaredField("field_isSend").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val talkerField: Field = base.getDeclaredField("field_talker").apply { check(type == String::class.java); isAccessible = true }
        val contentField: Field = base.getDeclaredField("field_content").apply { check(type == String::class.java); isAccessible = true }
        init {
            check(insert.returnType == Long::class.javaPrimitiveType && storage.returnType.name == "com.tencent.mm.storage.j9")
            check(Modifier.isStatic(time.modifiers) && time.returnType == Long::class.javaPrimitiveType)
            check(Modifier.isStatic(locator.modifiers) && localId.returnType == Long::class.javaPrimitiveType)
            listOf(isSend, talker, status, content, created, type).forEach { check(it.returnType == Void.TYPE); it.isAccessible = true }
        }
    }
    companion object {
        private const val KEY = "group_member_monitor_enabled"
        private const val TTL = 30L * 24 * 60 * 60 * 1000
        private const val MAX_LINKS = 512
        private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
