package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.MomentsOptions

/** Session-owned raw draft. No preferences, native SNS records, clipboard or network side effects. */
internal object MomentsForm {
    enum class Section { NOTIFY, RETENTION, FAKE_LIKE, ADS }

    class Draft(initial: MomentsOptions) {
        var notifyUsers = initial.notifyUsers
        var notifySystem = initial.notifySystem
        var notifyToast = initial.notifyToast
        var notifyTitle = initial.notifyTitle
        var notifyContent = initial.notifyContent
        var notifyToastText = initial.notifyToastText
        var retainComments = initial.retainComments
        var retainPostNotice = initial.retainPostNotice
        var retainPostText = initial.retainPostText
        var retainCommentNotice = initial.retainCommentNotice
        var retainCommentText = initial.retainCommentText
        var fakeUseNonfriends = initial.fakeUseNonfriends
        var fakeRandomOrder = initial.fakeRandomOrder
        var fakeAutoSelect = initial.fakeAutoSelect
        var fakeAutoCount = initial.fakeAutoCount.toString()
        var fakeExcluded = initial.fakeExcluded
        var fakeHideMenu = initial.fakeHideMenu
        var fakeMenuTitle = initial.fakeMenuTitle

        fun options(): MomentsOptions? {
            val count = fakeAutoCount.toIntOrNull() ?: return null
            return MomentsOptions(notifyUsers, notifySystem, notifyToast, notifyTitle,
                notifyContent, notifyToastText, retainComments, retainPostNotice, retainPostText,
                retainCommentNotice, retainCommentText, fakeUseNonfriends, fakeRandomOrder, fakeAutoSelect,
                count, fakeExcluded, fakeHideMenu, fakeMenuTitle).takeIf { it.validated() }
        }
    }

