package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference
import android.text.SpannableString
import android.text.Spanned
import android.view.ViewTreeObserver
import android.text.style.UnderlineSpan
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
    private val links = WeakHashMap<Any, OwnedLink>() // native span identity; weak keys, values have no Views
    private lateinit var renderer: SystemRenderer
    private val pending = ArrayList<Pending>()
    private val bound = WeakHashMap<View, Pending>() // native reuse invalidates pending candidates
    private val main = Handler(Looper.getMainLooper())
    private class Pending(val key: String, val at: Long, val generation: Long, label: View, message: Any,
                          val current: () -> Boolean) {
        val label = WeakReference(label)
        val message = WeakReference(message)
        var observer: WeakReference<ViewTreeObserver>? = null
        var renderPass: ViewTreeObserver.OnPreDrawListener? = null
        var span: WeakReference<Any>? = null
        var underline: WeakReference<UnderlineSpan>? = null
        var rendered: String? = null
        var renderedStart = -1
        var renderedEnd = -1
        var repairPass: Runnable? = null
        var repairAttempted = false
    }
    private lateinit var self: Method
    private lateinit var native: Native
    private var names: NativeNames? = null
    @Volatile private var namesContext: NamesContext? = null
    private class NamesContext(val accountHash: String, val generation: Long, database: Any) {
        val database = WeakReference(database)
    }
    private lateinit var profile: Class<*>
    private var disk: SharedPreferences? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) {
            epoch.incrementAndGet(); rules.clear(); namesContext = null
            main.post { bound.keys.toList().forEach(::clearSpans); pending.clear() }
        }
    }
    private class Entry(val at: Long, val room: String, val member: String, val digest: String) {
        val nameRequested = AtomicBoolean(false)
        @Volatile var fallbackName: String? = null
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            self = loader.loadClass("w41.z1").getDeclaredMethod("u").apply {
                check(returnType == String::class.java && Modifier.isStatic(modifiers)); isAccessible = true
            }
            native = Native(loader)
            names = runCatching { NativeNames(loader) }.onFailure { failure("names_binding", it) }.getOrNull()
            profile = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
            check(Activity::class.java.isAssignableFrom(profile))
            val record = loader.loadClass("com.tencent.mm.storage.a3")
            val base = loader.loadClass("lm.y1")
            val room = base.field("field_chatroomname", String::class.java)
            val members = base.field("field_memberlist", String::class.java)
            val data = base.field("field_roomdata", ByteArray::class.java)
            val proto = loader.loadClass("vo.a")
            val member = loader.loadClass("vo.b")
            val parse = loader.loadClass("com.tencent.mm.protobuf.f").getMethod("parseFrom", ByteArray::class.java)
            check(parse.returnType.name == "com.tencent.mm.protobuf.f")
            val memberRows = proto.field("d", java.util.LinkedList::class.java)
            val memberId = member.field("d", String::class.java)
            val memberName = member.field("e", String::class.java)
            val target = loader.loadClass("com.tencent.mm.storage.b3").getDeclaredMethod("X1", record, Boolean::class.javaPrimitiveType)
            check(target.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(target.modifiers))
            // Queue disk load before exposing event hooks, so later serial insert work follows it.
            enqueue { loadLedger() }
            // Native system content is MMNeat7extView, not TextView; retain its own touch routing.
            renderer = SystemRenderer(loader)
            handles += installClicks()
            handles += installRows()
            handles += api.hook(target).setId("blackearstud.group_monitor.room_replace").intercept { chain ->
                val result = chain.proceed() // outside inspection catch; original failures propagate once
                if (!enabled()) { epoch.incrementAndGet(); rules.clear(); namesContext = null; return@intercept result }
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
                    if (snapshot != null && GroupMonitorRules.valid(snapshot)) {
                        captureNativeNames(chain.thisObject, account, generation)
                    }
                    enqueue {
                        if (generation != epoch.get()) return@enqueue
                        for (event in rules.observe(snapshot, enabled(), System.currentTimeMillis())) {
                            if (generation != epoch.get() || !enabled() || self.invoke(null) != event.account) { rules.clear(); break }
                            insert(event, generation)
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

    private fun insert(event: GroupMonitorRules.Event, generation: Long) {
        // Resolve only when the original group nickname is not displayable, and only on this worker.
        if (!insertionCurrent(event, generation)) return
        val personalName = if (!GroupMonitorRules.usableName(event.old)) {
            lookupPersonalNameForInsert(event.member, event.account, generation)
        } else null
        // A lookup may outlive an account/enable transition; never insert its stale result.
        if (!insertionCurrent(event, generation)) return
        val prepared = if (GroupMonitorRules.usableName(personalName)) event.copy(personalName = personalName!!) else event
        val text = prepared.text()
        if (!insertionCurrent(event, generation)) return
        // One attempt only. Native insert can have succeeded before throwing: never replay it.
        try {
            val message = native.newMessage()
            native.isSend.invoke(message, 0); native.talker.invoke(message, event.room)
            native.status.invoke(message, 6); native.content.invoke(message, text)
            val time = native.time.invoke(null, event.room, System.currentTimeMillis() / 1000L) as Long
            native.created.invoke(message, time); native.type.invoke(message, 10000)
            // No reserved, source or bit flags are appropriated. Fresh message server ID is explicitly zero.
            native.server.setLong(message, 0L)
            val service = native.locator.invoke(null, native.serviceType)
            val storage = native.storage.invoke(service)
            if (!insertionCurrent(event, generation)) return
            val localId = native.insert.invoke(storage, message) as Long
            if (localId <= 0) { failure("insert_rejected", null); return }
            val key = hash(event.account) + ":" + localId
            ledger[key] = Entry(System.currentTimeMillis(), event.room, event.member, hash(text))
            main.post { completeCandidates(key) }
            persistLedger()
        } catch (error: Throwable) { failure("insert_failed_no_retry", error) }
    }

    private fun insertionCurrent(event: GroupMonitorRules.Event, generation: Long): Boolean =
        generation == epoch.get() && enabled() &&
            runCatching { self.invoke(null) as? String == event.account }.getOrDefault(false)

    private fun captureNativeNames(owner: Any?, account: String, generation: Long) {
        val binding = names ?: return
        if (!GroupMonitorRules.id(account) || GroupMonitorRules.room(account) || generation != epoch.get() || !enabled()) return
        val database = runCatching { binding.existingDatabase(owner) }
            .onFailure { failure("names_capture", it) }.getOrNull() ?: return
        val accountHash = hash(account)
        if (!runCatching { self.invoke(null) == account }.getOrDefault(false) || generation != epoch.get() || !enabled()) return
        val previous = namesContext
        if (previous?.accountHash == accountHash && previous.generation == generation && previous.database.get() === database) return
        val context = NamesContext(accountHash, generation, database)
        namesContext = context
        // Historical ledger rows may bind before the first safe native database handle exists.
        main.post {
            if (namesContextCurrent(context)) bound.values.toList().filter { it.generation == generation }.forEach(::applyOwned)
        }
    }

    private fun namesContextCurrent(context: NamesContext): Boolean =
        namesContext === context && context.generation == epoch.get() && enabled() && context.database.get() != null &&
            runCatching { hash(self.invoke(null) as? String ?: "") == context.accountHash }.getOrDefault(false)

    private fun nameContext(accountHash: String, generation: Long): NamesContext? = namesContext?.takeIf {
        it.accountHash == accountHash && it.generation == generation && namesContextCurrent(it)
    }

    private fun lookupPersonalNameForInsert(member: String, account: String, generation: Long): String? {
        if (mainThread() || !GroupMonitorRules.id(member) || GroupMonitorRules.room(member)) return null
        val context = nameContext(hash(account), generation) ?: return null
        return runCatching { readPersonalNameOnWorker(member, context) }
            .onFailure { failure("names_lookup", it) }
            .getOrNull()?.takeIf(GroupMonitorRules::usableName)
    }

    private fun requestPersonalName(key: String, currentEntry: Entry, generation: Long, accountHash: String) {
        val context = nameContext(accountHash, generation) ?: return
        if (!currentEntry.nameRequested.compareAndSet(false, true)) return
        enqueue {
            if (!nameLookupCurrent(key, currentEntry, generation, accountHash) || !namesContextCurrent(context)) return@enqueue
            val name = runCatching { readPersonalNameOnWorker(currentEntry.member, context) }
                .onFailure { failure("names_lookup", it) }.getOrNull()
                ?.takeIf(GroupMonitorRules::usableName)
            if (!nameLookupCurrent(key, currentEntry, generation, accountHash) || !namesContextCurrent(context) || name == null) return@enqueue
            main.post {
                val liveEntry = ledger[key] ?: return@post
                if (liveEntry !== currentEntry || !nameLookupCurrent(key, liveEntry, generation, accountHash) ||
                    !namesContextCurrent(context)) return@post
                liveEntry.fallbackName = name
                bound.values.toList().filter { it.key == key && it.generation == generation }.forEach { candidate ->
                    val label = candidate.label.get()
                    if (label != null && bound[label] === candidate && label.isAttachedToWindow && label.isShown &&
                        label.isEnabled && label.windowToken != null && candidate.current()) applyOwned(candidate)
                }
            }
        }
    }

    private fun nameLookupCurrent(key: String, currentEntry: Entry, generation: Long, accountHash: String): Boolean {
        if (generation != epoch.get() || !enabled() || ledger[key] !== currentEntry ||
            key.substringBefore(':') != accountHash || key.substringAfter(':').toLongOrNull()?.let { it > 0 } != true ||
            System.currentTimeMillis() - currentEntry.at !in 0..TTL) return false
        return runCatching { hash(self.invoke(null) as? String ?: "") == accountHash }.getOrDefault(false)
    }

    private fun readPersonalNameOnWorker(member: String, context: NamesContext): String? {
        if (mainThread() || !GroupMonitorRules.id(member) || GroupMonitorRules.room(member) || !namesContextCurrent(context)) return null
        val database = context.database.get() ?: return null
        val name = names?.nickname(database, member)
        return name?.takeIf { namesContextCurrent(context) && GroupMonitorRules.usableName(it) }
    }

    private data class OwnedLink(val candidate: Pending, val entry: Entry, val accountHash: String)

    private fun installClicks(): XposedInterface.HookHandle =
        api.hook(renderer.click).setId("blackearstud.group_monitor.profile_link").intercept { chain ->
            val span = chain.thisObject
            // The native handler sees every ordinary link too. Only our exact live span objects
            // are intercepted; all others keep their native return value and original exception.
            val owned = synchronized(links) { links.entries.firstOrNull { it.key === span }?.value }
                ?: return@intercept chain.proceed()
            runCatching {
                if (mainThread()) openProfile(span ?: return@runCatching, owned, chain.args.firstOrNull() as? View)
            }.onFailure { failure("profile", it) }
            null // Expired own links never fall through into native URL/contact dispatch.
        }

    private fun installRows(): XposedInterface.HookHandle =
        api.hook(renderer.bind).setId("blackearstud.group_monitor.own_system_tip").intercept { chain ->
            if (mainThread()) runCatching {
                chain.args.firstOrNull()?.takeIf { it.javaClass === renderer.holder }
                    ?.let { renderer.label.get(it) as? View }?.let(::clearSpans)
            }.onFailure { failure("cleanup", it) }
            val result = chain.proceed() // Native failure and exactly-once behavior remain authoritative.
            if (!mainThread() || !enabled()) return@intercept result
            try {
                val h = chain.args.firstOrNull()?.takeIf { it.javaClass === renderer.holder }
                    ?: return@intercept result
                val w = chain.args.getOrNull(2)?.takeIf(renderer.wrapper::isInstance)
                    ?: return@intercept result
                val d = renderer.wrapped.get(w)?.takeIf(renderer.row::isInstance) ?: return@intercept result
                val context = renderer.chatting.get(d)?.takeIf(renderer.page::isInstance) ?: return@intercept result
                if (context !== chain.args.getOrNull(1)) return@intercept result
                val msg = renderer.message.get(d)?.takeIf(native.message::isInstance) ?: return@intercept result
                if (native.typeField.getInt(msg) != 10000 || native.server.getLong(msg) != 0L ||
                    native.sendField.getInt(msg) != 0) return@intercept result
                val text = native.contentField.get(msg) as? String ?: return@intercept result
                if (!GroupMonitorRules.isMonitorText(text)) return@intercept result
                val account = self.invoke(null) as? String ?: return@intercept result
                if (!GroupMonitorRules.id(account) || GroupMonitorRules.room(account)) return@intercept result
                val id = native.localId.invoke(msg) as Long
                if (id <= 0) return@intercept result
                val r = renderer.root.get(h) as? View ?: return@intercept result
                val label = renderer.label.get(h) as? View ?: return@intercept result
                if (!renderer.content.isInstance(label) || label.id != renderer.contentId ||
                    r.tag !== h || !inside(label, r)) return@intercept result
                val ownershipKey = hash(account) + ":" + id
                val weakHolder = WeakReference(h); val weakRoot = WeakReference(r)
                val weakWrapper = WeakReference(w); val weakData = WeakReference(d)
                val weakPage = WeakReference(context); val weakMessage = WeakReference(msg)
                val weakLabel = WeakReference(label)
                val candidate = Pending(ownershipKey, System.currentTimeMillis(), epoch.get(), label, msg) {
                    runCatching {
                        val holder = weakHolder.get() ?: return@runCatching false
                        val root = weakRoot.get() ?: return@runCatching false
                        val wrapper = weakWrapper.get() ?: return@runCatching false
                        val data = weakData.get() ?: return@runCatching false
                        val page = weakPage.get() ?: return@runCatching false
                        val message = weakMessage.get() ?: return@runCatching false
                        val view = weakLabel.get() ?: return@runCatching false
                        root.tag === holder && renderer.root.get(holder) === root &&
                            renderer.label.get(holder) === view && view.id == renderer.contentId && inside(view, root) &&
                            renderer.wrapped.get(wrapper) === data && renderer.chatting.get(data) === page &&
                            renderer.message.get(data) === message &&
                            renderer.currentTalker.invoke(page) == native.talkerField.get(message)
                    }.getOrDefault(false)
                }
                bound[label] = candidate
                if (ledger.containsKey(ownershipKey)) applyOwned(candidate) else {
                    val expired = pending.filter { it.label.get() == null || System.currentTimeMillis() - it.at !in 0..10_000L }
                    expired.forEach(::removeRenderPass); pending.removeAll(expired.toSet())
                    while (pending.size >= 32) removeRenderPass(pending.removeAt(0))
                    pending.add(candidate)
                }
                scheduleRenderPass(candidate)
            } catch (error: Throwable) { failure("bind", error) }
            result
        }

    private fun inside(view: View, root: View): Boolean {
        var node: View? = view
        repeat(20) {
            val current = node ?: return false
            if (current === root) return true
            node = current.parent as? View
        }
        return false
    }
    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private fun compact(value: String) = value.filterNot { it.isWhitespace() || it == '\u00A0' }
    private fun text(label: View) = renderer.getText.invoke(label) as? CharSequence
    private fun write(label: View, value: CharSequence) {
        // Null preserves the native choice of neat versus wrapped TextView layout.
        renderer.setText.invoke(label, value, TextView.BufferType.SPANNABLE, null)
    }
    private fun visibleMatches(source: String, display: String, presentation: GroupMonitorRules.Presentation): Boolean {
        val value = compact(display)
        return value == compact(source) || value == compact(GroupMonitorRules.unescape(source)) ||
            value == compact(presentation.text)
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
            // NeatTextView.c clears its measured layout even for identical text. A setter
            // here would make onDraw skip the body while this traversal still draws timeTV.
            // Inspect only; a bounded repair must run on a later main-loop turn.
            runCatching {
                val current = candidate.label.get()
                if (current != null && System.currentTimeMillis() - candidate.at in 0..10_000L &&
                    bound[current] === candidate && !retainsDecoration(candidate, current) &&
                    ledger.containsKey(candidate.key)) scheduleRepair(candidate)
            }.onFailure { failure("render_check", it) }
            true
        }
        candidate.observer = WeakReference(tree); candidate.renderPass = pass
        tree.addOnPreDrawListener(pass)
    }
    private fun scheduleRepair(candidate: Pending) {
        if (candidate.repairAttempted || candidate.repairPass != null) return
        candidate.repairAttempted = true
        val repair = Runnable {
            candidate.repairPass = null
            val label = candidate.label.get()
            if (label != null && bound[label] === candidate && candidate.generation == epoch.get() &&
                System.currentTimeMillis() - candidate.at in 0..10_000L && label.isAttachedToWindow &&
                label.isShown && label.isEnabled && label.windowToken != null && candidate.current()) applyOwned(candidate)
        }
        candidate.repairPass = repair
        if (!main.post(repair)) candidate.repairPass = null
    }
    private fun cancelRepair(candidate: Pending) {
        candidate.repairPass?.let { main.removeCallbacks(it) }
        candidate.repairPass = null
    }
    private fun retainsDecoration(candidate: Pending, label: View): Boolean {
        val msg = candidate.message.get() ?: return false
        val own = ledger[candidate.key] ?: return false
        val source = native.contentField.get(msg) as? String ?: return false
        val presentation = GroupMonitorRules.presentation(source, own.member, own.fallbackName) ?: return false
        return candidate.rendered == presentation.text && candidate.renderedStart == presentation.idStart &&
            candidate.renderedEnd == presentation.idEnd && retainsKnownDisplay(candidate, label)
    }
    /** Only the exact previous text and both of our live span identities can authorize an upgrade. */
    private fun retainsKnownDisplay(candidate: Pending, label: View): Boolean {
        val rendered = candidate.rendered ?: return false
        val span = candidate.span?.get() ?: return false
        val underline = candidate.underline?.get() ?: return false
        val retained = text(label) as? Spanned ?: return false
        if (candidate.renderedStart < 0 || candidate.renderedEnd <= candidate.renderedStart ||
            candidate.renderedEnd > rendered.length) return false
        return retained.toString() == rendered &&
            retained.getSpanStart(span) == candidate.renderedStart && retained.getSpanEnd(span) == candidate.renderedEnd &&
            retained.getSpanStart(underline) == candidate.renderedStart && retained.getSpanEnd(underline) == candidate.renderedEnd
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
            native.contentField.get(msg)?.let { it is String && GroupMonitorRules.isMonitorText(it) && own.digest == hash(it) } == true

    private fun applyOwned(candidate: Pending) {
        try {
            val label = candidate.label.get() ?: return
            val msg = candidate.message.get() ?: return
            val own = ledger[candidate.key] ?: return
            val accountHash = hash(self.invoke(null) as? String ?: "")
            if (bound[label] !== candidate || candidate.generation != epoch.get() || !candidate.current() ||
                !owns(msg, candidate.key, own, accountHash)) return
            val source = native.contentField.get(msg) as? String ?: return
            val presentation = GroupMonitorRules.presentation(source, own.member, own.fallbackName) ?: return
            if (GroupMonitorRules.needsPersonalName(source, own.member)) {
                requestPersonalName(candidate.key, own, candidate.generation, accountHash)
            }
            val displayed = text(label)?.toString() ?: return
            if ((!visibleMatches(source, displayed, presentation) && !retainsKnownDisplay(candidate, label)) ||
                retainsDecoration(candidate, label)) return
            val span = renderer.spanConstructor.newInstance()
            renderer.spanColor.invoke(span, 0xFF397CC6.toInt(), 0)
            val underline = UnderlineSpan()
            val styled = SpannableString(presentation.text)
            styled.setSpan(span, presentation.idStart, presentation.idEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            styled.setSpan(underline, presentation.idStart, presentation.idEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            // Keep a weak identity tombstone for replaced spans: a delayed native click on
            // the old object must be rejected here, never fall through to another native action.
            candidate.span = WeakReference(span); candidate.underline = WeakReference(underline)
            candidate.rendered = presentation.text
            candidate.renderedStart = presentation.idStart; candidate.renderedEnd = presentation.idEnd
            synchronized(links) { links[span] = OwnedLink(candidate, own, accountHash) }
            write(label, styled)
            val retained = text(label) as? Spanned
            if (retained == null || retained.toString() != presentation.text ||
                retained.getSpanStart(span) != presentation.idStart || retained.getSpanEnd(span) != presentation.idEnd ||
                retained.getSpanStart(underline) != presentation.idStart || retained.getSpanEnd(underline) != presentation.idEnd) {
                candidate.span = null // Keep only an inert weak identity tombstone; never retry a click.
                failure("span_not_retained", null)
            }
        } catch (error: Throwable) { failure("confirmed_bind", error) }
    }

    private fun openProfile(span: Any, link: OwnedLink, widget: View?) {
        val candidate = link.candidate
        val label = candidate.label.get() ?: return
        val msg = candidate.message.get() ?: return
        if (widget == null || candidate.span?.get() !== span || bound[label] !== candidate ||
            candidate.generation != epoch.get() || !candidate.current() || !label.isAttachedToWindow ||
            !label.isShown || !label.isEnabled || label.windowToken == null ||
            hash(self.invoke(null) as? String ?: "") != link.accountHash ||
            !owns(msg, candidate.key, link.entry, link.accountHash)) return
        val source = native.contentField.get(msg) as? String ?: return
        val presentation = GroupMonitorRules.presentation(source, link.entry.member, link.entry.fallbackName) ?: return
        val displayed = text(label) as? Spanned ?: return
        if (candidate.rendered != presentation.text || displayed.toString() != candidate.rendered ||
            displayed.getSpanStart(span) != presentation.idStart || displayed.getSpanEnd(span) != presentation.idEnd) return
        if (widget !== label) {
            // In native fallback mode y0 dispatches the internal detached TextView proxy.
            // It must be this exact label's proxy, not any other TextView carrying copied spans.
            val wrapped = renderer.wrappedText.invoke(label) as? TextView ?: return
            val proxyText = wrapped.text as? Spanned ?: return
            if (widget !== wrapped || proxyText.toString() != candidate.rendered ||
                proxyText.getSpanStart(span) != presentation.idStart || proxyText.getSpanEnd(span) != presentation.idEnd) return
        }
        var context: Context? = label.context
        repeat(12) {
            val current = context
            if (current is Activity) {
                if (!current.isFinishing && !current.isDestroyed && current.hasWindowFocus()) {
                    current.startActivity(Intent(current, profile)
                        .putExtra("Contact_User", link.entry.member)
                        .putExtra("Contact_ChatRoomId", link.entry.room)
                        .putExtra("Contact_Scene", 14)
                        .putExtra("Contact_RoomMember", true)
                        .putExtra("room_name", link.entry.room)
                        .putExtra("CONTACT_INFO_UI_SOURCE", 8))
                }
                return
            }
            context = (current as? ContextWrapper)?.baseContext
        }
    }

    private fun clearSpans(label: View) {
        val candidate = bound.remove(label) ?: return
        removeRenderPass(candidate); cancelRepair(candidate); pending.remove(candidate)
        val span = candidate.span?.get()
        val underline = candidate.underline?.get()
        // Weak registry tombstones remain until their native span object is collected.
        if (!renderer.content.isInstance(label)) return
        val value = text(label) as? Spanned ?: return
        val clean = SpannableString(value)
        var changed = false
        if (span != null && value.getSpans(0, value.length, Any::class.java).any { it === span }) {
            clean.removeSpan(span); changed = true
        }
        if (underline != null && value.getSpans(0, value.length, Any::class.java).any { it === underline }) {
            clean.removeSpan(underline); changed = true
        }
        if (changed) write(label, clean)
    }

    private class SystemRenderer(loader: ClassLoader) {
        val holder = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.tn")
        private val holderBase = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
        private val neat = loader.loadClass("com.tencent.neattextview.textview.view.NeatTextView")
        val content = loader.loadClass("com.tencent.mm.ui.widget.MMNeat7extView")
        val contentId = 0x7f0a0f7e
        val label = holder.getDeclaredField("b").apply { check(type === neat); isAccessible = true }
        val root = holder.getDeclaredField("c").apply { check(type === View::class.java); isAccessible = true }
        val wrapper = loader.loadClass("qm5.d")
        val wrapped = wrapper.getDeclaredField("d").apply { isAccessible = true }
        val row = loader.loadClass("xn5.a")
        val message = row.getDeclaredField("b").apply { isAccessible = true }
        val page = loader.loadClass("wk5.d")
        val chatting = row.getDeclaredField("a").apply { check(type === page); isAccessible = true }
        val currentTalker = page.getDeclaredMethod("x").apply { check(returnType === String::class.java); isAccessible = true }
        val bind = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.rn")
            .getDeclaredMethod("n", holderBase, page, wrapper, String::class.java).apply {
                check(returnType === Void.TYPE && !Modifier.isStatic(modifiers)); isAccessible = true
            }
        val getText = neat.getDeclaredMethod("a").apply { check(returnType === CharSequence::class.java); isAccessible = true }
        val setText = content.getMethod("c", CharSequence::class.java, TextView.BufferType::class.java,
            java.lang.Boolean::class.java).apply { check(returnType === Void.TYPE); isAccessible = true }
        val wrappedText = neat.getDeclaredMethod("getWrappedTextView").apply { check(returnType === TextView::class.java); isAccessible = true }
        private val span = loader.loadClass("com.tencent.mm.pluginsdk.ui.span.z0")
        val spanConstructor = span.getConstructor()
        val spanColor = span.getDeclaredMethod("setColor", Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType).apply { check(returnType === Void.TYPE); isAccessible = true }
        val click = span.getDeclaredMethod("onClick", View::class.java).apply {
            check(returnType === Void.TYPE && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        init {
            check(holderBase.isAssignableFrom(holder) && View::class.java.isAssignableFrom(neat) && neat.isAssignableFrom(content))
            check(android.text.style.ClickableSpan::class.java.isAssignableFrom(span))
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
    /** Existing room storage already holds the account DB; never call a getter that can initialize storage. */
    private inner class NativeNames(loader: ClassLoader) {
        private val roomStorage = loader.loadClass("com.tencent.mm.storage.b3")
        private val databaseType = loader.loadClass("gg5.k0")
        private val database = roomStorage.getDeclaredField("d").apply {
            check(type === databaseType && Modifier.isFinal(modifiers) && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        private val query = databaseType.getMethod("B", String::class.java, Array<String>::class.java).apply {
            check(Cursor::class.java.isAssignableFrom(returnType) && !Modifier.isStatic(modifiers))
        }
        private fun knownDatabase(value: Any): Boolean = databaseType.isInstance(value) &&
            value.javaClass.name in setOf("ai5.d0", "ai5.b0")
        fun existingDatabase(owner: Any?): Any? = owner?.takeIf(roomStorage::isInstance)
            ?.let { database.get(it) }?.takeIf(::knownDatabase)
        fun nickname(db: Any, member: String): String? {
            check(!mainThread())
            if (!knownDatabase(db) || !GroupMonitorRules.id(member) || GroupMonitorRules.room(member)) return null
            val cursor = query.invoke(db, "SELECT username,nickname FROM rcontact WHERE username=? LIMIT 2", arrayOf(member)) as? Cursor ?: return null
            try {
                val username = cursor.getColumnIndexOrThrow("username")
                val nickname = cursor.getColumnIndexOrThrow("nickname")
                if (!cursor.moveToNext() || cursor.getType(username) != Cursor.FIELD_TYPE_STRING ||
                    cursor.getString(username) != member || cursor.getType(nickname) != Cursor.FIELD_TYPE_STRING) return null
                val value = cursor.getString(nickname)
                if (cursor.moveToNext()) return null // Ambiguous rows never choose a display identity.
                return value?.takeIf(GroupMonitorRules::usableName)
            } finally { cursor.close() }
        }
    }
    private class Native(loader: ClassLoader) {
        val message = loader.loadClass("com.tencent.mm.storage.f9")
        private val base = loader.loadClass("lm.d8")
        val newMessage = message.getConstructor()
        fun newMessage(): Any = newMessage.newInstance()
        val isSend = base.getDeclaredMethod("j1", Int::class.javaPrimitiveType)
        val talker = base.getDeclaredMethod("t1", String::class.java)
        val status = message.getDeclaredMethod("s1", Int::class.javaPrimitiveType)
        val content = message.getDeclaredMethod("a1", String::class.java)
        val created = base.getDeclaredMethod("d1", Long::class.javaPrimitiveType)
        val type = base.getDeclaredMethod("setType", Int::class.javaPrimitiveType)
        val localId = base.getDeclaredMethod("getMsgId")
        val time = loader.loadClass("w41.ba").getDeclaredMethod("o", String::class.java, Long::class.javaPrimitiveType)
        val serviceType = loader.loadClass("gp3.c4")
        val locator = loader.loadClass("zp0.j1").getDeclaredMethod("v", Class::class.java)
        val storage = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("Oj")
        val insert = loader.loadClass("com.tencent.mm.storage.g9").getDeclaredMethod("Zb", message)
        val server: Field = base.getDeclaredField("field_msgSvrId").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
        val typeField: Field = base.getDeclaredField("field_type").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val sendField: Field = base.getDeclaredField("field_isSend").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val talkerField: Field = base.getDeclaredField("field_talker").apply { check(type == String::class.java); isAccessible = true }
        val contentField: Field = base.getDeclaredField("field_content").apply { check(type == String::class.java); isAccessible = true }
        init {
            check(insert.returnType == Long::class.javaPrimitiveType && storage.returnType.name == "com.tencent.mm.storage.g9")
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
