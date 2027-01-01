package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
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
    private val prefs: SharedPreferences?,
    private val invitationLookupForTest: ((String, String) -> Rules.RoomMember?)? = null,
    private val hiddenInviter: (String) -> Boolean = { false },
    private val report: (String, Throwable?) -> Unit) {
    private val installed = AtomicBoolean(false)
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val generation = AtomicLong()
    private val enabledAt = AtomicLong(System.currentTimeMillis())
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(32),
        { r -> Thread(r, "BlackEarStud-invite-details").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val seen = LinkedHashMap<String, Long>() // worker only
    private val totals = LinkedHashMap<String, Pair<Long, Long>>() // worker only: time, observed invitation occurrences
    @Volatile private var totalsSnapshot: Map<String, Pair<Long, Long>> = emptyMap()
    private val links = ConcurrentHashMap<String, Link>()
    // Main thread only. The worker never owns a screen, a Preference or its Activity.
    private val profilePages = WeakHashMap<Activity, ProfileBinding>()
    @Volatile private var profileRenderer: ((Activity) -> Unit)? = null
    private val movements = WeakHashMap<TextView, MovementMethod?>() // main only
    private val pending = WeakHashMap<TextView, Pending>() // weak views/messages, main only
    private data class Link(val at: Long, val room: String, val ids: List<String>, val digest: String)
    private data class Pending(val key: String, val at: Long, val message: WeakReference<Any>)
    private data class InviterResult(val label: String, val wxId: String? = null, val retry: Boolean = false)
    private class ProfileBinding(val account: String?, val target: Pair<String, String>, val token: Long,
                                 screen: Any, row: Any, val linkColor: Int?) {
        val screen = WeakReference(screen)
        val row = WeakReference(row)
        @Volatile var active = true
        var result: InviterResult? = null
        var opening = false
    }
    private lateinit var native: Native
    private lateinit var profile: Class<*>
    private var disk: SharedPreferences? = null
    @Volatile private var diskHealthy = false
    @Volatile private var diskLoaded = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) {
            enabledAt.set(System.currentTimeMillis())
            generation.incrementAndGet()
            main.post { refreshProfilePages() }
        }
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            profile = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
            check(Activity::class.java.isAssignableFrom(profile))
            enqueue { load() } // queued before observations, so no later load overwrites a new transaction
            handles += rows(loader)
            try { handles += profileEntryHooks(loader) }
            catch (error: Throwable) { profileRenderer = null; RuntimeDiagnostics.hit("invite_details.profile_install_failed"); fail("profile_install", error) }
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
                    RuntimeDiagnostics.hit("invite_details.observer_seen")
                    val parsed = Rules.parseDetailed(xml)
                    val invite = parsed.invite ?: return@intercept result
                    val account = native.account.invoke(null) as? String ?: return@intercept result
                    if (!Rules.id(account) || Rules.room(account)) return@intercept result
                    val token = generation.get()
                    RuntimeDiagnostics.hit("invite_details.visible_candidate_queued")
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
        seen.clear(); seen.putAll(nextSeen); totals.clear(); totals.putAll(nextTotals); totalsSnapshot = HashMap(totals)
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
            RuntimeDiagnostics.hit("invite_details.record_saved")
            val key = hash(account) + ":" + local
            links[key] = Link(now, room, invite.ids(), hash(text))
            prune(now)
            if (!persist(seen, totals)) fail("link_commit_no_retry", null)
            main.post {
                refreshProfilePages()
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
                if (native.message.isInstance(msg)) diagnoseVisibleSystemMessage(msg)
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

    /** Resolve the inviter inline. The separate local history entry is the only dialog. */
    private fun profileEntryHooks(loader: ClassLoader): List<XposedInterface.HookHandle> {
        val preference = loader.loadClass("com.tencent.mm.ui.base.preference.Preference")
        val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0")
        val screenType = loader.loadClass("com.tencent.mm.ui.base.preference.q")
        check(screenType.isAssignableFrom(adapter))
        val getScreen = profile.getMethod("getPreferenceScreen").apply { check(returnType == screenType && !Modifier.isStatic(modifiers)) }
        val find = adapter.getDeclaredMethod("h", String::class.java).apply { check(returnType == preference && !Modifier.isStatic(modifiers)) }
        val add = adapter.getDeclaredMethod("d", preference, Int::class.javaPrimitiveType).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
        val count = adapter.getDeclaredMethod("getCount").apply { check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) }
        val key = preference.getDeclaredField("q").apply { check(type == String::class.java && !Modifier.isStatic(modifiers)); isAccessible = true }
        val setKey = preference.getDeclaredMethod("H", String::class.java).apply { check(returnType == Void.TYPE) }
        val title = preference.getDeclaredMethod("R", CharSequence::class.java).apply { check(returnType == Void.TYPE) }
        val summary = preference.getDeclaredMethod("N", CharSequence::class.java).apply { check(returnType == Void.TYPE) }
        val construct = preference.getConstructor(Context::class.java)
        val singleLine = preference.getDeclaredField("D").apply { check(type == Boolean::class.javaPrimitiveType); isAccessible = true }
        val setEnabled = preference.getDeclaredMethod("B", Boolean::class.javaPrimitiveType)
        val remove = adapter.getDeclaredMethod("u", preference)
        val refresh = adapter.getDeclaredMethod("notifyDataSetChanged").apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
        val click = profile.getDeclaredMethod("onPreferenceTreeClick", screenType, preference).apply {
            check(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
        }
        fun paint(binding: ProfileBinding, row: Any) {
            val result = binding.result
            val hidden = result?.wxId?.let(hiddenInviter) == true
            val clickable = !hidden && (result?.wxId != null || result?.retry == true)
            val label = if (hidden) "未记录" else result?.label ?: "查询中…"
            val text = if (clickable && binding.linkColor != null) SpannableString(label).apply {
                setSpan(ForegroundColorSpan(binding.linkColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else label
            summary.invoke(row, text)
            setEnabled.invoke(row, clickable)
        }
        fun update(activity: Activity, binding: ProfileBinding) {
            val screen = binding.screen.get() ?: return
            val row = binding.row.get() ?: return
            if (!current(activity, binding) || getScreen.invoke(activity) !== screen || find.invoke(screen, PROFILE_KEY) !== row) return
            paint(binding, row)
            refresh.invoke(screen)
        }
        val render: (Activity) -> Unit = render@{ activity ->
            if (!profile.isInstance(activity) || activity.isDestroyed || activity.isFinishing) return@render
            try {
                val previous = profilePages[activity]
                val member = if (enabled()) profileMember(activity) else null
                if (member == null && previous == null) return@render
                val screen = getScreen.invoke(activity)?.takeIf(adapter::isInstance) ?: return@render
                val existing = find.invoke(screen, PROFILE_KEY)
                if (member == null) {
                    profilePages.remove(activity)?.active = false
                    if (existing != null && previous?.row?.get() === existing) {
                        remove.invoke(screen, existing)
                        find.invoke(screen, HISTORY_KEY)?.let { remove.invoke(screen, it) }
                    }
                    return@render
                }
                val account = profileAccount()
                val token = generation.get()
                val row = existing ?: construct.newInstance(activity).also {
                    setKey.invoke(it, PROFILE_KEY)
                    title.invoke(it, "进群邀请者")
                    singleLine.setBoolean(it, true)
                }
                // initView and onResume normally refer to the same row. Coalesce the lookup,
                // including refreshes when local notification metadata finishes loading.
                val reused = previous?.takeIf { it.active && it.account == account && it.target == member &&
                    it.token == token && it.screen.get() === screen && it.row.get() === row }
                val binding = reused ?: ProfileBinding(account, member, token, screen, row,
                    TextView(activity).linkTextColors?.defaultColor).also {
                    previous?.active = false
                    profilePages[activity] = it
                    if (account == null) it.result = InviterResult("暂不可用")
                }
                paint(binding, row)
                if (existing == null) {
                    add.invoke(screen, row, (count.invoke(screen) as Int).coerceAtLeast(0))
                    RuntimeDiagnostics.hit("invite_details.profile_entry")
                }
                if (reused == null && account != null) queryProfileInviter(activity, binding, loader, ::update)
                val records = if (diskLoaded && diskHealthy && account != null) profileRecords(account, member.first, member.second) else emptyList()
                val historyRow = find.invoke(screen, HISTORY_KEY)
                if (historyRow != null || records.isNotEmpty()) {
                    val history = historyRow ?: construct.newInstance(activity).also {
                        setKey.invoke(it, HISTORY_KEY)
                        title.invoke(it, "本机邀请通知")
                        add.invoke(screen, it, (count.invoke(screen) as Int).coerceAtLeast(0))
                        RuntimeDiagnostics.hit("invite_details.profile_history_entry")
                    }
                    summary.invoke(history, if (records.isEmpty()) "无本机观察记录" else "本机观察到 ${records.size.coerceAtMost(MAX_PROFILE_RECORDS)} 条邀请通知")
                }
                refresh.invoke(screen)
            } catch (error: Throwable) { RuntimeDiagnostics.hit("invite_details.profile_entry_failed"); fail("profile_entry", error) }
        }
        profileRenderer = render
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            for (name in listOf("initView", "onResume")) {
                val target = profile.getDeclaredMethod(name).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
                handles += api.hook(target).setId("blackearstud.invite_details.profile.$name").intercept { chain ->
                    val result = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    if (activity != null) render(activity)
                    result
                }
            }
            for (name in listOf("onPause", "onDestroy")) {
                val target = profile.getDeclaredMethod(name).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
                handles += api.hook(target).setId("blackearstud.invite_details.profile.$name").intercept { chain ->
                    (chain.thisObject as? Activity)?.let { activity ->
                        profilePages[activity]?.active = false
                        if (name == "onDestroy") profilePages.remove(activity)
                    }
                    chain.proceed()
                }
            }
            handles += api.hook(click).setId("blackearstud.invite_details.profile.open").intercept { chain ->
                val activity = chain.thisObject as? Activity
                val row = chain.args.getOrNull(1)
                if (!enabled() || activity == null || !profile.isInstance(activity) || row == null || !preference.isInstance(row)) {
                    return@intercept chain.proceed()
                }
                var ownedKey: String? = null
                val owned = try {
                    val rowKey = key.get(row) as? String
                    ownedKey = rowKey
                    rowKey in setOf(PROFILE_KEY, HISTORY_KEY) && getScreen.invoke(activity).let { screen ->
                        adapter.isInstance(screen) && chain.args.getOrNull(0) === screen && find.invoke(screen, rowKey) === row
                    }
                } catch (error: Throwable) {
                    RuntimeDiagnostics.hit("invite_details.profile_click_check_failed")
                    fail("profile_click_check", error)
                    false
                }
                if (!owned) return@intercept chain.proceed()
                val binding = profilePages[activity] ?: return@intercept true
                if (!current(activity, binding) || binding.screen.get() !== chain.args[0]) return@intercept true
                val member = binding.target
                if (ownedKey == HISTORY_KEY) {
                    try {
                        AlertDialog.Builder(activity)
                            .setTitle("本机邀请通知")
                            .setMessage(localHistoryDetails(member.first, member.second))
                            .setPositiveButton("关闭", null)
                            .show()
                        RuntimeDiagnostics.hit("invite_details.profile_history_opened")
                    } catch (error: Throwable) {
                        RuntimeDiagnostics.hit("invite_details.profile_dialog_failed")
                        fail("profile_history_dialog", error)
                        return@intercept chain.proceed()
                    }
                    return@intercept true
                }
                if (binding.row.get() !== row || binding.opening) return@intercept true
                val result = binding.result ?: return@intercept true
                if (result.retry) {
                    binding.active = false
                    render(activity)
                    return@intercept true
                }
                val inviter = result.wxId ?: return@intercept true
                if (hiddenInviter(inviter)) return@intercept true
                binding.opening = true
                try {
                    activity.startActivity(Intent(activity, profile)
                        .putExtra("Contact_User", inviter).putExtra("Contact_ChatRoomId", member.first))
                    RuntimeDiagnostics.hit("invite_details.profile_opened")
                } catch (error: Exception) {
                    binding.opening = false
                    fail("profile_inviter_open", error)
                }
                true
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            throw error
        }
        return handles
    }

    private fun current(activity: Activity, binding: ProfileBinding): Boolean =
        binding.active && profilePages[activity] === binding && !activity.isFinishing && !activity.isDestroyed &&
            enabled() && generation.get() == binding.token && binding.account != null &&
            profileAccount() == binding.account && profileMember(activity) == binding.target

    fun refreshProfilePages() {
        val render = profileRenderer ?: return
        for (activity in profilePages.keys.toList()) {
            if (profilePages[activity]?.active == true || !enabled()) render(activity)
        }
    }

    private fun profileMember(activity: Activity): Pair<String, String>? {
        return try {
            val intent = activity.intent ?: return null
            val room = intent.getStringExtra("Contact_ChatRoomId") ?: return null
            val member = intent.getStringExtra("Contact_User") ?: return null
            if (!Rules.room(room) || !Rules.id(member) || Rules.room(member)) null else room to member
        } catch (_: Exception) { null }
    }

    private fun localHistoryDetails(room: String, member: String): String {
        if (!diskLoaded) return "本机邀请记录仍在载入，请稍后再打开。"
        if (!diskHealthy) return "本机邀请记录读取失败，暂时无法显示。"
        val account = profileAccount() ?: return "当前微信账号不可用，暂时无法读取本机记录。"
        val records = profileRecords(account, room, member).take(MAX_PROFILE_RECORDS)
        if (records.isEmpty()) return "暂无本机观察到的邀请通知。"
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return records.joinToString("\n\n") { link ->
            val inviter = link.ids.firstOrNull().orEmpty()
            val invitees = link.ids.drop(1)
            buildString {
                append(date.format(Date(link.at))).append('\n')
                if (member == inviter) {
                    append("该成员是邀请人\n邀请成员：").append(invitees.joinToString("、"))
                } else {
                    append("邀请人：").append(inviter)
                    val others = invitees.filterNot { it == member }
                    if (others.isNotEmpty()) append("\n同批被邀请：").append(others.joinToString("、"))
                }
                append("\n本机累计邀请：").append(invitationCount(account, room, inviter)).append(" 次")
            }
        }
    }

    private fun queryProfileInviter(activity: Activity, binding: ProfileBinding, loader: ClassLoader,
                                    update: (Activity, ProfileBinding) -> Unit) {
        val account = binding.account ?: return
        val reference = WeakReference(activity)
        val (room, member) = binding.target
        RuntimeDiagnostics.hit("invite_details.profile_lookup_started")
        try {
            worker.execute {
                if (!binding.active || !enabled() || generation.get() != binding.token || profileAccount() != account) return@execute
                val result = try {
                    val record = if (invitationLookupForTest != null) invitationLookupForTest.invoke(room, member)
                        else readRoomMember(room, member, loader)
                    formatRoomMemberResult(member, record)
                } catch (error: Throwable) {
                    RuntimeDiagnostics.hit("invite_details.profile_lookup_failed")
                    fail("profile_lookup", error)
                    InviterResult("点此重试", retry = true)
                }
                main.post {
                    val page = reference.get() ?: return@post
                    if (!current(page, binding)) return@post
                    binding.result = result
                    runCatching { update(page, binding) }.onFailure { fail("profile_publish", it) }
                }
            }
        } catch (error: java.util.concurrent.RejectedExecutionException) {
            // A busy read queue must not invalidate the separate invitation observer.
            binding.result = InviterResult("点此重试", retry = true)
            update(activity, binding)
            fail("profile_queue", error)
        }
    }

    private data class ContactDatabase(val db: Any, val query: java.lang.reflect.Method)

    private fun readRoomMember(room: String, member: String, loader: ClassLoader): Rules.RoomMember? {
        if (!Rules.room(room) || !Rules.id(member) || Rules.room(member)) return null
        val database = contactDatabase(loader)
        val cursor = database.query.invoke(database.db,
            "SELECT roomdata FROM chatroom WHERE chatroomname=? LIMIT 1", arrayOf(room)) as? Cursor ?: return null
        val bytes = cursor.use { if (it.moveToFirst()) it.getBlob(it.getColumnIndexOrThrow("roomdata")) else null } ?: return null
        val members = Rules.roomMembers(bytes) ?: throw IllegalStateException("roomdata protobuf invalid")
        val target = members.singleOrNull { it.wxId == member } ?: return null
        val inviter = target.inviterWxId
        if (inviter.isBlank() || inviter == member) return target
        val alias = displayName(members.singleOrNull { it.wxId == inviter }?.displayName.orEmpty(), inviter)
        if (alias.isNotEmpty()) return target.copy(inviterGroupName = alias)
        return target.copy(inviterDisplayName = runCatching { contactDisplayName(database, inviter) }.getOrDefault(""))
    }

    private fun formatRoomMemberResult(member: String, target: Rules.RoomMember?): InviterResult {
        if (target == null || target.wxId != member) return InviterResult("未记录")
        val inviter = target.inviterWxId
        if (!Rules.id(inviter) || Rules.room(inviter)) return InviterResult("未记录")
        if (inviter == member) return InviterResult("自行进群")
        val name = displayName(target.inviterGroupName, inviter)
            .ifBlank { displayName(target.inviterDisplayName, inviter) }.ifBlank { "查看资料" }
        return InviterResult(name, inviter)
    }

    private fun displayName(raw: String, id: String): String {
        val safe = raw.map { if (it.isWhitespace() || Character.isISOControl(it)) ' ' else it }.joinToString("").trim().take(160)
        return safe.takeUnless { it == id }.orEmpty()
    }

    private fun contactDatabase(loader: ClassLoader): ContactDatabase {
        val serviceType = loader.loadClass("gp3.c4")
        val service = loader.loadClass("zp0.j1").getDeclaredMethod("v", Class::class.java).apply { isAccessible = true }
            .invoke(null, serviceType) ?: error("contact service unavailable")
        val storage = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("Fj")
            .apply { isAccessible = true }.invoke(service) ?: error("contact storage unavailable")
        val storageType = loader.loadClass("com.tencent.mm.storage.k4")
        check(storageType.isInstance(storage))
        val db = storageType.getDeclaredField("d").apply {
            check(type.name == "gg5.k0"); isAccessible = true
        }.get(storage) ?: error("contact database unavailable")
        val query = loader.loadClass("gg5.k0").getMethod("B", String::class.java, Array<String>::class.java)
        check(Cursor::class.java.isAssignableFrom(query.returnType))
        return ContactDatabase(db, query)
    }

    private fun contactDisplayName(database: ContactDatabase, wxid: String): String {
        val cursor = database.query.invoke(database.db,
            "SELECT conRemark,nickname FROM rcontact WHERE username=? LIMIT 1", arrayOf(wxid)) as? Cursor ?: return wxid
        return cursor.use {
            if (!it.moveToFirst()) return wxid
            displayName(it.getString(it.getColumnIndexOrThrow("nickname")).orEmpty(), wxid).ifBlank {
                displayName(it.getString(it.getColumnIndexOrThrow("conRemark")).orEmpty(), wxid)
            }
        }
    }

    private fun profileAccount(): String? = runCatching { native.account.invoke(null) as? String }
        .getOrNull()?.takeIf { Rules.id(it) && !Rules.room(it) }

    private fun profileRecords(account: String, room: String, member: String): List<Link> {
        val prefix = hash(account) + ":"
        return links.entries.asSequence().filter { it.key.startsWith(prefix) && it.value.room == room && member in it.value.ids }
            .map { it.value }.sortedByDescending { it.at }.toList()
    }

    private fun invitationCount(account: String, room: String, inviter: String): Long =
        totalsSnapshot[hash("$account\u0000$room\u0000$inviter")]?.second ?: 0L

    /** Content-free counters only; the XML and identifiers are never retained or logged. */
    private fun diagnoseVisibleSystemMessage(message: Any) {
        if (native.type.getInt(message) != 10000 || native.direction.getInt(message) != 0) return
        val server = native.server.getLong(message)
        if (server <= 0) {
            val text = native.content.get(message) as? String
            if (text?.startsWith(Rules.PREFIX) != true) RuntimeDiagnostics.hit("invite_details.visible_reject_server")
            return
        }
        RuntimeDiagnostics.hit("invite_details.visible_system_row_bound")
        val now = System.currentTimeMillis()
        val created = native.created.getLong(message)
        if (created < enabledAt.get() || created > now + 60_000L) {
            RuntimeDiagnostics.hit("invite_details.visible_reject_time"); return
        }
        val room = native.room.get(message) as? String
        if (room == null || !Rules.room(room)) {
            RuntimeDiagnostics.hit("invite_details.visible_reject_room"); return
        }
        val xml = native.content.get(message) as? String
        if (xml.isNullOrBlank()) {
            RuntimeDiagnostics.hit("invite_details.visible_reject_content"); return
        }
        val parsed = Rules.parseDetailed(xml)
        val invite = parsed.invite
        if (invite == null) {
            RuntimeDiagnostics.hit("invite_details.visible_reject_template")
            parsed.failure?.let { RuntimeDiagnostics.hit("invite_details.visible_template_reject_$it") }
            return
        }
        RuntimeDiagnostics.hit("invite_details.visible_template_parsed")
        if (parsed.repaired) RuntimeDiagnostics.hit("invite_details.visible_template_repaired")
        val account = native.account.invoke(null) as? String
        if (account == null || !Rules.id(account) || Rules.room(account)) RuntimeDiagnostics.hit("invite_details.visible_reject_account")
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
            prune(now); totalsSnapshot = HashMap(totals); diskHealthy = true
        } catch (error: Throwable) { fail("metadata_read", error) }
        finally {
            diskLoaded = true
            main.post { refreshProfilePages() }
        }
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
    private fun enqueue(task: () -> Unit): Boolean {
        try { worker.execute { try { task() } catch (error: Throwable) { fail("worker", error) } }; return true }
        catch (error: java.util.concurrent.RejectedExecutionException) { generation.incrementAndGet(); fail("queue_full", error); return false }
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
        private const val TTL = 30L * 24 * 60 * 60 * 1000
        private const val MAX_SEEN = 2048
         private const val MAX_COUNTERS = 512
         private const val MAX_LINKS = 512
         private const val MAX_PROFILE_RECORDS = 20
         private const val PROFILE_KEY = "blackearstud.profile.invite_details.v1"
         private const val HISTORY_KEY = "blackearstud.profile.invite_history.v1"
    }
}
