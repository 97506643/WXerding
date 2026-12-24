package com.luckycry.blackearstud.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.TextWatcher
import android.text.Editable
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.ComposerHintOptions
import com.luckycry.blackearstud.config.ModuleColorOptions

/** Small editor for the native voice-button placeholder; writes one validated pair. */
internal object ComposerHintForm {
    class Draft(options: ComposerHintOptions) {
        var text = options.text
        var color = options.color
    }

    fun build(activity: Activity, root: LinearLayout, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int,
              onSave: (Bundle) -> Unit, onCancel: () -> Unit) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        fun label(value: String) = TextView(activity).apply {
            text = value; textSize = 14f; setTextColor(secondary); setPadding(dp(12), dp(7), dp(12), dp(7))
        }
        root.addView(label("开启聊天分类中的“自定义转文字提示”开关后生效；关闭开关会恢复微信原文案和颜色。"))
        val preview = TextView(activity).apply {
            gravity = Gravity.CENTER; textSize = 20f; setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(24).toFloat() }
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(56)))
        val status = label("")
        val textInput = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); setHintTextColor(secondary); hint = ComposerHintOptions.DEFAULT_TEXT
            filters = arrayOf(InputFilter.LengthFilter(48)); setText(draft.text); isEnabled = editable
        }
        val save = Button(activity).apply { text = "保存文案和颜色"; setTextColor(accent); isAllCaps = false }
        fun normalizedText() = ComposerHintOptions.normalizeText(textInput.text?.toString().orEmpty())
        fun normalizedColor() = ModuleColorOptions.normalizeColor(draft.color)
        fun refresh() {
            val text = normalizedText()
            val color = normalizedColor()?.let { runCatching { Color.parseColor(it) }.getOrNull() }
            if (text != null) preview.text = text
            if (color != null) preview.setTextColor(color)
            status.text = when {
                text == null -> "提示文字不能为空，最多 48 个字符且不能包含换行或控制字符。"
                color == null -> "请填写有效的不透明 HEX 颜色。"
                else -> "预览只显示此提示样式，不会发送或修改聊天内容。"
            }
            save.isEnabled = editable && text != null && color != null
        }
        root.addView(label("提示文案（最多 48 个字符）"))
        textInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.text = s?.toString().orEmpty(); refresh() }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        root.addView(textInput, LinearLayout.LayoutParams(-1, dp(52)))
        root.addView(label("文字颜色（#RRGGBB）"))
        val colorRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val colorInput = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); setHintTextColor(secondary); hint = ComposerHintOptions.DEFAULT_COLOR
            filters = arrayOf(InputFilter.LengthFilter(9)); setText(draft.color); isEnabled = editable
        }
        colorInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.color = s?.toString().orEmpty(); refresh() }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        colorRow.addView(colorInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        colorRow.addView(Button(activity).apply {
            text = "手动选色"; setTextColor(accent); isEnabled = editable; isAllCaps = false
            setOnClickListener {
                if (!editable || activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                TimeOptionsForm.showColorPicker(activity, this, "提示文字颜色", colorInput.text.toString(), ComposerHintOptions.DEFAULT_COLOR,
                    ink, secondary, accent) { selected ->
                    if (!activity.isFinishing && !activity.isDestroyed && colorInput.isAttachedToWindow) colorInput.setText(selected)
                }
            }
        }, LinearLayout.LayoutParams(-2, dp(48)))
        root.addView(colorRow)
        root.addView(Button(activity).apply {
            text = "恢复默认文案和颜色"; setTextColor(accent); isEnabled = editable; isAllCaps = false
            setOnClickListener {
                if (!editable || activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                textInput.setText(ComposerHintOptions.DEFAULT_TEXT)
                colorInput.setText(ComposerHintOptions.DEFAULT_COLOR)
            }
        }, LinearLayout.LayoutParams(-1, -2))
        root.addView(status)
        save.setOnClickListener {
            val text = normalizedText() ?: return@setOnClickListener
            val color = normalizedColor() ?: return@setOnClickListener
            if (editable) onSave(Bundle().apply {
                putString(ComposerHintOptions.KEY_TEXT, text)
                putString(ComposerHintOptions.KEY_COLOR, color)
            })
        }
        root.addView(save, LinearLayout.LayoutParams(-1, -2))
        root.addView(Button(activity).apply {
            text = "取消未保存更改"; setTextColor(accent); isEnabled = editable; isAllCaps = false
            setOnClickListener { if (editable) onCancel() }
        }, LinearLayout.LayoutParams(-1, -2))
        refresh()
    }
}
