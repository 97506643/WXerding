package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Local-only close-friend list data. Account keys are SHA-256 tags, never raw account IDs. */
internal object CloseFriendOptions {
    const val KEY_DATA = "close_friend_privacy_data_v1"
    const val KEY_HIDE_CONVERSATIONS = "close_friend_hide_conversations"
    const val KEY_HIDE_CONTACTS = "close_friend_hide_contacts"
    const val KEY_HIDE_HISTORY = "close_friend_hide_history"
    const val KEY_HIDE_AT_SOMEONE = "close_friend_hide_at_someone"
    const val KEY_SHAKE_TO_HIDE = "close_friend_shake_to_hide"
    const val KEY_TEMP_REVEAL_UNTIL = "close_friend_temp_reveal_until"
    const val KEY_TEMP_REVEAL_PREFIX = "close_friend_temp_reveal_until_"

    const val DEFAULT_HIDE_CONVERSATIONS = true
    const val DEFAULT_HIDE_CONTACTS = true
    const val DEFAULT_HIDE_HISTORY = false
    const val DEFAULT_HIDE_AT_SOMEONE = false
    const val DEFAULT_SHAKE_TO_HIDE = false
    const val REVEAL_MS = 5 * 60 * 1000L

    fun remainingMs(until: Long, now: Long = System.currentTimeMillis()): Long =
        if (until > now && until - now <= REVEAL_MS) until - now else 0L

    private const val VERSION = 1
    private const val MAX_BYTES = 4194304
    private const val MAX_ACCOUNTS = 32
    private const val MAX_IDS = 500
    private const val MAX_ID_LENGTH = 128
    private val idPattern = Regex("[A-Za-z0-9_.@-]{1,$MAX_ID_LENGTH}")
    private val accountPattern = Regex("[a-f0-9]{64}")

    enum class Switch(val suffix: String, val title: String, val description: String, val default: Boolean = false) {
        SELECTORS("selectors", "转发与发起群聊", "过滤转发、发起群聊及最近转发中的联系人列表。", true),
        SHARE("share", "分享选择联系人", "隐藏分享或转发时选择联系人的页面中的密友。", true),
        TAGS("tags", "标签联系人", "隐藏标签成员列表中的密友。", true),
        STATUS("status", "微信状态", "隐藏可识别的密友状态条目。"),
        STORAGE("storage", "存储空间聊天记录", "仅隐藏管理列表中的条目，不清理文件。"),
        PROFILE("profile", "拦截密友资料页", "打开已隐藏密友的资料或更多信息页时自动返回。", true),
        SNS("sns", "隐藏密友朋友圈", "在新版时间线按发布者隐藏密友的动态。"),
        SNS_ICON("sns_icon", "隐藏朋友圈分组图标", "仅隐藏可见范围图标，不修改实际可见范围。"),
        SNS_REACTIONS("sns_reactions", "隐藏朋友圈点赞评论", "按微信 ID 隐藏密友的点赞和评论。"),
        SNS_OWN("sns_own", "隐藏自己朋友圈内容", "长按本人动态详情页顶部空白处，在本机时间线隐藏或恢复这一条。"),
        SNS_SKIP_PROMPT("sns_skip_prompt", "关闭长按隐藏提示", "开启后，长按直接隐藏，不再弹出确认。"),
        CALLS("calls", "隐藏语音和视频来电", "仅处理能确认来自密友的本机来电界面与提醒，不代接或挂断。"),
        MAIN_SEARCH("main_search", "主页搜索隐藏", "过滤主页搜索中的联系人和聊天记录。"),
        SINGLE_SEARCH("single_search", "单聊搜索隐藏", "单独过滤聊天内的搜索结果。"),
        BADGES("badges", "隐藏消息角标", "隐藏可识别的密友未读标记和顶部计数。"),
        NOTIFICATIONS("notifications", "隐藏密友消息通知", "仅拦截能精确识别的密友通知，混合通知可能保留。", true),
        VIBRATE("vibrate", "密友消息震动", "收到密友消息时单独震动，仍受设备和系统限制。"),
        BOLD("bold", "密友消息顶部加粗", "用微信顶部标题加粗提示新消息。"),
        QUICK("quick", "密友快捷显示", "在微信主页连点或长按顶部微信标题，临时显示 5 分钟。"),
        SEARCH_COMMANDS("search_commands", "搜索框命令", "输入设置或名单命令打开对应页面。启用快捷显示后可用 #reveal。"),
        CHAT_COMMANDS("chat_commands", "聊天页命令", "整框输入命令后点发送，在本机处理。#hide 隐藏聊天，#show 临时显示，#del 移出名单，#copyId 复制 ID。") ;
        val key = "close_friend_" + suffix
    }
    const val KEY_CONTROLS = "close_friend_controls_v1"
    val booleanKeys = setOf(KEY_HIDE_CONVERSATIONS, KEY_HIDE_CONTACTS, KEY_HIDE_HISTORY, KEY_HIDE_AT_SOMEONE, KEY_SHAKE_TO_HIDE) + Switch.entries.map { it.key }

