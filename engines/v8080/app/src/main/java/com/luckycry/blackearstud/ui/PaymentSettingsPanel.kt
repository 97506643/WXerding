package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.Window
import android.view.WindowManager
import android.os.Build
import android.text.TextUtils
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.payment.PaymentPreferenceSchema
import com.luckycry.blackearstud.payment.RedPacketRuleConfig
import com.luckycry.blackearstud.payment.TransferRuleConfig
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Native, resource-independent settings only. All writes go through the confirmed host-store bridge. */
internal object PaymentSettingsPanel {
    fun show(
        activity: Activity,
        feature: String,
        prefs: SharedPreferences,
        accent: Int,
        track: Int,
        save: (String, Map<String, Any>, String, (Boolean) -> Unit) -> Unit,
        status: ((String) -> String?)? = null,
        pickTargets: ((List<String>, (List<Pair<String, String>>) -> Unit) -> Unit)? = null,
        statistics: ((String) -> Map<String, String>)? = null,
        pickSound: ((Activity, (String) -> Unit) -> Unit)? = null,
        pickMedia: ((Activity, Int, (String) -> Unit) -> Unit)? = null,
        pickFavorite: ((Activity,(String)->Unit)->Unit)? = null,
        isCurrent: ()->Boolean = { true },
        receiveAccounts: (()->List<Pair<String,String>>)? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (feature !in PaymentPreferenceSchema.featureIds) return
        if(!isCurrent()) return
        Panel(activity, feature, prefs, accent, track, save, status, pickTargets, statistics, pickSound, pickMedia, pickFavorite,isCurrent,receiveAccounts).open()
    }

