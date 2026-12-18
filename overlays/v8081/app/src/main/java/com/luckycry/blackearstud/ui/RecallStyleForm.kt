package com.luckycry.blackearstud.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.RecallStyleOptions

/** Draft-only controls shown directly beneath the anti-recall switch. */
internal object RecallStyleForm {
    class Draft(initial: RecallStyleOptions) {
        var size = initial.textSize.toString()
        var light = initial.lightColor
        var dark = initial.darkColor
        var notice = initial.noticeText
        fun options() = size.toFloatOrNull()?.let { RecallStyleOptions(it, light, dark, notice) }?.takeIf { it.validated() }
    }
    fun build(activity: Activity, root: LinearLayout, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int, onSave: (Bundle) -> Unit) {
        fun dp(value: Int) = (activity.resources.displayMetrics.density * value + .5f).toInt()
        fun label(value: String, size: Float = 14f, color: Int = secondary) = TextView(activity).apply {
            text = value; textSize = size; setTextColor(color); includeFontPadding = false
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(24).toFloat() }
        }
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        card.addView(label("撤回提示样式", 18f, ink))
        card.addView(label("只调整居中提示文字，不改变消息气泡标记。更改后点击保存。"),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val lightPreview = label(RecallStyleOptions().formatNotice("某人")).apply { gravity = Gravity.CENTER; setBackgroundColor(Color.WHITE) }
        val darkPreview = label(RecallStyleOptions().formatNotice("某人")).apply { gravity = Gravity.CENTER; setBackgroundColor(0xff252527.toInt()) }
        val noticeInput = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); isEnabled = editable
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(160))
            setText(draft.notice)
        }
        val sizeInput = EditText(activity).apply {
            textSize = 16f; setTextColor(ink); setSingleLine(true); isEnabled = editable
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(draft.size)
        }
        val save = Button(activity).apply { text = "保存提示样式"; isAllCaps = false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(accent); cornerRadius = dp(16).toFloat() } }
        val status = label("")
        fun refresh() {
            val options = draft.options()
            save.isEnabled = editable && options != null
            status.text = if (options == null) "提示文字最多160字且不能包含换行/控制字符；字号8～20sp，颜色需为有效HEX。用 {昵称} 代入撤回者名称。" else "保存提示样式不会更改消息防撤回开关。"
            if (options != null) {
                val sample = options.formatNotice("某人")
                lightPreview.text = sample; darkPreview.text = sample
                lightPreview.textSize = options.textSize; darkPreview.textSize = options.textSize
                lightPreview.setTextColor(Color.parseColor(options.lightColor))
                darkPreview.setTextColor(Color.parseColor(options.darkColor))
            }
        }
        card.addView(label("自定义撤回提示文字（{昵称}代入撤回者名称；留空不保存）", 16f, ink),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        card.addView(noticeInput, LinearLayout.LayoutParams(-1, -2))
        noticeInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.notice = s?.toString().orEmpty(); refresh() }
        })
        card.addView(label("字号大小（8～20 sp）", 16f, ink), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        card.addView(sizeInput, LinearLayout.LayoutParams(-1, -2))
        sizeInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.size = s?.toString().orEmpty(); refresh() }
        })
        fun colorRow(title: String, current: () -> String, fallback: String, update: (String) -> Unit) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
            val titleView = label(title, 16f, ink)
            row.addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
            val swatch = TextView(activity).apply { contentDescription = "$title，点击选择颜色"; isEnabled = editable }
            fun paint() { swatch.background = GradientDrawable().apply {
                setColor(Color.parseColor(current())); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0xffb8b8be.toInt())
            } }
            paint()
            row.addView(swatch, LinearLayout.LayoutParams(dp(48), dp(40)))
            row.setOnClickListener {
                if (editable) TimeOptionsForm.showColorPicker(activity, swatch, title, current(), fallback, ink, secondary, accent) {
                    update(it); paint(); refresh()
                }
            }
            row.addView(Button(activity).apply {
                text = "重置"; isAllCaps = false; setTextColor(accent); isEnabled = editable
                setOnClickListener { update(fallback); paint(); refresh() }
            }, LinearLayout.LayoutParams(-2, dp(48)))
            card.addView(row)
        }
        colorRow("浅色模式文字颜色", { draft.light }, RecallStyleOptions().lightColor) { draft.light = it }
        colorRow("深色模式文字颜色", { draft.dark }, RecallStyleOptions().darkColor) { draft.dark = it }
        card.addView(lightPreview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
        card.addView(darkPreview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
        card.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        save.setOnClickListener { if (editable) draft.options()?.let { onSave(Bundle().also(it::writeTo)) } }
        card.addView(save, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        refresh()
    }
}
