package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.luckycry.blackearstud.config.CloseFriendOptions as O
import com.luckycry.blackearstud.config.CloseFriendOptions.Switch as S
import com.luckycry.blackearstud.config.HostSettingsStore
import com.luckycry.blackearstud.ui.CloseFriendGate
import com.luckycry.blackearstud.ui.HostSettingsScreen
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** One live policy per host process; no account, SQL, notification or message content in logs. */
internal class CloseFriendPolicy(private val host: Application, private val store: HostSettingsStore) :
    Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs = store.preferences
    private val main = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val listeners = mutableListOf<() -> Unit>()
    private var active = WeakReference<Activity>(null)
    private var previousAccount: String? = null
    private val expire = Runnable { refresh() }
    private val expireHistory = Runnable { refresh() }
    @Volatile private var flags = Options(prefs)
    @Volatile private var cache: Mask? = null
    private data class Mask(val raw: String, val tag: String, val ids: Set<String>)

    internal class Options(p: SharedPreferences) {
        private val extra = O.Controls.parse(p.getString(O.KEY_CONTROLS, null)) ?: O.Controls()
        private val keys = S.entries.filter { p.getBoolean(it.key, it.default) }.toSet()
        val history = p.getBoolean(O.KEY_HIDE_HISTORY, O.DEFAULT_HIDE_HISTORY)
        val conversations = p.getBoolean(O.KEY_HIDE_CONVERSATIONS, O.DEFAULT_HIDE_CONVERSATIONS)
        val contacts = p.getBoolean(O.KEY_HIDE_CONTACTS, O.DEFAULT_HIDE_CONTACTS)
        val selectors = S.SELECTORS in keys
        val share = S.SHARE in keys
        val tags = S.TAGS in keys
        val status = S.STATUS in keys
        val storage = S.STORAGE in keys
        val sns = S.SNS in keys
        val snsIcon = S.SNS_ICON in keys
        val snsReactions = S.SNS_REACTIONS in keys
        val snsOwn = S.SNS_OWN in keys
        val snsSkipPrompt = S.SNS_SKIP_PROMPT in keys
        val mainSearch = S.MAIN_SEARCH in keys
        val singleSearch = S.SINGLE_SEARCH in keys
        val profile = S.PROFILE in keys
        val calls = S.CALLS in keys
        val badges = S.BADGES in keys
        val notifications = S.NOTIFICATIONS in keys
        val vibrate = S.VIBRATE in keys
        val bold = S.BOLD in keys
        val quick = S.QUICK in keys
        val searchCommands = S.SEARCH_COMMANDS in keys
        val chatCommands = S.CHAT_COMMANDS in keys
        val quickTaps = extra.quickTaps
        val longPressMs = extra.longPressMs
        val historyTaps = extra.historyTaps
        val historyWindowMs = extra.historyWindowMs
        val vibrationMode = extra.vibrationMode
        val settingsCommand = extra.settingsCommand
        val listCommand = extra.listCommand
    }

    fun options() = flags
    fun hiding(): Boolean = account()?.let { remaining(it) == 0L } == true
    fun changed() {
        main.removeCallbacks(expire)
        main.post(expire)
    }
    fun account(): String? = CloseFriendRuntime.accountTag(host.classLoader)
    private fun remaining(tag: String) = O.remainingMs(prefs.getLong(O.tempRevealKey(tag), 0L))
    private fun mask(activeOnly: Boolean): Mask? {
        val raw = prefs.getString(O.KEY_DATA, null)?.takeIf { it.isNotEmpty() } ?: return null
        val tag = account() ?: return null
        if (activeOnly && remaining(tag) > 0L) return null
        cache?.takeIf { it.tag == tag && it.raw == raw }?.let { return it }
        val ids = O.parse(raw)?.ids(tag) ?: return null
        return Mask(raw, tag, ids).also { cache = it }
    }
    fun ids(): Set<String> = mask(true)?.ids.orEmpty()
    fun historyHidden(id: String): Boolean {
        val m = mask(true) ?: return false
        return id in O.historyIds(m.tag, m.ids, flags.history)
    }
    fun install() {
        CloseFriendPolicy.instance = this
        prefs.registerOnSharedPreferenceChangeListener(this)
        host.registerActivityLifecycleCallbacks(this)
        main.post(expire)
    }
    fun onRefresh(listener: () -> Unit) { listeners += listener }
    private fun refresh() {
        main.removeCallbacks(expire)
        val tag = account()
        if (tag != previousAccount) { O.resetHistory(); cache = null; previousAccount = tag }
        val wait = tag?.let(::remaining) ?: 0L
        if (wait > 0) main.postDelayed(expire, wait + 1L)
        active.get()?.let { checkProfile(it) }
        listeners.toList().forEach { runCatching(it) }
    }
    override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
        if (key != null && !key.startsWith("close_friend_")) return
        onSettingsChanged(key == null || key == O.KEY_DATA || key == O.KEY_HIDE_HISTORY ||
            key == S.CHAT_COMMANDS.key || O.isTempRevealKey(key))
    }
    // Also called by the settings UI after commit, so a cross-process/pref-listener hiccup
    // cannot leave already displayed lists or a temporary reveal stale until a restart.
    fun onSettingsChanged(resetHistory: Boolean = false) {
        flags = Options(prefs)
        cache = null
        if (resetHistory) O.resetHistory()
        changed()
    }
    fun visibilitySignature(): String = listOf(
        account(), ids(), flags.conversations, flags.contacts, flags.selectors, flags.share,
        flags.tags, flags.status, flags.storage, flags.profile, flags.sns, flags.calls,
        flags.mainSearch, flags.singleSearch, flags.notifications, flags.badges, flags.vibrate,
        flags.bold, flags.quick, flags.searchCommands, flags.chatCommands, flags.snsIcon,
        flags.snsReactions, flags.snsOwn, flags.snsSkipPrompt
    ).joinToString("|")
    private fun usable(a: Activity) = !a.isFinishing && !a.isDestroyed
    private fun toast(text: String) = Toast.makeText(host, text, Toast.LENGTH_SHORT).show()
    private fun save(a: Activity, tag: String, method: String, extras: Bundle, text: String, after: () -> Unit = {}) {
        val owner = WeakReference(a)
        io.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    store.call(method, extras = extras, stillCurrent = { account() == tag && owner.get()?.let(::usable) == true }).getBoolean("ok")
                }.getOrDefault(false)
            }
            if (account() != tag) return@launch
            if (ok) after()
            if (owner.get()?.let(::usable) == true) toast(if (ok) text else "操作未完成，请在密友设置中确认")
        }
    }
    fun open(activity: Activity, list: Boolean) {
        if (flags.searchCommands && usable(activity)) HostSettingsScreen.showCloseFriends(activity, list)
    }
    fun quickReveal(activity: Activity) {
        if (!flags.quick || !usable(activity)) return
        val m = mask(false)?.takeIf { it.ids.isNotEmpty() } ?: return
        if (remaining(m.tag) > 0L) { toast("密友已临时显示"); return }
        CloseFriendGate.verify(activity, m.tag) {
            if (!usable(activity) || !flags.quick || account() != m.tag || prefs.getString(O.KEY_DATA, null) != m.raw) return@verify
            save(activity, m.tag, "setLong", Bundle().apply {
                putString("account", m.tag); putString("key", O.tempRevealKey(m.tag))
                putLong("value", System.currentTimeMillis() + O.REVEAL_MS)
            }, "临时显示密友 5 分钟，如未刷新请重新进入列表")
        }
    }
    fun showHistory(activity: Activity, id: String) {
        if (!usable(activity) || !historyHidden(id)) return
        val tag = account() ?: return
        CloseFriendGate.verify(activity, tag) {
            if (!usable(activity) || tag != account() || !historyHidden(id)) return@verify
            O.overrideHistory(tag, id, true)
            main.removeCallbacks(expireHistory); main.postDelayed(expireHistory, O.REVEAL_MS + 1L)
            refresh(); toast("本次聊天临时显示 5 分钟，如未刷新请重进聊天")
        }
    }
    fun command(activity: Activity, id: String, command: String) {
        if (!flags.chatCommands || !O.validId(id) || !usable(activity)) return
        val tag = account() ?: return
        val original = O.read(prefs).ids(tag)
        fun change(add: Boolean) {
            if (account() != tag || !flags.chatCommands || !usable(activity)) return
            val next = if (add) original + id else original - id
            if (next.size > 500) { toast("当前账号的密友已满 500 人"); return }
            save(activity, tag, "setCloseFriendList", Bundle().apply {
                putString("account", tag); putString("ids", JSONArray(next.sorted()).toString())
                putString("expected", JSONArray(original.sorted()).toString())
            }, if (add) "已加入密友并隐藏聊天，重新进入后刷新" else "已移出密友，未删除任何聊天记录") {
                if (add) { O.overrideHistory(tag, id, false); refresh() }
            }
        }
        when (command) {
            "#copyId" -> {
                val cm = host.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
                cm.setPrimaryClip(ClipData.newPlainText("微信 ID", id)); toast("已复制当前微信 ID")
            }
            "#show" -> if (historyHidden(id)) showHistory(activity, id) else toast("当前聊天没有隐藏")
            "#hide" -> if (id !in original) {
                AlertDialog.Builder(activity).setTitle("将当前聊天加入密友？").setMessage("加入名单后按密友设置过滤，并在本次会话中隐藏聊天内容。")
                    .setNegativeButton("取消", null).setPositiveButton("加入") { _, _ -> change(true) }.show()
            } else if (remaining(tag) > 0L) {
                save(activity, tag, "setLong", Bundle().apply {
                    putString("account", tag); putString("key", O.tempRevealKey(tag)); putLong("value", 0L)
                }, "已结束临时显示并隐藏聊天，请重新进入") { O.overrideHistory(tag, id, false); refresh() }
            } else { O.overrideHistory(tag, id, false); refresh(); toast("已隐藏聊天，如未刷新请重新进入") }
            "#del" -> if (id in original) {
                AlertDialog.Builder(activity).setTitle("把当前联系人移出密友？").setMessage("不会删除好友或清空聊天记录。")
                    .setNegativeButton("取消", null).setPositiveButton("移出") { _, _ ->
                        CloseFriendGate.verify(activity, tag) { change(false) }
                    }.show()
            } else toast("当前联系人不在密友名单中")
        }
    }

    private fun checkProfile(a: Activity) {
        if (!flags.profile || !usable(a) || a.javaClass.name !in profiles) return
        runCatching {
            val intent = a.intent ?: return
            val target = profileKeys.firstNotNullOfOrNull { key -> intent.getStringExtra(key)?.takeIf(O::validId) } ?: return
            if (target in ids()) a.finish()
        }
    }
    private fun setSurface(a: Activity) {
        active = WeakReference(a)
        O.surface = when (val type = a.javaClass.name) {
            "com.tencent.mm.plugin.fts.ui.FTSChattingConvUI", "com.tencent.mm.ui.chatting.search.multi.FTSChattingConvMultiTabUI",
            "com.tencent.mm.plugin.fts.ui.FTSConvTalkerMessageUI", "com.tencent.mm.plugin.fts.ui.FTSTalkerMessageUI" -> O.Surface.SINGLE_SEARCH
            "com.tencent.mm.plugin.fts.ui.FTSMainUI", "com.tencent.mm.plugin.fts.ui.FTSDetailUI",
            "com.tencent.mm.plugin.fts.ui.FTSConvMessageUI" -> O.Surface.MAIN_SEARCH
            "com.tencent.mm.ui.transmit.SelectConversationUI", "com.tencent.mm.ui.contact.SelectContactUI",
            "com.tencent.mm.ui.contact.SelectLabelContactUI", "com.tencent.mm.ui.mvvm.MvvmContactListUI",
            "com.tencent.mm.ui.contact.OnlyChatContactMgrUI" -> O.Surface.SELECTOR
            else -> if (type.startsWith("com.tencent.mm.plugin.clean.ui.fileindexui.CleanChatting")) O.Surface.STORAGE else O.Surface.ORDINARY
        }
        checkProfile(a)
    }
    override fun onActivityCreated(a: Activity, b: Bundle?) = setSurface(a)
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityResumed(a: Activity) {
        setSurface(a)
        // Handler time pauses during deep sleep. Recheck wall-clock deadlines on every resume.
        refresh()
    }
    override fun onActivityPaused(a: Activity) {
        if (active.get() === a) { active.clear(); O.surface = O.Surface.ORDINARY }
    }
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivityDestroyed(a: Activity) = onActivityPaused(a)
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
    companion object {
        @Volatile private var instance: CloseFriendPolicy? = null
        fun notifySettingsChanged() { instance?.onSettingsChanged() }
        private val profiles = setOf("com.tencent.mm.plugin.profile.ui.ContactInfoUI", "com.tencent.mm.plugin.profile.ui.ContactMoreInfoUI",
            "com.tencent.mm.plugin.profile.ui.ContactProfileUI", "com.tencent.mm.plugin.profile.ui.DialogContactInfoUI")
        private val profileKeys = listOf("Contact_User", "Contact_Username", "Contact_UserName", "username", "user_name", "talker",
            "talkerUsername", "Chat_User", "kintent_talker", "detail_username")
    }
}