    private class Panel(
        private val activity: Activity,
        private val feature: String,
        private val prefs: SharedPreferences,
        private val accent: Int,
        private val track: Int,
        private val save: (String, Map<String, Any>, String, (Boolean) -> Unit) -> Unit,
        private val status: ((String) -> String?)?,
        private val pickTargets: ((List<String>, (List<Pair<String, String>>) -> Unit) -> Unit)?,
        private val statistics: ((String) -> Map<String, String>)?,
        private val pickSound: ((Activity, (String) -> Unit) -> Unit)?,
        private val pickMedia: ((Activity, Int, (String) -> Unit) -> Unit)?,
        private val pickFavorite: ((Activity,(String)->Unit)->Unit)?,
        private val isCurrent: ()->Boolean,
        private val receiveAccounts: (()->List<Pair<String,String>>)?
    ) {
        private val fields = PaymentPreferenceSchema.fields(feature)
        private val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        private val ink = if (dark) 0xfff1f1f4.toInt() else 0xff202126.toInt()
        private val secondary = if (dark) 0xffb3b3bc.toInt() else 0xff73747c.toInt()
        private val surface = if (dark) 0xff26272d.toInt() else Color.WHITE
        private val bgColor = if (dark) 0xff16171b.toInt() else 0xfff5f5f8.toInt()
        // Explicit non-floating theme: never inherit WeChat's legacy dialog frame/buttons.
        private val dialog = Dialog(activity, if (dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        private val content = column()
        private val feedback = text("已保存配置", 12f, secondary)
        private val pageTitle = text("", 22f, ink)
        private val pageSubtitle = text("", 12f, secondary)
        private val backButton = text("‹", 32f, ink)
        private lateinit var scroll: ScrollView
        private var selectedPage: String? = null
        // null is the settings home, not a shared position for all child pages.
        private val pageScrollPositions = mutableMapOf<String?, Int>()
        private var pendingScrollPosition: Int? = null
        private var scrollRestoreLayoutListener: android.view.ViewTreeObserver.OnGlobalLayoutListener? = null
        private var renderGeneration = 0
        private val dividerColor = if (dark) 0xff35363c.toInt() else 0xffefeff3.toInt()
        private var busy = false
        private var expectedSettings = com.luckycry.blackearstud.payment.PaymentSettingsSnapshot.fingerprint(feature,prefs.all)
        private var draftEpoch = 0L
        private val red get() = feature == PaymentPreferenceSchema.RED_PACKET
        private val transfer get() = feature == PaymentPreferenceSchema.TRANSFER
        private val templateKey get() = if (red) RedPacketRuleConfig.KEY_TEMPLATES else TransferRuleConfig.KEY_TEMPLATES
        private val bindingKey get() = if (red) RedPacketRuleConfig.KEY_BINDINGS else TransferRuleConfig.KEY_BINDINGS
        private val defaultKey get() = if (red) RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID else TransferRuleConfig.KEY_DEFAULT_TEMPLATE_ID

        fun open() {
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val root = column().apply { setBackgroundColor(bgColor) }
            val toolbar = LinearLayout(dialog.context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(4), dp(14), dp(4)); setBackgroundColor(surface)
            }
            backButton.apply {
                gravity = Gravity.CENTER; contentDescription = "返回"
                background = touchBackground(surface)
                setOnClickListener { back() }
            }
            toolbar.addView(backButton, LinearLayout.LayoutParams(dp(48), dp(52)))
            toolbar.addView(column().apply {
                pageTitle.setPadding(dp(4), 0, 0, 0)
                pageSubtitle.setPadding(dp(4), dp(2), 0, 0)
                addView(pageTitle); addView(pageSubtitle)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            root.addView(toolbar)
            content.setPadding(dp(16), dp(10), dp(16), dp(24))
            scroll = ScrollView(dialog.context).apply {
                isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false
                addView(content, ViewGroup.LayoutParams(-1, -2))
            }
            root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            feedback.apply {
                setPadding(dp(20), dp(8), dp(20), dp(8))
                setBackgroundColor(surface)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            root.addView(feedback)
            dialog.setContentView(root)
            dialog.setOnKeyListener { _, code, event ->
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) back()
                    true
                } else false
            }
            dialog.setCanceledOnTouchOutside(false)
            dialog.show()
            dialog.window?.apply {
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundDrawableResource(android.R.color.transparent)
                if (Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(true)
                statusBarColor = surface; navigationBarColor = surface
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                decorView.systemUiVisibility = if (dark) 0 else
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            render()
        }

        private fun back() {
            if (busy) return
            if (selectedPage == null) dialog.dismiss() else navigate(null)
        }
        private fun navigate(page: String?) {
            if (busy || !live()) return
            if (page == selectedPage) return
            // A rapid second navigation can precede the new page's layout/scroll post.
            // Save its intended position, never the previous page's still-visible scrollY.
            pageScrollPositions[selectedPage] = pendingScrollPosition ?: scroll.scrollY
            selectedPage = page
            render(restoreScroll = pageScrollPositions[page] ?: 0)
        }

        private fun title() = when (feature) {
            PaymentPreferenceSchema.RED_PACKET -> "自动抢红包"
            PaymentPreferenceSchema.TRANSFER -> "自动收款"
            PaymentPreferenceSchema.GIFT -> "自动抢礼物"
            PaymentPreferenceSchema.FAKE_BALANCE -> "余额显示"
            else -> "红包显示详情"
        }

        private fun value(field: PaymentPreferenceSchema.Field): Any = runCatching {
            if(feature==PaymentPreferenceSchema.FAKE_BALANCE && field.key in setOf(
                    com.luckycry.blackearstud.payment.FakeWalletBalanceSettings.KEY_BALANCE_ENABLE,
                    com.luckycry.blackearstud.payment.FakeWalletBalanceSettings.KEY_LQT_ENABLE,
                    com.luckycry.blackearstud.payment.FakeWalletBalanceSettings.KEY_BUSINESS_ENABLE))
                return@runCatching com.luckycry.blackearstud.payment.FakeWalletBalanceSettings.isAccountEnabled(prefs,field.key)
            when (field.type) {
                PaymentPreferenceSchema.Type.BOOLEAN -> prefs.getBoolean(field.key, field.defaultValue as Boolean)
                PaymentPreferenceSchema.Type.INT -> prefs.getInt(field.key, field.defaultValue as Int)
                PaymentPreferenceSchema.Type.LONG -> prefs.getLong(field.key, field.defaultValue as Long)
                PaymentPreferenceSchema.Type.STRING -> prefs.getString(field.key, field.defaultValue as String) ?: field.defaultValue
            }
        }.getOrDefault(field.defaultValue)
        private fun string(key: String): String = fields.firstOrNull { it.key == key }?.let { value(it) as? String }.orEmpty()

        private fun regularFields() = fields.filter { it.jsonKind == null && it.key != defaultKey &&
            it.key !in advancedUnsupported && (!red || it.key != "hb_reply_templates") &&
            it.key != com.luckycry.blackearstud.payment.FakeWalletBalanceSettings.KEY_ENABLE }
        private fun section(key: String): String = if (key in unsupportedRuntime) "兼容选项" else group(key)
        private fun masterKey() = when(feature) {
            PaymentPreferenceSchema.RED_PACKET -> "hb_auto_enable"
            PaymentPreferenceSchema.TRANSFER -> "transfer_auto_enable"
            PaymentPreferenceSchema.GIFT -> "gift_auto_enable"
            PaymentPreferenceSchema.DETAILS -> "red_packet_details_enable"
            else -> ""
        }
        private fun sectionSummary(name: String) = when(name) {
            "核心功能" -> if (red) "抢包模式、跳过自己与新群保护" else "处理方式与功能选项"
            "全局过滤" -> "生效范围、关键词与会话名单"
            "延迟设置" -> "无延迟、固定或随机延迟"
            "结果通知" -> "通知、提示音、振动与播报"
            "回复设置" -> if(red) "文字、开关与延迟" else "文字、媒体与多步回复"
            "留言" -> "红包详情留言与候选"
            "金额与账户" -> "金额条件与收款位置"
            "兼容选项" -> "未适配项目 · 保持禁用"
            else -> "查看与调整显示选项"
        }
        private fun render(restoreScroll: Int? = null) {
            // Saving or rerendering the current page preserves its position too.
            val previousScroll = restoreScroll ?: pendingScrollPosition ?: scroll.scrollY
            val renderedPage = selectedPage
            val generation = ++renderGeneration
            pendingScrollPosition = previousScroll
            pageScrollPositions[renderedPage] = previousScroll
            scrollRestoreLayoutListener?.let { if (scroll.viewTreeObserver.isAlive) scroll.viewTreeObserver.removeOnGlobalLayoutListener(it) }
            scrollRestoreLayoutListener = null
            content.removeAllViews()
            pageTitle.text = selectedPage ?: title()
            pageSubtitle.text = if (selectedPage == null) "" else title()
            pageSubtitle.visibility = if (selectedPage == null) View.GONE else View.VISIBLE
            backButton.contentDescription = if (selectedPage == null) "返回红包转账" else "返回${title()}设置首页"
            val regular = regularFields()
            val sectionOrder = listOf("核心功能", "全局过滤", "延迟设置", "金额与账户", "留言", "回复设置", "结果通知", "本地显示设置", "兼容选项")
            val groups = regular.groupBy { section(it.key) }.toSortedMap(compareBy { sectionOrder.indexOf(it).let { index -> if(index < 0) Int.MAX_VALUE else index } })
            val page = selectedPage
            when {
                page == null -> {
                    if(feature == PaymentPreferenceSchema.FAKE_BALANCE)
                        content.addView(text("仅修改本机显示，不改变真实资金，不作为付款凭证。", 12f, secondary))
                    val master = regular.firstOrNull { it.key == masterKey() }
                    if(master != null) addFieldRow(groupCard(content, ""), master)
                    if(regular.any { it.key != masterKey() } || red || transfer) {
                        val settings = groupCard(content, "设置分组")
                        groups.forEach { (name, items) ->
                            if(items.any { it.key != masterKey() })
                                action(settings, if(name == "核心功能") "基础设置" else name, sectionSummary(name)) { navigate(name) }
                        }
                        if (red || transfer) action(settings, "模板与适用聊天",
                            "${array(templateKey).length()} 个模板 · ${array(bindingKey).length()} 条绑定") { navigate("模板与适用聊天") }
                    }
                    if (statistics != null) {
                        val extra = groupCard(content, "更多")
                        action(extra, "运行统计", "当前账号的已确认结果") { navigate("运行统计") }
                    }
                }
                page == "模板与适用聊天" -> {
                    val card = groupCard(content, "规则管理")
                    action(card, "规则模板", "${array(templateKey).length()} 个模板") { templateList() }
                    val selected = string(defaultKey)
                    val defaultName = objects(array(templateKey)).firstOrNull { it.optString("id") == selected }?.optString("name")
                    action(card, "默认模板", defaultName ?: "使用全局规则") { chooseDefault() }
                    action(card, "适用聊天", "${array(bindingKey).length()} 条绑定 · 群聊与私聊") { bindingList() }
                    content.addView(text("按真实会话 ID 匹配；群会话与群成员不是同一层级。", 12f, secondary))
                }
                page == "运行统计" -> {
                    val stats = statistics?.invoke(feature).orEmpty()
                    val card = groupCard(content, "当前账号")
                    if (stats.isEmpty()) card.addView(text("暂无已确认的统计结果", 14f, secondary))
                    stats.forEach { (name, actual) -> addRow(card, row(name, actual)) }
                }
                else -> {
                    val items = groups[page].orEmpty().filter { page != "核心功能" || it.key != masterKey() }
                    if (page == "结果通知") {
                        val ways = groupCard(content, "通知方式")
                        val words = groupCard(content, "通知内容")
                        items.forEach { addFieldRow(if (it.type == PaymentPreferenceSchema.Type.BOOLEAN || it.key.contains("sound")) ways else words, it) }
                    } else {
                        val card = groupCard(content, if(page == "核心功能") "基础设置" else page)
                        items.forEach { addFieldRow(card, it) }
                    }
                    if(page == "回复设置" && red) content.addView(text(
                        "保存这里的回复设置会统一群聊与私聊；独立模板仍以模板为准。",12f,secondary))
                    if(page == "回复设置" && transfer) {
                        val replies = groupCard(content, "多步回复")
                        fields.filter { it.jsonKind == "replies" }.forEach { field ->
                            action(replies, label(field.key).replace("文字回复", "回复步骤"), replyListSummary(field.key)) { replyList(field.key) }
                        }
                    }
                }
            }
            // Keep confirmed save/error feedback; rendering must not overwrite the save result.
            // post may run before the rebuilt content has its new bounds. In that case,
            // wait for layout rather than clamping the remembered home position to zero.
            fun restorePosition() {
                if (generation != renderGeneration || selectedPage != renderedPage || !dialog.isShowing || pendingScrollPosition == null) return
                if (content.isLayoutRequested || scroll.isLayoutRequested) return
                scroll.scrollTo(0, previousScroll)
                pageScrollPositions[renderedPage] = scroll.scrollY
                pendingScrollPosition = null
                scrollRestoreLayoutListener?.let { if (scroll.viewTreeObserver.isAlive) scroll.viewTreeObserver.removeOnGlobalLayoutListener(it) }
                scrollRestoreLayoutListener = null
            }
            scrollRestoreLayoutListener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
                scroll.post { restorePosition() }
            }.also { scroll.viewTreeObserver.addOnGlobalLayoutListener(it) }
            scroll.post { restorePosition() }
        }

        private fun addFieldRow(card: LinearLayout, field: PaymentPreferenceSchema.Field) {
            if (field.key in unsupportedRuntime) {
                addRow(card, row(label(field.key), "暂未适配 · 不可开启").apply { isEnabled = false; alpha = .55f })
                return
            }
            val current = value(field)
            if (field.key == "hb_notify_sound_uri" || field.key == "transfer_notify_sound_uri") {
                action(card, label(field.key), if (current.toString().isBlank()) "未选择 · 点击从系统音频选择器授权" else "已选择 · 点击更换系统音频") {
                    chooseSound(field.key)
                }
                return
            }
            if (field.type == PaymentPreferenceSchema.Type.BOOLEAN) {
                val switch = CapsuleSwitch(activity).apply {
                    useModuleTrackColor = false; onColor = track
                    setConfirmedChecked(current as Boolean)
                    contentDescription = label(field.key)
                    onToggle = { checked -> commitReplyOptions(mapOf(field.key to checked)) { render() } }
                }
                val hint = description(field.key).takeUnless { it == "只在保存确认成功后生效" }.orEmpty()
                val row = row(label(field.key), hint)
                row.addView(switch, LinearLayout.LayoutParams(dp(56), dp(48)))
                row.background = touchBackground(surface)
                row.setOnClickListener { if (!busy && live()) switch.performClick() }
                addRow(card, row)
            } else {
                val options = choices(field.key)
                val summary = options?.firstOrNull { it.first == current }?.second ?: display(field.key, current)
                action(card, label(field.key), summary) {
                    if (isList(field.key) && pickTargets != null) {
                        pickTargets.invoke(RedPacketRuleConfig.splitTokens(current.toString())) { chosen ->
                            activity.runOnUiThread {
                                if (live()) commit(mapOf(field.key to chosen.map { it.first.trim() }.filter { it.isNotBlank() }.distinct().joinToString("|"))) { if (it) render() }
                            }
                        }
                    } else if (options != null) {
                        AlertDialog.Builder(dialog.context).setTitle(label(field.key))
                            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), options.indexOfFirst { it.first == current }) { d, index ->
                                d.dismiss()
                                val selected = options[index].first
                                if (field.key.endsWith("notify_sound_mode") && selected == 1) {
                                    chooseSound(field.key.removeSuffix("mode") + "uri")
                                } else commitReplyOptions(selectionUpdates(field.key, selected)) { render() }
                            }.setNegativeButton("取消", null).show()
                    } else editField(field)
                }
            }
        }

        private fun chooseSound(uriKey: String) {
            val picker = pickSound
            if (picker == null) { toast("系统音频选择器尚未连接，原设置未改变"); return }
            val modeKey = uriKey.removeSuffix("uri") + "mode"
            val beforeUri = string(uriKey)
            val beforeMode = fields.firstOrNull { it.key == modeKey }?.let(::value)
            picker.invoke(activity) { uri -> activity.runOnUiThread {
                if (!live() || busy || uri.length > 16_384 || !uri.startsWith("content://")) return@runOnUiThread
                if (string(uriKey) != beforeUri || fields.firstOrNull { it.key == modeKey }?.let(::value) != beforeMode) {
                    toast("提示音设置已变化，未覆盖较新的设置"); return@runOnUiThread
                }
                commit(mapOf(uriKey to uri, modeKey to 1)) { if (it) render() }
            } }
        }

        private fun editField(field: PaymentPreferenceSchema.Field) {
            val input = edit(value(field).toString(), !isSecond(field.key) && (field.type != PaymentPreferenceSchema.Type.STRING || isAmount(field.key)))
            val box = column().apply { setPadding(dp(20), dp(6), dp(20), 0); addView(text(description(field.key), 13f, secondary)); addView(input) }
            val d = AlertDialog.Builder(dialog.context).setTitle(label(field.key)).setView(box).setPositiveButton("保存", null).setNegativeButton("取消", null).create()
            d.setOnShowListener {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    try {
                        val raw = input.text.toString()
                        val parsed: Any = when (field.type) {
                            PaymentPreferenceSchema.Type.INT -> if (isSecond(field.key)) parseSecond(raw) else raw.trim().toInt()
                            PaymentPreferenceSchema.Type.LONG -> raw.trim().toLong()
                            else -> if (isList(field.key)) normalizeIds(raw) else raw
                        }
                        val updates = editedUpdates(field.key, parsed)
                        PaymentPreferenceSchema.sanitize(feature, updates)
                        enableTree(box, false); d.setCancelable(false)
                        d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                        d.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                        commitReplyOptions(updates) { success ->
                            enableTree(box, true); d.setCancelable(true)
                            d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            d.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                            if (success) { d.dismiss(); render() }
                        }
                    } catch (e: Exception) { input.error = e.message ?: "请输入合法数值" }
                }
            }
            if (isSecond(field.key)) input.setText(formatSecond((value(field) as Number).toInt()))
            d.show()
        }

        private fun selectionUpdates(key: String, selected: Any): Map<String, Any> = buildMap {
            put(key, selected)
            // Hchat's no-delay action also clears the duration; mode alone is not sufficient.
            if (key == "hb_auto_delay_mode" && selected == 0) { put("hb_auto_delay_value", 0); put("hb_auto_delay_unit", 0) }
            if (key == "transfer_delay_mode" && selected == 0) put("transfer_delay_ms", 0L)
        }
        private fun editedUpdates(key: String, parsed: Any): Map<String, Any> = buildMap {
            put(key, parsed)
            if (key == "hb_auto_delay_value" && (parsed as Number).toLong() > 0) put("hb_auto_delay_mode", 2)
            if (key == "transfer_delay_ms" && (parsed as Number).toLong() > 0) put("transfer_delay_mode", 2)
        }

        private fun commitReplyOptions(updates:Map<String,Any>, finished:(Boolean)->Unit) {
            if(busy || !live()) { finished(false); return }
            val patch=try {
                if(red) RedPacketRuleConfig.simpleTextReplyUpdates(prefs.all,updates) else updates
            } catch(error:Exception) { toast(error.message ?: "回复设置格式错误"); finished(false); return }
            if(patch==updates) { commit(updates,finished); return }
            // Explicit confirmation only on a user save; never migrate on opening/rendering.
            val prompt=AlertDialog.Builder(dialog.context).setTitle("保存普通文字回复？")
                .setMessage("将用“回复文字”统一全局群聊和私聊的文字及延迟，替换旧的全局空列表或多步设置。独立模板和会话绑定不改，不会补发旧消息。")
                .setPositiveButton("保存") { _, _ -> commit(patch,finished) }
                .setNegativeButton("取消") { _, _ -> finished(false) }.create()
            prompt.setOnCancelListener { finished(false) }
            prompt.show()
        }

        private fun commit(updates: Map<String, Any>, finished: (Boolean) -> Unit) {
            if (busy || !live()) { finished(false); return }
            if(com.luckycry.blackearstud.payment.PaymentSettingsSnapshot.fingerprint(feature,prefs.all) != expectedSettings) {
                toast("配置已被其它页面或新群保护更新，请退出本设置页后重新打开；旧草稿未保存")
                finished(false);return
            }
            val clean = try {
                val cleaned = PaymentPreferenceSchema.sanitize(feature, updates)
                val merged = fields.associate { it.key to value(it) } + cleaned
                fun number(key: String) = (merged[key] as? Number)?.toLong() ?: 0L
                if (updates.keys.any { it.contains("delay_random") }) {
                    val prefix = if (red) "hb_auto_delay_random_" else "transfer_delay_random_"
                    require(number(prefix + "min") <= number(prefix + "max")) { "随机最小延迟不能大于最大延迟，请先调整最大值" }
                }
                listOf("hb_auto_delay_value" to "hb_auto_delay_unit", "gift_delay_value" to "gift_delay_unit", "hb_reply_delay_value" to "hb_reply_delay_unit").forEach { (valueKey, unitKey) ->
                    if (valueKey in merged && (valueKey in updates || unitKey in updates)) {
                        require(number(valueKey) * (if (number(unitKey) == 1L) 1000L else 1L) <= 600_000L) { "换算后延迟不能超过600000毫秒" }
                    }
                }
                cleaned
            } catch (e: Exception) {
                toast(e.message ?: "设置格式错误"); finished(false); return
            }
            busy = true; enableTree(content, false); dialog.setCancelable(false)
            feedback.text = "正在保存，请稍候…"
            try {
                save(feature, clean,expectedSettings) { success -> activity.runOnUiThread {
                    busy = false
                    if(success) {
                        expectedSettings=com.luckycry.blackearstud.payment.PaymentSettingsSnapshot.fingerprint(feature,prefs.all)
                        draftEpoch++
                    }
                    if (live()) {
                        enableTree(content, true); dialog.setCancelable(true)
                        feedback.text = if (success) "设置已确认保存" else "保存失败，原设置未改变，请重试"
                        if (!success) toast("保存失败，原设置未改变")
                        finished(success)
                    }
                } }
            } catch (_: Exception) {
                busy = false; enableTree(content, true); dialog.setCancelable(true)
                feedback.text = "保存失败，原设置未改变"; toast("保存失败，原设置未改变"); finished(false)
            }
        }

        private fun array(key: String): JSONArray = runCatching { JSONArray(string(key).ifBlank { "[]" }) }.getOrElse { JSONArray() }
        private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).mapNotNull(array::optJSONObject)
        private fun replacement(array: JSONArray, index: Int, item: JSONObject?): JSONArray = JSONArray().apply {
            for (i in 0 until array.length()) if (i != index) put(array.get(i)) else if (item != null) put(item)
            if (index < 0 && item != null) put(item)
        }