    data class Controls(
        val quickTaps: Int = 3, val longPressMs: Int = 500,
        val historyTaps: Int = 3, val historyWindowMs: Int = 1500,
        val vibrationMode: Int = 1, val settingsCommand: String = "#hide", val listCommand: String = "#list"
    ) {
        fun valid(): Boolean {
            val commands = listOf(settingsCommand, listCommand, "#reveal")
            return quickTaps in 2..8 && longPressMs in 200..3000 && historyTaps in 2..8 &&
                historyWindowMs in 300..5000 && vibrationMode in 0..3 &&
                commands.all { cmd -> cmd.length in 2..32 && cmd.startsWith('#') &&
                    cmd.drop(1).all { it.isLetterOrDigit() || it == '_' || it == '-' } &&
                    commands.count { it.startsWith(cmd, ignoreCase = true) } == 1 }
        }
        fun encode(): String {
            require(valid())
            return JSONArray().put(quickTaps).put(longPressMs).put(historyTaps).put(historyWindowMs)
                .put(vibrationMode).put(settingsCommand).put(listCommand).toString()
        }
        companion object {
            fun parse(raw: String?): Controls? {
                if (raw == null || raw.length > 512) return null
                return runCatching {
                    val v = JSONArray(raw); require(v.length() == 7)
                    Controls(v.get(0) as Int, v.get(1) as Int, v.get(2) as Int, v.get(3) as Int,
                        v.get(4) as Int, v.get(5) as String, v.get(6) as String).takeIf { it.valid() }
                }.getOrNull()
            }
        }
    }

    // In-memory manual masks and at most one short-lived exception. Never persist history overrides.
    private data class History(val account: String, val hidden: Set<String>, val shown: String?, val until: Long)
    @Volatile private var historyOverride: History? = null
    fun overrideHistory(account: String, id: String, visible: Boolean, now: Long = System.currentTimeMillis()) {
        require(accountPattern.matches(account) && validId(id))
        val old = historyOverride?.takeIf { it.account == account }
        val manual = old?.hidden.orEmpty()
        historyOverride = if (visible) History(account, manual, id, now + REVEAL_MS)
            else History(account, manual + id, null, 0L)
    }
    fun resetHistory() { historyOverride = null }
    fun historyIds(account: String, ids: Set<String>, hide: Boolean, now: Long = System.currentTimeMillis()): Set<String> {
        val base = if (hide) ids else emptySet()
        val item = historyOverride ?: return base
        if (item.account != account) return base
        val hidden = if (hide) base else item.hidden.intersect(ids)
        return if (item.shown != null && remainingMs(item.until, now) > 0) hidden - item.shown else hidden
    }
    enum class Surface { ORDINARY, MAIN_SEARCH, SINGLE_SEARCH, STORAGE, SELECTOR }
    @Volatile var surface = Surface.ORDINARY
    fun searchSwitch() = if (surface == Surface.SINGLE_SEARCH) Switch.SINGLE_SEARCH else Switch.MAIN_SEARCH

    data class Saved(val idsByAccount: Map<String, List<String>> = emptyMap()) {
        fun ids(accountTag: String): Set<String> = idsByAccount[accountTag].orEmpty().toSet()

        fun withIds(accountTag: String, ids: Collection<String>): Saved {
            require(accountPattern.matches(accountTag))
            val clean = ids.asSequence().filter(::validId).distinct().take(MAX_IDS + 1).toList()
            require(clean.size <= MAX_IDS)
            val next = idsByAccount.toMutableMap()
            if (clean.isEmpty()) next.remove(accountTag) else next[accountTag] = clean.sorted()
            return copy(idsByAccount = next).also { require(it.validated()) }
        }

        fun validated(): Boolean = idsByAccount.size <= MAX_ACCOUNTS &&
            idsByAccount.all { (account, ids) -> accountPattern.matches(account) &&
                ids.size <= MAX_IDS && ids.all(::validId) && ids.distinct().size == ids.size }

        fun encode(): String {
            require(validated())
            if (idsByAccount.isEmpty()) return ""
            val accounts = JSONObject()
            idsByAccount.toSortedMap().forEach { (account, ids) ->
                accounts.put(account, JSONArray(ids.sorted()))
            }
            return JSONObject().put("v", VERSION).put("accounts", accounts).toString()
        }
    }

    fun read(preferences: SharedPreferences?): Saved {
        val raw = runCatching { preferences?.getString(KEY_DATA, null) }.getOrNull()
        return if (raw == null) Saved() else parse(raw) ?: Saved()
    }

    fun parse(raw: String?): Saved? {
        if (raw.isNullOrEmpty()) return Saved()
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) return null
        return runCatching {
            val root = JSONObject(raw)
            require(root.optInt("v", -1) == VERSION)
            val accountsJson = root.optJSONObject("accounts") ?: JSONObject()
            require(accountsJson.length() <= MAX_ACCOUNTS)
            val accounts = linkedMapOf<String, List<String>>()
            val keys = accountsJson.keys()
            while (keys.hasNext()) {
                val account = keys.next()
                require(accountPattern.matches(account))
                val values = accountsJson.getJSONArray(account)
                require(values.length() <= MAX_IDS)
                val ids = ArrayList<String>(values.length())
                for (index in 0 until values.length()) {
                    val id = values.get(index) as? String ?: return null
                    require(validId(id))
                    ids += id
                }
                require(ids.distinct().size == ids.size)
                accounts[account] = ids.sorted()
            }
            val saved = Saved(accounts)
            require(saved.validated())
            saved
        }.getOrNull()
    }

    fun validId(id: String): Boolean = id.length <= MAX_ID_LENGTH && idPattern.matches(id)

    fun tempRevealKey(accountTag: String): String {
        require(accountPattern.matches(accountTag))
        return KEY_TEMP_REVEAL_PREFIX + accountTag
    }

    fun isTempRevealKey(key: String): Boolean = key.startsWith(KEY_TEMP_REVEAL_PREFIX) &&
        accountPattern.matches(key.removePrefix(KEY_TEMP_REVEAL_PREFIX))

}
