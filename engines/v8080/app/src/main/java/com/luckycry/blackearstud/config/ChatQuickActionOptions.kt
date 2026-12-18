package com.luckycry.blackearstud.config

/** Fixed WeChat 8.0.80 AppPanel semantic catalog. Dynamic AppBrand/service rows are never selectable. */
internal object ChatQuickActionOptions {
    const val KEY_PERSONAL = "chat_quick_actions_personal_v1"
    const val KEY_GROUP = "chat_quick_actions_group_v1"

    enum class Kind { PERSONAL, GROUP }
    enum class Risk { NONE, CALL, LOCATION, PAYMENT, MICROPHONE, SHARE }

    data class Action(
        val semantic: Int,
        val title: String,
        val holderKey: String?,
        val labelResources: List<Int>,
        val risk: Risk = Risk.NONE,
        val groupOnly: Boolean = false,
        val personalOnly: Boolean = false,
        val unavailableReason: String? = null
    ) {
        val selectable: Boolean get() = ChatQuickActionOptions.isSelectable(this)
        val limitation: String? get() = unavailableReason ?: ChatQuickActionOptions.excluded[semantic]
    }

    private val excluded = mapOf(
        5 to "对讲机可能立即启用麦克风/通话，固定 APK 下无法安全确认最终状态。",
        7 to "红包属于资金操作；本版快捷栏不提供支付入口。",
        8 to "礼物可能产生消费；本版快捷栏不提供。",
        9 to "转账/收款属于资金操作；本版快捷栏不提供支付入口。",
        10 to "问小微会向微信服务提交内容；本版不把它作为快捷入口。",
        11 to "语音输入可能立刻启用麦克风/录音。",
        13 to "群工具的具体项目随账号和服务动态变化。",
        14 to "接龙可能创建或修改群内内容。",
        15 to "直播涉及发布行为；本版快捷栏不提供。",
        17 to "表情入口委托动态 LiteApp，尚未核验后续行为。",
        18 to "微信通用服务/插件区域由运行环境动态提供。",
        19 to "企业应用由账号/服务配置决定，无法作为固定原生语义保证。",
        21 to "游戏礼物可能产生消费；本版快捷栏不提供。",
        23 to "视频号入口的后续内容/服务仍未核验。",
        24 to "该槽位绑定微信内置 AppModel 动态项目，目标不可固定核验。",
        25 to "收款入口随支付能力/开关变化；本版快捷栏不提供资金操作。"
    )

    private fun isSelectable(action: Action): Boolean =
        action.unavailableReason == null && action.semantic !in excluded

    // Fixed IDs/labels are pinned from AppPanel.G1 and AppGridAdapter.getView.
    // G1 has all 26 IDs: 0..9,25,10..24. ID25 DOES have a collect branch, excluded
    // for financial effects. ID24 is model-backed and has no fixed label identity.
    val catalog = listOf(
        Action(0, "相册", "album", listOf(0x7f100436)),
        Action(1, "拍摄", "camera", listOf(0x7f100432)),
        Action(2, "语音视频", "voip_video", listOf(0x7f100448), Risk.CALL),
        Action(3, "语音通话", "voip_voice", listOf(0x7f10044a), Risk.CALL, groupOnly = true),
        Action(4, "语音通话", "voip_voice", listOf(0x7f10044a), Risk.CALL, personalOnly = true),
        Action(5, "实时对讲机", null, listOf(0x7f100441), Risk.MICROPHONE),
        Action(6, "位置", "location", listOf(0x7f100430), Risk.LOCATION),
        Action(7, "红包", "red_packet", listOf(0x7f100431), Risk.PAYMENT),
        Action(8, "礼物", "gift", listOf(0x7f1037ab), Risk.PAYMENT),
        Action(9, "转账 / 转账与收款", "transfer", listOf(0x7f100442, 0x7f100e32), Risk.PAYMENT),
        Action(10, "问小微", "xiaowei_ask", listOf(0x7f106620)),
        Action(11, "语音输入", "voice_input", listOf(0x7f10385a), Risk.MICROPHONE),
        Action(12, "收藏", "favorite", listOf(0x7f100428), Risk.SHARE),
        Action(13, "群工具", "group_tools", listOf(0x7f10042d), groupOnly = true),
        Action(14, "接龙", "group_solitaire", listOf(0x7f10042c), groupOnly = true),
        Action(15, "直播", "live", listOf(0x7f10042a), groupOnly = true),
        Action(16, "个人名片", "contact_card", listOf(0x7f100423), Risk.SHARE),
        Action(17, "表情", null, listOf(0x7f10154c)),
        Action(18, "服务", null, listOf(0x7f10043d), unavailableReason = "这是微信的通用服务/插件区域，具体项目由运行环境动态提供。"),
        Action(19, "企业应用", null, listOf(0x7f100427)),
        Action(20, "文件", "file", listOf(0x7f100429)),
        Action(21, "礼物（游戏）", "gamelife_gift", listOf(0x7f10042b), Risk.PAYMENT),
        Action(22, "音乐", "music", listOf(0x7f100435), Risk.SHARE),
        Action(23, "视频号", null, listOf(0x7f101a33)),
        Action(24, "微信内置应用项", null, emptyList(), unavailableReason = "该固定槽位显示由 AppModel 动态提供，名称和目标不能作为固定功能安全直达。"),
        Action(25, "收款", "collect_money", listOf(0x7f100892), Risk.PAYMENT,
            unavailableReason = "原生收款分支存在，但涉及资金操作，本版快捷栏不提供。")
    )
    private val byId = catalog.associateBy(Action::semantic)
    private val selectableIds = setOf(0, 1, 2, 3, 4, 6, 12, 16, 20, 22)
    // Native4 remains in the ABI catalog for old configurations/bridge checks, not a second UI item.
    val selectableActions = catalog.filter { it.semantic in selectableIds && it.semantic != 4 && it.selectable }
    private val personalDefault = listOf(0, 1, 2, 20)
    private val groupDefault = listOf(0, 1, 2, 20)