        private fun templateList() {
            val values = array(templateKey)
            val names = objects(values).map { "${if (it.optBoolean("enabled")) "●" else "○"} ${it.optString("name", "未命名模板")}" } + "＋ 新建模板"
            AlertDialog.Builder(dialog.context).setTitle("规则模板").setItems(names.toTypedArray()) { _, index ->
                if (index == values.length()) templateEditor(values, -1, JSONObject())
                else {
                    val item = values.getJSONObject(index)
                    AlertDialog.Builder(dialog.context).setTitle(item.optString("name")).setItems(arrayOf("编辑规则与回复", "批量应用到聊天", "删除")) { _, action ->
                        when (action) {
                            0 -> templateEditor(values, index, JSONObject(item.toString()))
                            1 -> applyTemplateToChats(item.optString("id"))
                            else -> deleteTemplate(values, index, item.optString("id"))
                        }
                    }.setNegativeButton("取消", null).show()
                }
            }.setNegativeButton("返回", null).show()
        }

        private fun deleteTemplate(values: JSONArray, index: Int, id: String) {
            val bound = objects(array(bindingKey)).count { it.optString("templateId") == id }
            if (bound > 0 || string(defaultKey) == id) { toast("此模板仍被默认规则或聊天绑定使用，请先解除绑定"); return }
            AlertDialog.Builder(dialog.context).setTitle("删除模板？").setMessage("此操作只删除未使用的规则模板。")
                .setPositiveButton("删除") { _, _ -> commit(mapOf(templateKey to replacement(values, index, null).toString())) { if (it) render() } }
                .setNegativeButton("取消", null).show()
        }

