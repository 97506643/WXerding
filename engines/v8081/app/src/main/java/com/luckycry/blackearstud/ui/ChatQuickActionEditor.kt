package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.ChatQuickActionOptions
import kotlin.math.pow

/** Presentation for one session-owned draft. No preferences, host hooks, or implicit saves. */
internal object ChatQuickActionEditor {
    fun build(
        activity: Activity,
        root: LinearLayout,
        draft: ChatQuickActionOptions.Draft,
        enabled: Boolean,
        night: Boolean,
        ink: Int,
        secondary: Int,
        accent: Int,
        surface: Int,
        isCurrent: () -> Boolean,
        onChange: () -> Unit,
        onSave: () -> Unit,
        onCancel: () -> Unit
    ) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        val subtle = if (night) 0xFF303338.toInt() else 0xFFF1F4F8.toInt()
        val noteSurface = if (night) 0xFF252D38.toInt() else 0xFFEDF4FF.toInt()
        val danger = if (night) 0xFFF2A7B3.toInt() else 0xFFB94357.toInt()
        val dangerSurface = if (night) 0xFF3D2D34.toInt() else 0xFFFCEEF1.toInt()
        val ripple = if (night) 0x24FFFFFF else 0x12000000
        fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(radius).toFloat()
        }
        fun feedback(fill: Int, radius: Int) = RippleDrawable(
            ColorStateList.valueOf(ripple), rounded(fill, radius), rounded(Color.WHITE, radius)
        )
        fun text(value: String, size: Float, color: Int) = TextView(activity).apply {
            text = value; textSize = size; setTextColor(color)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            includeFontPadding = true
            setLineSpacing(dp(2).toFloat(), 1.05f)
        }
        fun append(view: View, gap: Int = 10) {
            root.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) })
        }
        fun note(value: String, filled: Boolean = false) {
            append(text(value, 13f, secondary).apply {
                setPadding(dp(14), dp(11), dp(14), dp(11))
                if (filled) background = rounded(noteSurface, 16)
            }, 8)
        }
        fun heading(value: String) {
            append(text(value, 15f, secondary).apply { setPadding(dp(2), dp(9), dp(2), dp(1)) }, 10)
        }
        fun badge(action: ChatQuickActionOptions.Action): FrameLayout = FrameLayout(activity).apply {
            background = rounded(ChatQuickActionIcon.badgeColor(action.semantic), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(ChatQuickActionIcon(activity, ChatQuickActionIcon.forSemantic(action.semantic), Color.WHITE),
                FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        }
        fun description(action: ChatQuickActionOptions.Action): String = when (action.semantic) {
            0 -> "选择照片或视频"
            1 -> "使用微信原生拍摄"
            2 -> "直接进入微信语音 / 视频入口"
            3 -> "打开群聊语音入口"
            4 -> "打开微信语音通话入口"
            6 -> "打开微信位置功能；发送由你在微信中操作"
            12 -> "打开微信收藏选择"
            16 -> "打开联系人名片选择"
            20 -> "打开微信文件选择"
            22 -> "打开微信音乐功能"
            else -> "微信原生功能"
        }
        fun identity(action: ChatQuickActionOptions.Action, subtitle: String): LinearLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(badge(action), LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(action.title, 17f, ink), LinearLayout.LayoutParams(-1, -2))
                addView(text(subtitle, 12f, secondary).apply { setPadding(0, dp(3), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
            }
            // The title may wrap naturally. Controls never take width from this first row.
            addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        }
        fun bindClick(view: View, active: Boolean = true, operation: () -> Unit) {
            view.isEnabled = enabled && active
            view.isFocusable = true
            view.alpha = if (view.isEnabled) 1f else .35f
            view.setOnClickListener { if (enabled && view.isEnabled && isCurrent()) operation() }
        }
        fun iconControl(label: String, kind: ChatQuickActionIcon.Kind, active: Boolean,
                        destructive: Boolean = false, operation: () -> Unit): FrameLayout = FrameLayout(activity).apply {
            contentDescription = label
            minimumHeight = dp(48); minimumWidth = dp(48)
            background = feedback(if (destructive) dangerSurface else subtle, 14)
            addView(ChatQuickActionIcon(activity, kind, if (destructive) danger else secondary),
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            bindClick(this, active, operation)
        }
        fun action(label: String, fill: Int, color: Int, operation: () -> Unit): TextView = text(label, 15f, color).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = feedback(fill, 16)
            contentDescription = label
            bindClick(this, operation = operation)
        }
        fun change(operation: () -> Boolean) { if (operation()) onChange() }

        note("修改先保留在草稿，点保存后生效。个人聊天与群聊分别保存，互不影响。", filled = true)
        heading("已选快捷项 · ${draft.ids.size}")
        if (draft.ids.isEmpty()) note("还没有已选项目。可从下方添加；保存空列表后，该类聊天会隐藏快捷栏。")
        draft.ids.forEachIndexed { index, id ->
            val item = ChatQuickActionOptions.action(id) ?: return@forEachIndexed
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, 20)
                setPadding(dp(14), dp(14), dp(14), dp(10))
                addView(identity(item, "第 ${index + 1} 项 · ${description(item)}"), LinearLayout.LayoutParams(-1, -2))
            }
            val controls = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
                setPadding(0, dp(10), 0, 0)
            }
            controls.addView(iconControl("上移${item.title}", ChatQuickActionIcon.Kind.UP, index > 0) {
                change { draft.move(id, -1) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            controls.addView(iconControl("下移${item.title}", ChatQuickActionIcon.Kind.DOWN, index + 1 < draft.ids.size) {
                change { draft.move(id, 1) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
            controls.addView(iconControl("移除${item.title}", ChatQuickActionIcon.Kind.REMOVE, true, destructive = true) {
                change { draft.toggle(id) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
            card.addView(controls, LinearLayout.LayoutParams(-1, -2))
            append(card)
        }

        val addable = ChatQuickActionOptions.selectableActions.filter {
            ChatQuickActionOptions.visible(draft.kind, it.semantic) && it.semantic !in draft.ids
        }
        heading("添加快捷项")
        if (addable.isEmpty()) note("本类聊天的可用项目已全部添加。")
        addable.forEach { item ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(12), dp(13))
                background = feedback(surface, 20)
                contentDescription = "添加${item.title}，${description(item)}"
                addView(identity(item, description(item)), LinearLayout.LayoutParams(0, -2, 1f))
                addView(ChatQuickActionIcon(activity, ChatQuickActionIcon.Kind.ADD, accent),
                    LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(10) })
                bindClick(this) { change { draft.toggle(item.semantic) } }
            }
            append(row, 8)
        }

        heading("管理与保存")
        val management = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        management.addView(action("恢复默认顺序", subtle, ink) { draft.restore(); onChange() },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        management.addView(action("全部取消", dangerSurface, danger) { draft.clear(); onChange() },
            LinearLayout.LayoutParams(0, -2, 1f))
        append(management)
        append(action("保存此类型配置", accent, contrastingText(accent), onSave))
        append(action("取消未保存修改", surface, secondary, onCancel), 8)
        note("点击后直接进入微信原生功能。语音视频可能立即呼叫，群聊语音可能直接加入会议；位置、收藏、名片和音乐后续选择/发送仍由微信处理。")

        heading("未开放的项目")
        note("以下项目只作说明，不提供快捷调用；不影响微信原来的＋菜单。")
        val unavailable = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(surface, 20)
            setPadding(dp(14), dp(3), dp(14), dp(12))
        }
        ChatQuickActionOptions.catalog.filter { it.semantic !in setOf(2, 3, 4) && !ChatQuickActionOptions.allowed(draft.kind, it.semantic) }.forEach { item ->
            val reason = item.limitation ?: when {
                item.groupOnly -> "仅在群聊中可用"
                item.personalOnly -> "仅在个人聊天中可用"
                else -> "暂未纳入安全快捷入口"
            }
            unavailable.addView(text(item.title, 14f, ink).apply { setPadding(0, dp(13), 0, dp(3)) }, LinearLayout.LayoutParams(-1, -2))
            unavailable.addView(text(reason, 12f, secondary), LinearLayout.LayoutParams(-1, -2))
        }
        append(unavailable, 8)
    }

    private fun contrastingText(color: Int): Int {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
        }
        val luminance = .2126 * linear(color ushr 16 and 255) + .7152 * linear(color ushr 8 and 255) + .0722 * linear(color and 255)
        return if (luminance > .179) 0xFF17202A.toInt() else Color.WHITE
    }
}