    fun visible(kind: Kind, semantic: Int): Boolean = allowed(kind, semantic) && semantic != 4

    fun action(semantic: Int): Action? = byId[semantic]
    fun default(kind: Kind): List<Int> = (if (kind == Kind.GROUP) groupDefault else personalDefault).toList()
    fun key(kind: Kind): String = if (kind == Kind.GROUP) KEY_GROUP else KEY_PERSONAL

    fun allowed(kind: Kind, semantic: Int): Boolean {
        val action = byId[semantic] ?: return false
        if (semantic !in selectableIds || !action.selectable) return false
        if (action.groupOnly && kind != Kind.GROUP) return false
        if (action.personalOnly && kind != Kind.PERSONAL) return false
        return true
    }

    fun read(kind: Kind, raw: String?): List<Int> = if (raw == null) default(kind) else parse(kind, raw) ?: emptyList()

    /** "-" explicitly stores an empty selection; missing preferences use defaults; malformed present values fail closed. */
    fun normalize(kind: Kind, raw: String): String? = parse(kind, raw)?.let(::encode)

    fun encode(ids: List<Int>): String = if (ids.isEmpty()) "-" else ids.joinToString(",")

    /** UI-only draft: changes never reach the runtime until a confirmed store commit. */
    class Draft(val kind: Kind, initial: String?) {
        val expected: String = encode(read(kind, initial))
        private val selected = read(kind, initial).toMutableList()
        val ids: List<Int> get() = selected.toList()
        fun toggle(id: Int): Boolean {
            if (!visible(kind, id)) return false
            if (id in selected) selected.remove(id) else selected.add(id)
            return true
        }
        fun move(id: Int, delta: Int): Boolean {
            if (delta != -1 && delta != 1) return false
            val from = selected.indexOf(id)
            val to = from + delta
            if (from < 0 || to !in selected.indices) return false
            selected.removeAt(from); selected.add(to, id)
            return true
        }
        fun restore() { selected.clear(); selected.addAll(default(kind)) }
        fun clear() { selected.clear() }
        fun value(): String = encode(selected)
    }

    private fun parse(kind: Kind, raw: String?): List<Int>? {
        if (raw == null) return null
        if (raw == "-") return emptyList()
        if (raw.isEmpty() || raw.length > 128) return null
        val tokens = raw.split(',')
        if (tokens.size > selectableIds.size || tokens.any { !it.matches(Regex("0|[1-9][0-9]?")) }) return null
        val ids = tokens.map { it.toIntOrNull() ?: return null }
        if (ids.size != ids.distinct().size || ids.any { it !in selectableIds || !allowed(kind, it) }) return null
        // Merge only the legacy call aliases; retain the first call's position and all noncall order.
        // Validate raw duplicates/unknowns first so corrupt settings never turn into default actions.
        return ids.map { id ->
            if (kind == Kind.PERSONAL && id == 4) 2 else id
        }.distinct()
    }
}