        private data class JsonField(val key: String, val title: String, val default: Any, val options: List<Pair<Any, String>>? = null)
        private fun ruleFields(): List<JsonField> = buildList {
            add(JsonField("name", "模板名称", "新模板")); add(JsonField("enabled", "启用此模板", false))
            if (red) { add(JsonField("grabMode", "抢包模式", 1, choices("hb_grab_mode"))); add(JsonField("skipSelf", "跳过自己的红包", false)) }
            add(JsonField("delayMode", "延迟模式", 0, delayChoices)); add(JsonField("delayMs", "固定／自定义延迟（毫秒）", 0L))
            add(JsonField("randomMinMs", "随机最小延迟（毫秒）", 0L)); add(JsonField("randomMaxMs", "随机最大延迟（毫秒）", 0L))
            if (transfer) {
                add(JsonField("receiveAccount", "收款位置", "default")); add(JsonField("refundRejected", "拒收时退回", false))
                add(JsonField("listMode", "名单模式", 0, listChoices)); add(JsonField("whitelist", "白名单（会话 ID）", "")); add(JsonField("blacklist", "黑名单（会话 ID）", ""))
                add(JsonField("amountEnabled", "启用金额规则", false)); add(JsonField("amountCondition", "金额条件", 1, amountChoices))
                add(JsonField("amountValue", "金额（元）", "0")); add(JsonField("amountAction", "金额规则动作", 0, actionChoices))
            }
            add(JsonField("keywordMode", "关键词规则", 0, keywordChoices)); add(JsonField("keywords", "关键词（用 | 分隔）", ""))
            add(JsonField("quietEnabled", "禁收时段", false)); add(JsonField("quietStartSecond", "禁收开始（HH:mm:ss）", 0)); add(JsonField("quietEndSecond", "禁收结束（HH:mm:ss）", 0))
            if (red) {
                add(JsonField("replyMode", "回复方式", 0, listOf(0 to "不回复", 1 to "文字回复", 2 to "文字并 @ 发送人")))
                add(JsonField("replyText", "回复文字", "谢谢老板")); add(JsonField("replyDelayMs", "回复延迟（毫秒）", 0L)); add(JsonField("replyRandom", "回复附加随机延迟", false))
            }
            add(JsonField("notificationConfigured", "单独覆盖此模板的通知设置", false))
            add(JsonField("notifySystemEnabled", "系统通知", false)); add(JsonField("notifyToastEnabled", "界面提示", false)); add(JsonField("notifySoundEnabled", "系统提示音", false)); add(JsonField("notifyVibrateEnabled", "振动", false))
            add(JsonField("notifySoundUri", "提示音文件（系统音频选择器）", ""))
            add(JsonField("announceEnabled", "语音播报（系统 TTS）", false)); add(JsonField("announceText", "播报文字", if (red) "抢到红包 {amount} 元" else "收到转账 {amount} 元"))
            add(JsonField("notifyText", "通知文字", if (red) "抢到红包 {amount} 元" else "已收款 {amount} 元"))
            add(JsonField("notifyToastText", "界面提示文字", if (red) "抢到红包 {amount} 元" else "已收款 {amount} 元"))
            if (red) { add(JsonField("notifyFailedSystemEnabled", "失败系统通知", false)); add(JsonField("notifyFailedToastEnabled", "失败界面提示", false)); add(JsonField("notifyFailedText", "失败通知文字", "未抢到红包")); add(JsonField("notifyFailedToastText", "失败提示文字", "未抢到红包")) }
        }

        private fun templateEditor(values: JSONArray, index: Int, draft: JSONObject) {
            if (!draft.has("id")) draft.put("id", UUID.randomUUID().toString())
            val editableFields = ruleFields().filterNot { it.key in setOf("replyMode", "replyText", "replyDelayMs", "replyRandom") }
            jsonForm("编辑规则模板", draft, editableFields, extra = { box -> ruleReplyActions(box, draft) }) { item, done ->
                if (item.optInt("delayMode") != 2) item.put("delayMs", 0L)
                val updated = replacement(values, index, item)
                commit(mapOf(templateKey to updated.toString())) { ok -> done(ok); if (ok) render() }
            }
        }

        private fun chooseDefault() {
            val items = objects(array(templateKey))
            val ids = listOf("") + items.map { it.optString("id") }
            val labels = listOf("使用全局规则") + items.map { it.optString("name") }
            AlertDialog.Builder(dialog.context).setTitle("默认规则模板")
                .setSingleChoiceItems(labels.toTypedArray(), ids.indexOf(string(defaultKey))) { d, index ->
                    d.dismiss(); commit(mapOf(defaultKey to ids[index])) { if (it) render() }
                }.setNegativeButton("取消", null).show()
        }