    /** Master switch is rendered by the parent; this form writes exactly the 18 sub-option keys. */
    fun build(
        activity: Activity, root: LinearLayout, draft: Draft, section: Section, editable: Boolean,
        ink: Int, secondary: Int, accent: Int, surface: Int,
        onSave: (Bundle) -> Unit,
        onPickUsers: (initial: Set<String>, includeNonFriends: Boolean, onSelected: (Set<String>) -> Unit) -> Unit,
        onClearFake: () -> Unit, onResetFake: () -> Unit, onBack: () -> Unit
    ) {
        fun dp(value: Int) = (activity.resources.displayMetrics.density * value + .5f).toInt()
        fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
        fun live(anchor: View) = anchor.isAttachedToWindow && !activity.isFinishing && !activity.isDestroyed
        fun label(value: String, size: Int = 14, color: Int = secondary) = TextView(activity).apply {
            text = value; textSize = size.toFloat(); setTextColor(color)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); includeFontPadding = false
        }
        fun heading(title: String) {
            root.addView(label(title, 16, secondary).apply { setPadding(dp(16), dp(22), dp(16), dp(8)) })
        }
        fun card(title: String): LinearLayout {
            heading(title)
            return LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; background = rounded(surface, 24)
                setPadding(dp(16), dp(4), dp(16), dp(4))
                root.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val save = Button(activity).apply {
            text = "保存设置"; textSize = 16f; isAllCaps = false; setTextColor(Color.WHITE)
            background = rounded(accent, 18); stateListAnimator = null; minimumHeight = dp(48)
        }
        val status = label("")
        fun refreshValidity() {
            val valid = draft.options() != null
            save.isEnabled = editable && valid
            status.text = if (valid) "更改先保留在本页，点击保存后生效。" else "请检查：人数1～500、有效ID名单及文字长度。"
        }
        fun toggle(parent: LinearLayout, title: String, hint: String, checked: Boolean, changed: (Boolean) -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
            }
            val words = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; addView(label(title, 18, ink))
                addView(label(hint).apply { setPadding(0, dp(3), 0, 0) })
            }
            row.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            val control = CapsuleSwitch(activity).apply {
                onColor = accent
                setConfirmedChecked(checked); isEnabled = editable; contentDescription = title
                onToggle = { value ->
                    if (editable && live(row)) {
                        // Confirmed draft value, not a claim that disk/runtime has already changed.
                        changed(value); setConfirmedChecked(value); refreshValidity()
                    }
                }
            }
            row.addView(control, LinearLayout.LayoutParams(dp(56), dp(48)))
            row.setOnClickListener { if (editable) control.performClick() }
            parent.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        fun field(parent: LinearLayout, title: String, hint: String, initial: String, multiline: Boolean,
                  maximum: Int, numeric: Boolean = false, tokens: Boolean = false, changed: (String) -> Unit): EditText {
            val block = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(14), 0, dp(14)) }
            block.addView(label(title, 18, ink)); block.addView(label(hint).apply { setPadding(0, dp(3), 0, dp(10)) })
            val input = EditText(activity).apply {
                textSize = 16f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); includeFontPadding = false
                setTextColor(ink); setHintTextColor(secondary); isEnabled = editable
                background = rounded(if (Color.red(surface) > 160) 0xfff0f0f0.toInt() else 0xff333337.toInt(), 12)
                setPadding(dp(12), dp(10), dp(12), dp(10)); setSingleLine(!multiline)
                if (multiline) { minLines = 2; maxLines = 6; gravity = Gravity.TOP or Gravity.START }
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or
                    if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
                // Allow up to two UTF-16 units per Unicode code point; model is the authoritative bound.
                filters = arrayOf(InputFilter.LengthFilter(maximum * 2)); setText(initial)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        changed(s?.toString().orEmpty()); refreshValidity()
                    }
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            }
            block.addView(input, LinearLayout.LayoutParams(-1, -2))
            if (tokens) {
                val strip = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                MomentsOptions.templateTokens.forEach { token ->
                    strip.addView(TextView(activity).apply {
                        text = token.removeSurrounding("{", "}"); textSize = 14f; setTextColor(accent)
                        setPadding(dp(12), dp(8), dp(12), dp(8)); background = rounded(0xffe7f0ff.toInt(), 10)
                        isEnabled = editable
                        setOnClickListener {
                            if (editable && live(input)) {
                                val start = input.selectionStart.coerceAtLeast(0)
                                val end = input.selectionEnd.coerceAtLeast(start)
                                input.text.replace(start, end, token)
                            }
                        }
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
                }
                block.addView(HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; addView(strip) },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            }
            parent.addView(block, LinearLayout.LayoutParams(-1, -2))
            return input
        }
        fun picker(parent: LinearLayout, title: String, value: () -> String, includeNonFriends: () -> Boolean, selected: (String) -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(18), 0, dp(18)); isEnabled = editable
            }
            row.addView(label(title, 18, ink))
            val count = label("")
            fun update() { count.text = MomentsOptions.users(value()).size.let { if (it == 0) "未选择 · 点击设置" else "已选择 $it 个 ID · 点击修改" } }
            update(); row.addView(count, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
            row.setOnClickListener {
                if (editable && live(row)) onPickUsers(MomentsOptions.users(value()), includeNonFriends()) { users ->
                    if (live(row) && users.size <= 512 && users.all(MomentsOptions::validId)) {
                        selected(users.sorted().joinToString("\n")); update(); refreshValidity()
                    }
                }
            }
            parent.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        fun confirm(anchor: View, title: String, message: String, action: () -> Unit) {
            if (!editable || !live(anchor)) return
            val dialog = AlertDialog.Builder(activity).setTitle(title).setMessage(message)
                .setNegativeButton("取消", null).setPositiveButton("确认") { _, _ -> if (live(anchor)) action() }.create()
            val detach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { dialog.dismiss() }
            }
            anchor.addOnAttachStateChangeListener(detach)
            dialog.setOnDismissListener { anchor.removeOnAttachStateChangeListener(detach) }
            dialog.show()
        }
        fun operation(parent: LinearLayout, title: String, hint: String, warning: String, action: () -> Unit) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(18), 0, dp(18)); isEnabled = editable }
            row.addView(label(title, 18, ink)); row.addView(label(hint).apply { setPadding(0, dp(3), 0, 0) })
            row.setOnClickListener { confirm(row, title, warning, action) }
            parent.addView(row)
        }

        when (section) {
            Section.NOTIFY -> {
                val reminder = card("发布提醒")
                picker(reminder, "提醒好友", { draft.notifyUsers }, { false }) { draft.notifyUsers = it }
                toggle(reminder, "系统通知", "在通知栏显示提醒",  draft.notifySystem) { draft.notifySystem = it }
                toggle(reminder, "Toast提醒", "在微信界面短暂显示提醒", draft.notifyToast) { draft.notifyToast = it }
                val templates = card("提醒模板")
                field(templates, "通知标题", "留空使用默认标题", draft.notifyTitle, false, 2048, tokens = true) { draft.notifyTitle = it }
                field(templates, "通知内容", "留空使用发布者、类型和正文", draft.notifyContent, true, 2048, tokens = true) { draft.notifyContent = it }
                field(templates, "Toast内容", "留空使用默认提醒", draft.notifyToastText, true, 2048, tokens = true) { draft.notifyToastText = it }
            }
            Section.RETENTION -> {
                val posts = card("朋友圈")
                var postText: EditText? = null
                toggle(posts, "显示朋友圈提示", "显示自定义文案", draft.retainPostNotice) {
                    draft.retainPostNotice = it; postText?.isEnabled = editable && it
                }
                postText = field(posts, "朋友圈提示文案", "例如：已删除", draft.retainPostText, false, 80) { draft.retainPostText = it }
                postText.isEnabled = editable && draft.retainPostNotice
                val comments = card("评论")
                var commentText: EditText? = null
                toggle(comments, "朋友圈评论防撤回", "保留已缓存的评论", draft.retainComments) {
                    draft.retainComments = it; commentText?.isEnabled = editable && it && draft.retainCommentNotice
                }
                toggle(comments, "显示评论提示", "显示自定义文案", draft.retainCommentNotice) {
                    draft.retainCommentNotice = it; commentText?.isEnabled = editable && draft.retainComments && it
                }
                commentText = field(comments, "评论提示文案", "例如：已删除", draft.retainCommentText, false, 80) { draft.retainCommentText = it }
                commentText.isEnabled = editable && draft.retainComments && draft.retainCommentNotice
            }
            Section.FAKE_LIKE -> {
                val generation = card("生成方式")
                toggle(generation, "使用非好友", "仅在本地选择器中包含本机缓存的非好友联系人", draft.fakeUseNonfriends) { draft.fakeUseNonfriends = it }
                toggle(generation, "随机排序", "保存时随机排列本地点赞的显示顺序", draft.fakeRandomOrder) { draft.fakeRandomOrder = it }
                val count = field(generation, "自动勾选人数", "1～500，仅影响本地选择", draft.fakeAutoCount, false, 3, numeric = true) { draft.fakeAutoCount = it }
                count.isEnabled = editable && draft.fakeAutoSelect
                toggle(generation, "自动勾选好友", "打开本地伪集赞选择器后预选指定人数", draft.fakeAutoSelect) {
                    draft.fakeAutoSelect = it; count.isEnabled = editable && it
                }
                picker(generation, "设置排除名单", { draft.fakeExcluded }, { draft.fakeUseNonfriends }) { draft.fakeExcluded = it }
                val menu = card("长按菜单")
                toggle(menu, "隐藏长按菜单", "隐藏入口，已生成的本地点赞仍保留", draft.fakeHideMenu) { draft.fakeHideMenu = it }
                field(menu, "伪集赞自定义文本", "只替换本地长按菜单文字", draft.fakeMenuTitle, false, 40) { draft.fakeMenuTitle = it }
                val actions = card("操作")
                operation(actions, "清除伪集赞", "清空本地模拟点赞，保留功能设置", "仅清除黑耳钉保存的本地模拟点赞，不取消真实点赞。继续？", onClearFake)
                operation(actions, "恢复默认", "仅恢复本页伪集赞选项，不更改总开关或已保存点赞", "将仅重置本页七项伪集赞设置，保留总开关、提醒/防撤回设置、朋友圈左滑菜单和已保存的本地模拟点赞；不会修改真实点赞。继续？", onResetFake)
                root.addView(label("伪集赞仅在本机模拟显示，不向微信服务器点赞。", 14, secondary).apply { setPadding(dp(16), dp(12), dp(16), 0) })
            }
            Section.ADS -> {
                root.addView(label("此功能没有额外设置。仅由上方总开关控制已支持的朋友圈广告路径。", 14, secondary).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })
            }
        }
        if (section != Section.ADS) {
            root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14); bottomMargin = dp(10) })
            save.setOnClickListener {
                if (editable && live(save)) draft.options()?.let { onSave(Bundle().also(it::writeTo)) }
            }
            root.addView(save, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(Button(activity).apply {
            text = "返回"; textSize = 16f; isAllCaps = false; setTextColor(accent); background = rounded(surface, 18)
            stateListAnimator = null; minimumHeight = dp(48); setOnClickListener { if (live(this)) onBack() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        refreshValidity()
    }
}
