package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
    enum class Field(val key: String, val title: String, val pickerDefault: String) {
        ACCENT(ModuleColorOptions.KEY_ACCENT, "模块主题色", ModuleColorOptions.DEFAULT_ACCENT),
        TRACK(ModuleColorOptions.KEY_TRACK, "开关滑道颜色", "#3480FF"),
        COMPOSER_CAPSULE(ModuleColorOptions.KEY_COMPOSER_CAPSULE, "聊天输入栏胶囊外圈颜色", ModuleColorOptions.DEFAULT_COMPOSER_CAPSULE)
    }

    class Draft(val field: Field, initial: String) {
        var value = initial
        fun normalized(): String? = ModuleColorOptions.normalizeColor(value)
    }

    fun build(activity: Activity, root: LinearLayout, field: Field, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int,
              onSave: (Bundle) -> Unit, onCancel: () -> Unit) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        fun label(value: String) = TextView(activity).apply {
            text = value; textSize = 15f; setTextColor(secondary); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(label("手选色盘或输入 HEX。支持 #RRGGBB / #FFRRGGBB，仅保存不透明颜色；浅色和深色模式使用同一颜色。"))
        require(draft.field == field)
        val preview = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12)); setBackgroundColor(surface)
        }
        val showColor: (Int) -> Unit
        when (field) {
            Field.ACCENT -> {
                val button = Button(activity).apply { text = "主题色预览"; isClickable = false; isFocusable = false }
                preview.addView(button, LinearLayout.LayoutParams(-1, dp(52)))
                showColor = { color ->
                    button.backgroundTintList = ColorStateList.valueOf(color)
                    val brightness = Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114
                    button.setTextColor(if (brightness > 150000) Color.BLACK else Color.WHITE)
                }
            }
            Field.TRACK -> {
                val switch = CapsuleSwitch(activity).apply {
                    useModuleTrackColor = false; setConfirmedChecked(true); isClickable = false; isFocusable = false
                    contentDescription = "开关滑道颜色预览"
                }
                preview.addView(switch, LinearLayout.LayoutParams(dp(64), dp(48)))
                showColor = { color -> switch.onColor = color; switch.invalidate() }
            }
            Field.COMPOSER_CAPSULE -> {
                val outline = GradientDrawable().apply { setColor(surface); cornerRadius = dp(18).toFloat() }
                preview.addView(TextView(activity).apply {
                    text = "输入内容"; textSize = 14f; gravity = Gravity.CENTER; background = outline
                    setTextColor(ink); setPadding(dp(20), dp(8), dp(20), dp(8))
                }, LinearLayout.LayoutParams(-1, dp(40)))
                showColor = { color -> outline.setStroke(dp(2).coerceAtLeast(1), color) }
            }
        }
        root.addView(preview)
        val status = label("")
        val save = Button(activity).apply { text = "保存"; setTextColor(accent) }
        fun refresh() {
            val color = draft.normalized()?.let(Color::parseColor)
            if (color != null) showColor(color)
            status.text = if (color == null) "请填写有效的不透明 HEX 颜色后保存" else "保存后生效，其他颜色保持不变。"
            save.isEnabled = editable && color != null
        }

        root.addView(label("HEX 颜色值"))
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val input = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); hint = field.pickerDefault; setHintTextColor(secondary)
            filters = arrayOf(InputFilter.LengthFilter(9)); setText(draft.value); isEnabled = editable
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { draft.value = s?.toString().orEmpty(); refresh() }
        })
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(activity).apply {
            text = "手动选色"; setTextColor(accent); isEnabled = editable
            setOnClickListener {
                if (!editable || activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                TimeOptionsForm.showColorPicker(activity, this, field.title, input.text.toString(), field.pickerDefault,
                    ink, secondary, accent) { selected ->
                    if (!activity.isFinishing && !activity.isDestroyed && input.isAttachedToWindow) {
                        val parsed = runCatching { Color.parseColor(selected) }.getOrNull() ?: return@showColorPicker
                        input.setText(String.format(java.util.Locale.ROOT, "#%06X", parsed and 0x00ffffff))
                    }
                }
            }
        }, LinearLayout.LayoutParams(-2, dp(48)))
        root.addView(row)
        if (field == Field.ACCENT) {
            root.addView(Button(activity).apply {
                text = "恢复默认（${field.pickerDefault}）"
                setTextColor(accent); isEnabled = editable
                setOnClickListener {
                    if (!editable || activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                    input.setText(field.pickerDefault)
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(status)
        save.setOnClickListener {
            val color = draft.normalized()
            if (editable && color != null) onSave(Bundle().apply { putString(field.key, color) })
        }
        root.addView(save, LinearLayout.LayoutParams(-1, -2))
        root.addView(Button(activity).apply {
            text = "取消未保存更改"; setTextColor(accent); isEnabled = editable
            setOnClickListener { if (editable) onCancel() }
        }, LinearLayout.LayoutParams(-1, -2))
        refresh()
    }
}