        private fun bindingList() {
            val values = array(bindingKey)
            val box = column().apply { setPadding(dp(12), dp(6), dp(12), dp(8)) }
            val query = edit("", false).apply { hint = "搜索名称或会话 ID"; setSingleLine(true) }
            box.addView(query)
            val tabs = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val list = column()
            val scroll = ScrollView(activity).apply { addView(list) }
            box.addView(tabs); box.addView(scroll, LinearLayout.LayoutParams(-1, dp(360)))
            var category = 0
            lateinit var d: AlertDialog
            fun refreshList() {
                list.removeAllViews()
                val term = query.text.toString().trim()
                var count = 0
                objects(values).forEachIndexed { index, item ->
                    val id = item.optString("targetId")
                    val name = item.optString("label").ifBlank { id }
                    val group = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")
                    if ((category == 1 && !group) || (category == 2 && group)) return@forEachIndexed
                    if (term.isNotEmpty() && !name.contains(term, true) && !id.contains(term, true)) return@forEachIndexed
                    count++
                    action(list, "${if (item.optBoolean("enabled")) "●" else "○"} $name", id) {
                        d.dismiss(); bindingActions(values, index)
                    }
                }
                if (count == 0) list.addView(text("没有匹配的聊天绑定", 14f, secondary))
            }
            listOf("全部", "群聊", "好友").forEachIndexed { index, name ->
                tabs.addView(button(name) { category = index; refreshList() }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            query.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refreshList() }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            box.addView(button("＋ 选择聊天批量绑定") {
                d.dismiss()
                if (pickTargets != null) pickTargets.invoke(emptyList()) { selected ->
                    activity.runOnUiThread { if (live() && selected.isNotEmpty()) createBindings(array(bindingKey), selected) }
                } else bindingEditor(values, -1, JSONObject())
            })
            d = AlertDialog.Builder(dialog.context).setTitle("适用聊天").setView(box).setNegativeButton("返回", null).create()
            refreshList(); d.show()
        }

        private fun bindingActions(values: JSONArray, index: Int) {
            val choices = if (red) arrayOf("编辑绑定", "单独覆盖规则与回复", "删除绑定") else arrayOf("编辑绑定", "删除绑定")
            AlertDialog.Builder(dialog.context).setTitle("聊天绑定").setItems(choices) { _, action ->
                when {
                    action == 0 -> bindingEditor(values, index, JSONObject(values.getJSONObject(index).toString()))
                    red && action == 1 -> overrideEditor(values, index)
                    else -> AlertDialog.Builder(dialog.context).setTitle("删除此绑定？").setMessage("删除后此会话将使用默认规则。")
                        .setPositiveButton("删除") { _, _ -> commit(mapOf(bindingKey to replacement(values, index, null).toString())) { if (it) render() } }
                        .setNegativeButton("取消", null).show()
                }
            }.setNegativeButton("取消", null).show()
        }

        private fun applyTemplateToChats(templateId: String) {
            val picker = pickTargets
            if (picker == null) { toast("真实联系人选择器尚未连接，请在适用聊天中编辑已有绑定"); return }
            val current = objects(array(bindingKey)).filter { it.optString("templateId") == templateId }.map { it.optString("targetId") }
            picker.invoke(current) { selected -> activity.runOnUiThread {
                if (!live() || selected.isEmpty()) return@runOnUiThread
                AlertDialog.Builder(dialog.context).setTitle("批量应用模板？")
                    .setMessage("将为选中的 ${selected.size} 个真实会话启用此模板；选中会话的单独覆盖规则会改为此模板。未选中的会话不变。")
                    .setPositiveButton("应用") { _, _ ->
                        val merged = linkedMapOf<String, JSONObject>()
                        objects(array(bindingKey)).forEach { merged[it.optString("targetId")] = it }
                        selected.forEach { (raw, label) ->
                            val id = raw.trim()
                            if (id.isNotBlank()) merged[id] = JSONObject().put("id", id).put("targetId", id).put("label", label.ifBlank { id }).put("enabled", true).put("templateId", templateId)
                        }
                        val next = JSONArray().apply { merged.values.forEach { put(it) } }
                        commit(mapOf(bindingKey to next.toString())) { if (it) render() }
                    }.setNegativeButton("取消", null).show()
            } }
        }

        private fun overrideEditor(values: JSONArray, index: Int) {
            val binding = JSONObject(values.getJSONObject(index).toString())
            val existing = binding.optJSONObject("overrideRule")
            val source = objects(array(templateKey)).firstOrNull { it.optString("id") == binding.optString("templateId") }
            val draft = JSONObject((existing ?: source ?: JSONObject()).toString())
            if (!draft.has("id")) draft.put("id", UUID.randomUUID().toString())
            if (!draft.has("name")) draft.put("name", binding.optString("label").ifBlank { "聊天单独规则" })
            val fields = ruleFields().filterNot { it.key in setOf("replyMode", "replyText", "replyDelayMs", "replyRandom") }
            jsonForm("聊天单独覆盖规则", draft, fields, extra = { box -> ruleReplyActions(box, draft) }) { item, done ->
                if (item.optInt("delayMode") != 2) item.put("delayMs", 0L)
                binding.put("customRules", true).put("overrideRule", item)
                commit(mapOf(bindingKey to replacement(values, index, binding).toString())) { ok -> done(ok); if (ok) render() }
            }
        }

        private fun createBindings(values: JSONArray, selected: List<Pair<String, String>>) {
            val templates = objects(array(templateKey))
            val ids = listOf("") + templates.map { it.optString("id") }
            val names = listOf("使用默认规则") + templates.map { it.optString("name") }
            AlertDialog.Builder(dialog.context).setTitle("为 ${selected.size} 个聊天选择模板")
                .setItems(names.toTypedArray()) { _, choice ->
                    val merged = linkedMapOf<String, JSONObject>()
                    objects(values).forEach { merged[it.optString("targetId")] = it }
                    selected.forEach { (rawId, name) ->
                        val id = rawId.trim()
                        if (id.isNotBlank()) merged[id] = JSONObject().put("id", id).put("targetId", id)
                            .put("label", name.ifBlank { id }).put("enabled", true).put("templateId", ids[choice])
                    }
                    val next = JSONArray().apply { merged.values.forEach { put(it) } }
                    commit(mapOf(bindingKey to next.toString())) { if (it) render() }
                }.setNegativeButton("取消", null).show()
        }

        private fun bindingEditor(values: JSONArray, index: Int, draft: JSONObject) {
            if (red && draft.optBoolean("customRules")) {
                toast("此绑定使用单独覆盖规则，编辑将保留已有覆盖规则；如需改用模板，请先关闭单独覆盖规则")
            }
            val templates = objects(array(templateKey))
            val fields = mutableListOf(
                JsonField("label", "聊天备注", ""), JsonField("targetId", "群或私聊会话 ID", ""),
                JsonField("enabled", "启用此聊天", false),
                JsonField("templateId", "使用模板", "", listOf< Pair<Any, String>>("" to "使用默认规则") + templates.map { it.optString("id") to it.optString("name") })
            )
            if (red) fields.add(JsonField("customRules", "保留已有单独覆盖规则", false))
            jsonForm("编辑聊天绑定", draft, fields) { item, done ->
                val target = item.optString("targetId").trim()
                if (target.isBlank()) { toast("请填写真实会话 ID"); done(false); return@jsonForm }
                item.put("targetId", target).put("id", target)
                if (red && item.optBoolean("customRules") && item.optJSONObject("overrideRule") == null) {
                    toast("没有已有覆盖规则，请选择模板，不要开启此项"); done(false); return@jsonForm
                }
                commit(mapOf(bindingKey to replacement(values, index, item).toString())) { ok -> done(ok); if (ok) render() }
            }
        }

        /** Nested reply edits mutate only this rule draft; the enclosing rule Save publishes atomically. */
        private fun ruleReplyActions(parent: LinearLayout, draft: JSONObject) {
            val card = groupCard(parent, "此规则的多步文字回复")
            fun privateSteps(): JSONArray {
                draft.optJSONArray("replySteps")?.let { return it }
                val mode = draft.optInt("replyMode", 0)
                val content = draft.optString("replyText")
                return JSONArray().apply {
                    if (mode in 1..2 && content.isNotBlank()) put(JSONObject().put("id", UUID.randomUUID().toString())
                        .put("mode", mode).put("content", content).put("delayMs", draft.optLong("replyDelayMs", 0L)).put("random", draft.optBoolean("replyRandom")))
                }
            }
            fun redraw() {
                card.removeAllViews()
                val privateValues = privateSteps()
                action(card, "私聊回复步骤", "${privateValues.length()} 步；支持编辑、上下移动和删除") {
                    draftReplyList("私聊回复", { privateSteps() }) { next ->
                        draft.put("replySteps", next)
                        val first = next.optJSONObject(0)
                        if (red) draft.put("replyMode", first?.optInt("mode") ?: 0).put("replyText", first?.optString("content").orEmpty())
                            .put("replyDelayMs", first?.optLong("delayMs") ?: 0L).put("replyRandom", first?.optBoolean("random") ?: false)
                        redraw()
                    }
                }
                val group = draft.optJSONArray("groupReplySteps")
                action(card, "群聊回复步骤", if (group == null) "继承私聊回复" else "${group.length()} 步（独立）") {
                    AlertDialog.Builder(dialog.context).setTitle("群聊回复")
                        .setItems(arrayOf("独立编辑群聊回复", "继承私聊回复")) { _, choice ->
                            if (choice == 1) { draft.remove("groupReplySteps"); redraw() }
                            else draftReplyList("群聊回复", { draft.optJSONArray("groupReplySteps") ?: privateSteps() }) { next -> draft.put("groupReplySteps", next); redraw() }
                        }.setNegativeButton("取消", null).show()
                }
                card.addView(text("以上改动仅在本模板／覆盖规则点击保存并成功后生效。取消整个表单将丢弃这些草稿。支持文字／@、图片、AMR-NB／PCM16 WAV及系统可解码的常见音频导入、H.264视频、缓存表情、文件和type5网页／type3外链音乐卡片；各类型限制见编辑页，结果未知会停止后续步骤。", 12f, secondary))
            }
            redraw()
        }

        private fun draftReplyList(title: String, read: () -> JSONArray, changed: (JSONArray) -> Unit) {
            val values = JSONArray(read().toString())
            val labels = objects(values).mapIndexed { index, item -> "${index + 1}. ${item.optString("content").take(40)}" } + "＋ 添加文字步骤"
            fun editStep(index: Int) {
                val draft = if (index < 0) JSONObject().put("id", UUID.randomUUID().toString()).put("mode", 1) else JSONObject(values.getJSONObject(index).toString())
                editReplyDraft("编辑回复步骤", draft, index < 0) { item, done ->
                    changed(replacement(values, index, item)); done(true)
                }
            }
            AlertDialog.Builder(dialog.context).setTitle("$title（规则草稿）").setItems(labels.toTypedArray()) { _, index ->
                if (index == values.length()) editStep(-1)
                else AlertDialog.Builder(dialog.context).setTitle("步骤 ${index + 1}").setItems(arrayOf("编辑", "上移", "下移", "删除")) { _, choice ->
                    when (choice) {
                        0 -> editStep(index)
                        1, 2 -> {
                            val target = index + if (choice == 1) -1 else 1
                            if (target in 0 until values.length()) {
                                val steps = objects(values).toMutableList(); java.util.Collections.swap(steps, index, target)
                                changed(JSONArray().apply { steps.forEach { put(it) } })
                                draftReplyList(title, read, changed)
                            } else toast("已在列表边界")
                        }
                        else -> AlertDialog.Builder(dialog.context).setTitle("删除草稿中的此步骤？").setPositiveButton("删除") { _, _ -> changed(replacement(values, index, null)); draftReplyList(title, read, changed) }.setNegativeButton("取消", null).show()
                    }
                }.setNegativeButton("取消", null).show()
            }.setNegativeButton("返回规则草稿", null).show()
        }

        private fun replyListSummary(key:String):String {
            val groupKey=key=="hb_reply_group_items_v1" || key=="transfer_reply_group_items_v1"
            if(groupKey && !prefs.contains(key)) return "未自定义 · 继承私聊有效步骤"
            val raw=string(key)
            if(raw.isBlank()) return if(groupKey) "已保存空值 · 群聊不回复" else "未自定义 · 使用普通回复设置"
            val parsed=runCatching { JSONArray(raw) }.getOrNull() ?: return "列表不可解析 · 不回复"
            return if(parsed.length()==0) "明确0步 · 不回复（覆盖普通文字）" else "${parsed.length()} 个自定义步骤 · 覆盖普通文字"
        }

        private fun replyList(key: String) {
            val values = array(key)
            val labels = objects(values).mapIndexed { i, item -> "${i + 1}. ${item.optString("content").take(40).ifBlank { "空内容" }}" } + "＋ 添加文字回复"
            AlertDialog.Builder(dialog.context).setTitle(label(key)).setItems(labels.toTypedArray()) { _, index ->
                if (index == values.length()) editReply(key, values, -1)
                else AlertDialog.Builder(dialog.context).setTitle("回复步骤 ${index + 1}")
                    .setItems(arrayOf("编辑", "上移", "下移", "删除")) { _, choice ->
                        when (choice) {
                            0 -> editReply(key, values, index)
                            1, 2 -> {
                                val next = index + if (choice == 1) -1 else 1
                                if (next !in 0 until values.length()) { toast("已在列表边界"); return@setItems }
                                val list = objects(values).toMutableList()
                                java.util.Collections.swap(list, index, next)
                                val changed = JSONArray().apply { list.forEach { put(it) } }
                                commit(mapOf(key to changed.toString())) { if (it) { render(); replyList(key) } }
                            }
                            else -> AlertDialog.Builder(dialog.context).setTitle("删除此回复步骤？")
                                .setPositiveButton("删除") { _, _ -> commit(mapOf(key to replacement(values, index, null).toString())) { if (it) { render(); replyList(key) } } }
                                .setNegativeButton("取消", null).show()
                        }
                    }.setNegativeButton("取消", null).show()
            }.setNegativeButton("返回", null).show()
        }

        private fun editReply(key: String, values: JSONArray, index: Int) {
            val draft = if (index < 0) JSONObject().put("id", UUID.randomUUID().toString()).put("mode", 1) else JSONObject(values.getJSONObject(index).toString())
            editReplyDraft("编辑回复", draft, index < 0) { item, done ->
                commit(mapOf(key to replacement(values, index, item).toString())) { ok -> done(ok); if (ok) render() }
            }
        }

        private fun editReplyDraft(title: String, draft: JSONObject, chooseMode: Boolean,
                                   saveDraft: (JSONObject, (Boolean) -> Unit) -> Unit) {
            val modes = listOf(1 to "文字", 2 to "文字并 @ 发送人", 3 to "图片文件", 4 to "语音（文件导入转换，60秒内）",
                5 to "视频（H.264/AAC MP4，60秒内）", 6 to "已有缓存表情 MD5", 7 to "文件附件", 8 to "XML网页／外链音乐卡片（type5／3，无附件）", 9 to "当前账号收藏（含受限本地语音／视频）")
            fun open(mode: Int) {
                if (modes.none { it.first == mode }) { toast("该收藏或扩展模式尚未适配；可删除，不伪装为已发送"); return }
                draft.put("mode",mode)
                val fields = listOf(JsonField("mode","回复方式",mode,listOf(mode to modes.first { it.first == mode }.second)),
                    JsonField("content",if (mode == 6) "32位缓存表情 MD5" else "内容",""),
                    JsonField("delayMs","延迟（毫秒）",0L),JsonField("random","附加随机延迟",false))
                jsonForm(title,draft,fields) { item,done ->
                    val content = item.optString("content")
                    if (content.isBlank() || mode == 6 && !content.matches(Regex("[a-fA-F0-9]{32}"))) {
                        toast(if (mode == 6) "请输入32位十六进制MD5；仅使用微信已有缓存" else "请选择媒体或填写回复内容")
                        done(false)
                    } else if(mode == 8 && com.luckycry.blackearstud.payment.PaymentXmlCardPolicy.parse(content) == null) {
                        toast("仅支持type5网页或type3外链音乐XML；音乐须有HTTP(S)页面url和dataurl，不含附件、外部实体或本地路径"); done(false)
                    } else saveDraft(item,done)
                }
            }
            if (chooseMode) AlertDialog.Builder(dialog.context).setTitle("选择回复类型")
                .setItems(modes.map { it.second }.toTypedArray()) { _,index -> draft.put("content",""); open(modes[index].first) }
                .setNegativeButton("取消",null).show()
            else open(draft.optInt("mode",1))
        }

        /** Transactional form: draft widgets never publish before the external bridge confirms success. */
        private fun jsonForm(title: String, draft: JSONObject, fields: List<JsonField>,
                             extra: ((LinearLayout) -> Unit)? = null,
                             onSave: (JSONObject, (Boolean) -> Unit) -> Unit) {
            val box = column().apply { setPadding(dp(16), dp(8), dp(16), dp(12)) }
            var formActive = true
            val formEpoch=draftEpoch
            val getters = linkedMapOf<String, () -> Any>()
            fields.forEach { field ->
                box.addView(text(field.title, 14f, secondary))
                val initial = if (draft.has(field.key)) draft.get(field.key) else field.default
                when {
                    field.key == "content" && draft.optInt("mode") in setOf(3,4,5,7,9) -> {
                        var path = initial as String
                        var token = 0L
                        val summary = text(if (path.isBlank()) "尚未选择" else if(draft.optInt("mode")==9) "已绑定当前账号真实收藏" else "已有模块私有副本",13f,secondary)
                        box.addView(summary)
                        box.addView(button(when(draft.optInt("mode")) {3->"选择图片文件";4->"选择语音／音频文件";5->"选择MP4视频";9->"选择当前账号真实收藏";else->"选择文件附件"}) {
                            val mode=draft.optInt("mode")
                            val picker: ((Activity,Int,(String)->Unit)->Unit)? = if(mode==9)pickFavorite?.let { favorite -> { owner, _, done -> favorite(owner,done) } } else pickMedia
                            if (picker == null) toast("媒体导入器尚未连接，原步骤未改变")
                            else {
                                val generation = ++token
                                picker.invoke(activity,draft.optInt("mode")) { selected -> activity.runOnUiThread {
                                    if (formActive && live() && generation == token) {
                                        path = selected; summary.text = if(mode==9) "已选择当前账号收藏（草稿）" else "已导入模块私有副本（草稿）"
                                    }
                                } }
                            }
                        })
                        box.addView(text(if(draft.optInt("mode")==9) "只选当前账号真实收藏，不发起云端下载；语音／视频只支持已完整缓存且有完整摘要／大小的AMR-NB／H264 MP4，发送时校验。删除、换号、非本地映射或未缓存就停止，不转CDN。" else "仅导入系统选择器中选中的文件，最多25MiB。语音支持AMR-NB／PCM16 WAV，以及Android9+系统可解码的MP3／AAC／M4A／OGG／FLAC（解码后8–48kHz单/双声道、最长60秒）；转换需系统AMR编码器，不支持SILK，不保证每个文件均能转换；视频仅H.264/AAC MP4且60秒内；外层取消不保存回复，但私有副本可能保留。",12f,secondary))
                        getters[field.key] = { path }
                    }
                    field.key == "receiveAccount" -> {
                        val options=accountOptions(initial.toString())
                        val spinner=Spinner(activity).apply {
                            adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,options.map{it.second})
                            setSelection(options.indexOfFirst{it.first==initial.toString()}.coerceAtLeast(0))
                        }
                        box.addView(spinner)
                        box.addView(text(accountSelectionNote,12f,secondary))
                        getters[field.key]={options[spinner.selectedItemPosition].first}
                    }
                    field.key == "notifySoundUri" -> {
                        var selectedUri = initial as String
                        var soundMode = draft.optInt("notifySoundMode", 0)
                        var audioGeneration = 0L
                        val summary = text("", 13f, secondary)
                        fun redrawSound() { summary.text = if (soundMode == 1 && selectedUri.isNotBlank()) "已选择自定义音频（草稿）" else "使用系统提示音（草稿）" }
                        redrawSound(); box.addView(summary)
                        box.addView(button("选择自定义音频") {
                            val picker = pickSound
                            if (picker == null) toast("系统音频选择器尚未连接，规则草稿未改变")
                            else {
                                val token = ++audioGeneration
                                picker.invoke(activity) { uri -> activity.runOnUiThread {
                                    if (formActive && live() && token == audioGeneration && uri.startsWith("content://") && uri.length <= 16_384) {
                                        selectedUri = uri; soundMode = 1; redrawSound()
                                    }
                                } }
                            }
                        })
                        box.addView(button("改用系统提示音") { audioGeneration++; soundMode = 0; redrawSound() })
                        getters[field.key] = { selectedUri }
                        getters["notifySoundMode"] = { soundMode }
                        box.addView(text("文件授权由系统确认。此处只改草稿，取消整个规则表单不会保存提示音设置。", 12f, secondary))
                    }
                    field.default is Boolean -> {
                        val switch = CapsuleSwitch(activity).apply { useModuleTrackColor = false; onColor = track; setConfirmedChecked(initial as Boolean); onToggle = { setConfirmedChecked(it) } }
                        box.addView(switch); getters[field.key] = { switch.isChecked }
                    }
                    field.options != null -> {
                        val options = field.options.let { declared ->
                            if (declared.any { it.first.toString() == initial.toString() }) declared
                            else declared + (initial to "原有选项（保留）")
                        }
                        val spinner = Spinner(activity).apply {
                            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, options.map { it.second })
                            val selected = options.indexOfFirst { it.first.toString() == initial.toString() }
                            setSelection(selected.coerceAtLeast(0))
                        }
                        // Unknown persisted enum is not silently replaced just by opening the form.
                        getters[field.key] = { options[spinner.selectedItemPosition].first }
                        box.addView(spinner)
                    }
                    else -> {
                        val input = edit(if (field.key.endsWith("Second")) formatSecond((initial as Number).toInt()) else initial.toString(), !field.key.endsWith("Second") && (field.default is Number || field.key == "amountValue"))
                        box.addView(input)
                        getters[field.key] = {
                            val raw = input.text.toString()
                            when {
                                field.key.endsWith("Second") -> parseSecond(raw)
                                field.default is Long -> raw.trim().toLong().also { require(it in 0L..600_000L) { "延迟应在 0–600000 毫秒" } }
                                field.default is Int -> raw.trim().toInt()
                                field.key == "whitelist" || field.key == "blacklist" -> normalizeIds(raw)
                                else -> raw
                            }
                        }
                    }
                }
            }
            extra?.invoke(box)
            val scroll = ScrollView(activity).apply { addView(box) }
            val d = AlertDialog.Builder(dialog.context).setTitle(title).setView(scroll).setPositiveButton("保存", null).setNegativeButton("取消", null).create()
            d.setOnDismissListener { formActive = false }
            d.setOnShowListener {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    try {
                        if(!live() || formEpoch!=draftEpoch) { toast("此草稿已过期，请取消后重新编辑"); return@setOnClickListener }
                        val changed = JSONObject(draft.toString())
                        getters.forEach { (key, get) -> changed.put(key, get()) }
                        if (changed.has("name")) require(changed.optString("name").isNotBlank()) { "模板名称不能为空" }
                        if (changed.has("randomMinMs") && changed.has("randomMaxMs")) require(changed.getLong("randomMinMs") <= changed.getLong("randomMaxMs")) { "随机最大延迟不能小于最小延迟" }
                        if (changed.optBoolean("enabled")) {
                            listOf("replySteps", "groupReplySteps").forEach { key ->
                                require(objects(changed.optJSONArray(key) ?: JSONArray()).none { it.optInt("mode") !in setOf(1,2,3,4,5,6,7,8,9) }) { "收藏或扩展回复尚未适配，请先删除对应步骤，或保持规则关闭" }
                            }
                        }
                        enableTree(box, false); d.setCancelable(false)
                        d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                        d.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = false
                        onSave(changed) { success ->
                            if (d.isShowing) {
                                enableTree(box, true); d.setCancelable(true)
                                d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                                d.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                                d.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = true
                                if (success) d.dismiss()
                            }
                        }
                    } catch (e: Exception) { toast(e.message ?: "请检查输入") }
                }
            }
            d.show()
        }

        private fun group(key: String): String = when {
            key.startsWith("fake_wallet_") -> "本地显示设置"
            key.contains("notify") || key.contains("announce") -> "结果通知"
            key.contains("reply") -> "回复设置"
            key.contains("wish") -> "留言"
            key.contains("amount") || key.contains("refund") || key.contains("receive_account") -> "金额与账户"
            key.contains("delay") -> "延迟设置"
            key.contains("whitelist") || key.contains("blacklist") || key.contains("keyword") || key.endsWith("_mode") && !key.contains("grab") || key.contains("quiet") || key == "hb_keywords" -> "全局过滤"
            else -> "核心功能"
        }
        private fun label(key: String): String = labels[key] ?: run {
            val suffix = key.removePrefix("hb_").removePrefix("transfer_").removePrefix("gift_")
            suffixLabels[suffix] ?: "设置项（暂缺显示名称）"
        }
        private fun description(key: String): String = when {
            key == "hb_check_times" -> "页面就绪最多检查 3–100 次；不是统计计数，默认 10"
            key == "hb_grab_mode" -> "静默为后台请求；页面模式需要可用界面，支持情况见运行状态"
            key == "hb_block_new_group_enable" -> "新群默认排除；不意味着关闭已有群"
            key == "hb_auto_close" -> "仅影响页面流程；静默模式不创建红包页面"
            key.contains("whitelist") || key.contains("blacklist") -> "填写真实群／私聊 ID；换行、逗号或 | 分隔，保存时统一为 |"
            key.endsWith("_second") -> "本机时区，格式 HH:mm:ss；此处设置禁收时段"
            key.contains("random_min") || key.contains("random_max") || key.endsWith("_ms") -> "单位毫秒；0–600000"
            key.endsWith("notify_sound_uri") -> "从系统音频选择器授予宿主持久读取权限；取消不改变提示音"
            key.contains("time_format") -> "用于 {time}，例如 yyyy-MM-dd HH:mm:ss"
            key.contains("amount") -> "单位元，非负数，最多两位小数"
            key == "transfer_receive_account" -> accountSelectionNote
            key.contains("text") || key.contains("templates") -> "可用变量 {amount} 金额、{talker} 会话、{member} 成员、{time} 时间；不显示假成功"
            else -> "只在保存确认成功后生效"
        }
        private fun display(key: String, value: Any): String = when {
            isSecond(key) -> formatSecond((value as Number).toInt())
            isList(key) -> "${RedPacketRuleConfig.splitTokens(value.toString()).size} 个会话 ID"
            value.toString().isBlank() -> "未设置"
            else -> value.toString().take(110)
        }
        private fun isList(key: String) = key.endsWith("whitelist") || key.endsWith("blacklist")
        private fun isAmount(key: String) = key in setOf("transfer_amount_value", "fake_wallet_balance_amount", "fake_wallet_lqt_amount", "fake_wallet_business_amount")
        private fun isSecond(key: String) = key.endsWith("_second")
        private fun normalizeIds(raw: String) = RedPacketRuleConfig.splitTokens(raw).distinct().joinToString("|")
        private fun formatSecond(value: Int): String = "%02d:%02d:%02d".format(value / 3600, value / 60 % 60, value % 60)
        private fun parseSecond(raw: String): Int {
            val parts = raw.trim().split(':').map { it.toInt() }
            require(parts.size in 2..3 && parts[0] in 0..23 && parts[1] in 0..59 && (parts.size == 2 || parts[2] in 0..59)) { "请输入 HH:mm:ss 格式时间" }
            return parts[0] * 3600 + parts[1] * 60 + if (parts.size == 3) parts[2] else 0
        }
        private val accountSelectionNote = "默认沿用微信收款位置；零钱通／经营账户只是匹配规则，不代表已开通。最近账户来自本模块当前账号的有效查询响应，仅内存保留10分钟；没有历史响应就只列预设。打开此处不联网、不主动查询或收款，操作时仍用当次响应重新核实，缺失／歧义就停止。"
        private fun accountOptions(selected:String):List<Pair<Any,String>> {
            val observed=if(runCatching(isCurrent).getOrDefault(false))runCatching { receiveAccounts?.invoke().orEmpty() }.getOrDefault(emptyList()) else emptyList()
            return com.luckycry.blackearstud.payment.PaymentTransferAccountChoices.options(observed,selected).map{it.key to it.label}
        }
        private fun choices(key: String): List<Pair<Any, String>>? = when (key) {
            "transfer_receive_account" -> accountOptions(string(key))
            "hb_grab_mode" -> listOf(0 to "页面抢包", 1 to "静默抢包（后台）")
            "hb_auto_mode", "transfer_mode" -> listChoices
            "hb_kw_mode", "transfer_keyword_mode" -> keywordChoices
            "hb_auto_delay_mode", "transfer_delay_mode" -> delayChoices
            "hb_auto_delay_unit", "hb_reply_delay_unit", "gift_delay_unit" -> listOf(0 to "毫秒", 1 to "秒")
            "transfer_amount_cond" -> amountChoices
            "transfer_amount_action" -> actionChoices
            "hb_notify_sound_mode", "transfer_notify_sound_mode" -> listOf(0 to "系统提示音", 1 to "选择自定义音频")
            "fake_wallet_balance_mode_balance", "fake_wallet_balance_mode_lqt", "fake_wallet_balance_mode_business" -> listOf("fixed" to "固定显示", "increase" to "在原值上增加", "decrease" to "在原值上减少")
            else -> null
        }
        private fun live():Boolean {
            if(!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return false
            if(!runCatching(isCurrent).getOrDefault(false)) {
                dialog.dismiss()
                toast("账号或设置页面已变化，旧草稿未保存，请重新打开")
                return false
            }
            return true
        }
        private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        private fun column() = LinearLayout(dialog.context).apply { orientation = LinearLayout.VERTICAL }
        private fun text(value: String, size: Float, color: Int) = TextView(dialog.context).apply {
            text = value; textSize = size; setTextColor(color); includeFontPadding = false
            setPadding(0, dp(3), 0, dp(3))
        }
        private fun edit(value: String, numeric: Boolean) = EditText(activity).apply {
            setText(value); setTextColor(ink); setHintTextColor(secondary); textSize = 15f
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(16_384)); minHeight = dp(48)
        }
        private fun groupCard(parent: LinearLayout, title: String): LinearLayout {
            if(title.isNotBlank()) parent.addView(text(title, 12f, secondary).apply {
                setPadding(dp(4), dp(18), dp(4), dp(8))
            })
            return column().apply {
                background = rounded(surface); clipToOutline = true
                parent.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        private fun rounded(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
        private fun touchBackground(color: Int) = RippleDrawable(
            ColorStateList.valueOf(if(dark) 0x24ffffff else 0x14000000), rounded(color), rounded(Color.WHITE))
        private fun addRow(card: LinearLayout, item: View) {
            if(card.childCount > 0) card.addView(View(dialog.context).apply { setBackgroundColor(dividerColor) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(16); marginEnd = dp(16) })
            card.addView(item)
        }
        private fun row(title: String, summary: String) = LinearLayout(dialog.context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(if(summary.isBlank()) 56 else 68)
            setPadding(dp(16), dp(10), dp(12), dp(10))
            addView(column().apply {
                addView(text(title, 16f, ink).apply { setPadding(0, 0, dp(10), 0) })
                if(summary.isNotBlank()) addView(text(summary, 12f, secondary).apply {
                    maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(5), dp(10), 0)
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        private fun action(parent: LinearLayout, title: String, summary: String, action: () -> Unit) {
            addRow(parent, row(title, summary).apply {
                addView(text("›", 24f, secondary).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(20), dp(32)))
                background = touchBackground(surface); isClickable = true; isFocusable = true
                contentDescription = "$title，$summary"
                setOnClickListener { if (!busy && live()) action() }
            })
        }
        private fun button(title: String, action: () -> Unit) = Button(dialog.context).apply {
            text = title; textSize = 14f; isAllCaps = false; setTextColor(accent)
            minHeight = dp(48); minimumHeight = dp(48); stateListAnimator = null
            background = touchBackground(surface)
            setOnClickListener { if (!busy && live()) action() }
        }
        private fun toast(value: String) { Toast.makeText(activity, value, Toast.LENGTH_LONG).show() }
        private fun enableTree(view: View, enabled: Boolean) { view.isEnabled = enabled; if (view is ViewGroup) for (i in 0 until view.childCount) enableTree(view.getChildAt(i), enabled) }
    }

    private val listChoices: List<Pair<Any, String>> = listOf(0 to "全局", 1 to "只处理白名单", 2 to "排除黑名单")
    private val keywordChoices: List<Pair<Any, String>> = listOf(0 to "不启用", 1 to "必须包含关键词", 2 to "包含则排除")
    private val delayChoices: List<Pair<Any, String>> = listOf(0 to "无延迟", 1 to "随机延迟", 2 to "固定／自定义延迟")
    private val amountChoices: List<Pair<Any, String>> = listOf(0 to "大于", 1 to "小于", 2 to "等于")
    private val actionChoices: List<Pair<Any, String>> = listOf(0 to "满足条件则拒收／忽略", 1 to "仅接收满足条件")
    private val advancedUnsupported = setOf("hb_reply_type", "hb_reply_media_paths", "hb_reply_media_delay")
    private val unsupportedRuntime = setOf("hb_fake_packet_enable", "hb_fake_packet_receive_enable")
    private val labels = mapOf(
        "hb_check_times" to "页面就绪检查次数",
        "hb_auto_enable" to "自动抢红包", "hb_grab_mode" to "抢包模式", "hb_skip_self" to "跳过自己的红包", "hb_auto_close" to "自动关闭页面", "hb_block_new_group_enable" to "自动屏蔽新进群",
        "hb_auto_mode" to "全局生效范围", "hb_auto_whitelist" to "红包白名单", "hb_auto_blacklist" to "红包黑名单", "hb_kw_mode" to "关键词规则", "hb_keywords" to "关键词",
        "hb_auto_delay_mode" to "抢包延迟", "hb_auto_delay_value" to "固定延迟数值", "hb_auto_delay_unit" to "固定延迟单位", "hb_auto_delay_random_min" to "随机最小延迟（毫秒）", "hb_auto_delay_random_max" to "随机最大延迟（毫秒）",
        "hb_wish_enable" to "启用留言规则", "hb_wish_random" to "随机留言", "hb_wish_text" to "留言内容", "hb_wish_templates" to "留言列表", "hb_fake_packet_enable" to "开启假红包", "hb_fake_packet_receive_enable" to "领取假红包",
        "gift_auto_enable" to "自动抢礼物", "gift_log_enable" to "记录礼物处理日志", "gift_delay_value" to "礼物处理延迟", "gift_delay_unit" to "延迟单位",
        "transfer_auto_enable" to "自动收款", "transfer_refund_rejected" to "拒收时退回", "transfer_mode" to "收款范围", "transfer_whitelist" to "转账白名单", "transfer_blacklist" to "转账黑名单", "transfer_receive_account" to "收款位置",
        "transfer_delay_mode" to "收款延迟", "transfer_delay_ms" to "固定延迟（毫秒）", "transfer_delay_random_min" to "随机最小延迟（毫秒）", "transfer_delay_random_max" to "随机最大延迟（毫秒）",
        "transfer_amount_enable" to "启用金额规则", "transfer_amount_cond" to "金额条件", "transfer_amount_value" to "金额数值", "transfer_amount_action" to "金额规则动作", "transfer_keyword_mode" to "关键词规则", "transfer_keywords" to "转账关键词",
        "transfer_quiet_enable" to "禁收时段", "transfer_quiet_start_second" to "禁收开始时间", "transfer_quiet_end_second" to "禁收结束时间",
        "fake_wallet_balance_enable" to "启用本地余额显示", "fake_wallet_balance_enable_balance" to "修改零钱显示", "fake_wallet_balance_enable_lqt" to "修改零钱通显示", "fake_wallet_balance_enable_business" to "修改经营账户显示",
        "fake_wallet_balance_amount" to "零钱金额（元）", "fake_wallet_lqt_amount" to "零钱通金额（元）", "fake_wallet_business_amount" to "经营账户金额（元）", "fake_wallet_balance_mode_balance" to "零钱显示模式", "fake_wallet_balance_mode_lqt" to "零钱通显示模式", "fake_wallet_balance_mode_business" to "经营账户显示模式",
        "red_packet_details_enable" to "红包显示详情", "hb_reply_items_v1" to "私聊红包文字回复", "hb_reply_group_items_v1" to "群聊红包文字回复", "transfer_reply_items_v1" to "私聊收款文字回复", "transfer_reply_group_items_v1" to "群聊收款文字回复"
    )
    private val suffixLabels = mapOf(
        "notify_sound_uri" to "自定义提示音文件",
        "notify_system_enable" to "系统通知", "notify_toast_enable" to "界面提示", "notify_sound_enable" to "通知提示音", "notify_vibrate_enable" to "通知振动", "notify_sound_mode" to "提示音模式", "notify_title" to "通知标题", "notify_text" to "通知文字", "notify_toast_text" to "界面提示文字", "notify_failed_system_enable" to "失败系统通知", "notify_failed_toast_enable" to "失败界面提示", "notify_failed_title" to "失败通知标题", "notify_failed_text" to "失败通知文字", "notify_failed_toast_text" to "失败界面提示文字",
        "announce_enable" to "语音播报（系统 TTS）", "announce_text" to "语音播报文字",
        "reply_enable" to "启用文字回复", "reply_text" to "回复文字", "reply_templates" to "回复文字候选", "reply_random" to "回复附加随机延迟", "reply_custom_enable" to "自定义回复延迟", "reply_delay_value" to "回复延迟数值", "reply_delay_unit" to "回复延迟单位", "time_format" to "时间变量格式"
    )
}
