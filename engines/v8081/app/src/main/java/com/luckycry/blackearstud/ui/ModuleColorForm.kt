package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.ModuleColorOptions

/** Unsaved raw inputs stay in the session draft; previews never publish module colors. */
internal object ModuleColorForm {
    class Draft(initial: ModuleColorOptions) {
        var accent = initial.accent
        var track = initial.track
        fun options(): ModuleColorOptions? = ModuleColorOptions(accent, track).normalized()
    }
    fun build(activity: Activity, root: LinearLayout, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int,
              onSave: (Bundle) -> Unit, onCancel: () -> Unit) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        fun label(value: String) = TextView(activity).apply {
            text = value; textSize = 15f; setTextColor(secondary); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(label("手选色盘或输入 HEX。支持 #RRGGBB / #FFRRGGBB，仅保存不透明颜色；浅色和深色模式使用同一组自定义颜色。"))
        val preview = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12)); setBackgroundColor(surface)
        }
        val previewButton = Button(activity).apply { text = "主题色预览"; isClickable = false; isFocusable = false }
        preview.addView(previewButton, LinearLayout.LayoutParams(0, dp(52), 1f))
        val previewSwitch = CapsuleSwitch(activity).apply {
            useModuleTrackColor = false; setConfirmedChecked(true); isClickable = false; isFocusable = false
            contentDescription = "开关滑道颜色预览"
        }
        preview.addView(previewSwitch, LinearLayout.LayoutParams(dp(64), dp(48)))
        root.addView(preview)
        val status = label("")
        val save = Button(activity).apply { text = "保存模块颜色"; setTextColor(accent) }
        fun refresh() {
            val options = draft.options()
            val previewAccent = options?.accent?.let(Color::parseColor) ?: accent
            val previewTrack = options?.track?.let(Color::parseColor) ?: accent
            previewButton.backgroundTintList = ColorStateList.valueOf(previewAccent)
            previewButton.setTextColor(if (Color.red(previewAccent) * 299 + Color.green(previewAccent) * 587 + Color.blue(previewAccent) * 114 > 150000) Color.BLACK else Color.WHITE)
            previewSwitch.onColor = previewTrack; previewSwitch.invalidate()
            status.text = if (options == null) "请填写有效的不透明 HEX 颜色后保存" else "仅此处预览；点击保存成功后才统一应用到模块界面"
            save.isEnabled = editable && options != null
        }
        fun colorField(title: String, initial: String, changed: (String) -> Unit) {
            root.addView(label(title))
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val input = EditText(activity).apply {
                setSingleLine(true); setTextColor(ink); hint = "#3480FF"; setHintTextColor(secondary)
                filters = arrayOf(InputFilter.LengthFilter(9)); setText(initial); isEnabled = editable
            }
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun afterTextChanged(s: Editable?) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { changed(s?.toString().orEmpty()); refresh() }
            })
            row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(activity).apply {
                text = "手动选色"; setTextColor(accent); isEnabled = editable
                setOnClickListener {
                    if (!editable || activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                    TimeOptionsForm.showColorPicker(activity, this, title, input.text.toString(), "#3480FF",
                        ink, secondary, accent) { selected ->
                        if (!activity.isFinishing && !activity.isDestroyed && input.isAttachedToWindow) {
                            // Module UI cannot be transparent. The shared picker also exposes alpha;
                            // preserve its chosen RGB and explicitly normalize this setting to opaque.
                            val parsed = runCatching { Color.parseColor(selected) }.getOrNull() ?: return@showColorPicker
                            input.setText(String.format(java.util.Locale.ROOT, "#%06X", parsed and 0x00ffffff))
                        }
                    }
                }
            }, LinearLayout.LayoutParams(-2, dp(48)))
            root.addView(row)
        }
        colorField("模块主题色（按钮、导航、标题强调）", draft.accent) { draft.accent = it }
        colorField("开关滑道颜色（独立设置）", draft.track) { draft.track = it }
        root.addView(status)
        save.setOnClickListener {
            val options = draft.options()
            if (editable && options != null) onSave(Bundle().also(options::writeTo))
        }
        root.addView(save, LinearLayout.LayoutParams(-1, -2))
        root.addView(Button(activity).apply {
            text = "取消未保存更改"; setTextColor(accent); isEnabled = editable
            setOnClickListener { if (editable) onCancel() }
        }, LinearLayout.LayoutParams(-1, -2))
        refresh()
    }
}
