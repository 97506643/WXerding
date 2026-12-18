package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.luckycry.blackearstud.config.FeatureOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Session-owned draft; refreshes never overwrite unsaved raw input. No prefs/IPC. */
internal object TimeOptionsForm {
    class Draft(initial: FeatureOptions) {
        var pattern = initial.timePattern
        var position = initial.timePosition
        var size = initial.timeSize.toString()
        var lightColor = initial.timeLightColor
        var darkColor = initial.timeDarkColor
        var lightBackground = initial.timeLightBackground
        var darkBackground = initial.timeDarkBackground
        var left = initial.marginLeft.toString()
        var top = initial.marginTop.toString()
        var right = initial.marginRight.toString()
        var bottom = initial.marginBottom.toString()

        fun options(): FeatureOptions? {
            val result = FeatureOptions(timePattern = pattern, timePosition = position,
                timeSize = size.toFloatOrNull() ?: return null,
                timeLightColor = lightColor, timeDarkColor = darkColor,
                timeLightBackground = lightBackground, timeDarkBackground = darkBackground,
                marginLeft = left.toIntOrNull() ?: return null, marginTop = top.toIntOrNull() ?: return null,
                marginRight = right.toIntOrNull() ?: return null, marginBottom = bottom.toIntOrNull() ?: return null)
            return result.takeIf { it.validated() }
        }
    }

    fun build(activity: Activity, root: LinearLayout, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int,
              onSave: (Bundle) -> Unit, onBack: () -> Unit) {
        fun dp(value: Int) = (value.toDouble() * activity.resources.displayMetrics.density.toDouble())
            .takeIf { it.isFinite() }?.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble())?.toInt() ?: 0
        fun label(value: String, size: Float = 15f, color: Int = secondary) = TextView(activity).apply {
            text = value; textSize = size; setTextColor(color); setPadding(0, dp(8), 0, dp(8))
        }
        fun card(title: String): LinearLayout {
            root.addView(label(title, 18f, accent).apply { setTypeface(typeface, 1) })
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(12), dp(18), dp(14))
                background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(24).toFloat() }
            }
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            return card
        }
        val preview = card("效果预览")
        val status = label("", 13f)
        val light = label("", 12f)
        val dark = label("", 12f)
        preview.addView(light); preview.addView(dark); preview.addView(status)
        val save = Button(activity).apply { text = "保存设置"; setTextColor(Color.WHITE) }
        save.backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
        fun refreshPreview() {
            val options = draft.options()
            save.isEnabled = editable && options != null
            status.text = if (options == null) "请检查格式、HEX颜色、字号8～16sp及整数间距" else "间距接受任意整数；极端值仅在布局换算时作溢出保护。保存后重启微信生效"
            status.setTextColor(if (options == null) Color.rgb(229,57,53) else secondary)
            val timestamp = runCatching { SimpleDateFormat(draft.pattern, Locale.getDefault()).format(Date()) }
                .getOrDefault("时间格式无效")
            fun update(view: TextView, color: String, bg: String, fallback: Int) {
                view.text = timestamp
                view.textSize = draft.size.toFloatOrNull()?.takeIf { it in 8f..16f } ?: 10f
                view.setTextColor(runCatching { Color.parseColor(color) }.getOrDefault(fallback))
                view.background = GradientDrawable().apply {
                    setColor(runCatching { Color.parseColor(bg) }.getOrDefault(Color.TRANSPARENT))
                    cornerRadius = dp(8).toFloat(); setStroke(dp(1), secondary)
                }
                view.gravity = Gravity.CENTER
            }
            update(light, draft.lightColor, draft.lightBackground, Color.DKGRAY)
            update(dark, draft.darkColor, draft.darkBackground, Color.LTGRAY)
        }
        fun field(parent: LinearLayout, title: String, value: String,
                  input: Int = InputType.TYPE_CLASS_TEXT, changed: (String) -> Unit): EditText {
            parent.addView(label(title, 17f, ink))
            val view = EditText(activity).apply {
                setSingleLine(true); setTextColor(ink); setHintTextColor(secondary)
                inputType = input; filters = arrayOf(InputFilter.LengthFilter(100))
                setText(value); isEnabled = editable
            }
            view.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    changed(s?.toString().orEmpty()); refreshPreview()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            parent.addView(view, LinearLayout.LayoutParams(-1,-2))
            return view
        }
        val format = card("时间格式与位置")
        field(format, "自定义格式（yyyy年 MM月 dd日 HH:mm:ss）", draft.pattern) { draft.pattern = it }
        val position = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("消息下方", "头像上方"))
            setSelection(if (draft.position == "above_avatar") 1 else 0)
            isEnabled = editable
        }
        position.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, index: Int, id: Long) {
                (view as? TextView)?.setTextColor(ink)
                draft.position = if (index == 1) "above_avatar" else "below_message"
                refreshPreview()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        format.addView(position)
        val colors = card("颜色 · 点击色块选色")
        fun colorField(title: String, value: String, default: String, changed: (String) -> Unit) {
            var selected = value
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8)); alpha = if (editable) 1f else .55f
            }
            val summary = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val hexLabel = label(value, 13f)
            summary.addView(label(title, 17f, ink)); summary.addView(hexLabel)
            row.addView(summary, LinearLayout.LayoutParams(0, -2, 1f))
            val swatch = ColorSwatch(activity).apply {
                selectedColor = runCatching { Color.parseColor(value) }.getOrDefault(Color.parseColor(default))
                contentDescription = "$title，点击打开色盘，当前$value"
                isEnabled = editable
            }
            fun update(color: String) {
                selected = color; changed(color); hexLabel.text = color
                swatch.selectedColor = Color.parseColor(color)
                swatch.contentDescription = "$title，点击打开色盘，当前$color"
                refreshPreview()
            }
            val openPicker = {
                if (editable) showColorPicker(activity, swatch, title, selected, default,
                    ink, secondary, accent, ::update)
            }
            swatch.setOnClickListener { openPicker() }
            summary.setOnClickListener { openPicker() }
            row.addView(swatch, LinearLayout.LayoutParams(dp(54), dp(48)).apply {
                marginStart = dp(8); marginEnd = dp(8)
            })
            row.addView(Button(activity).apply {
                text = "重置"; setTextColor(accent); isEnabled = editable
                setOnClickListener { update(default) }
            }, LinearLayout.LayoutParams(-2, dp(48)))
            colors.addView(row)
        }
        val defaults = FeatureOptions()
        colorField("浅色文字", draft.lightColor, defaults.timeLightColor) { draft.lightColor = it }
        colorField("浅色背景", draft.lightBackground, defaults.timeLightBackground) { draft.lightBackground = it }
        colorField("深色文字", draft.darkColor, defaults.timeDarkColor) { draft.darkColor = it }
        colorField("深色背景", draft.darkBackground, defaults.timeDarkBackground) { draft.darkBackground = it }
        val layout = card("布局")
        layout.addView(label("上下间距控制时间行外部留白；接收消息主要由左间距控制起点，发送消息主要由右间距控制终点。另一侧控制可用宽度/换行，不一定平移文字。修改后请保存并重启微信验证。", 13f))
        val number = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        field(layout, "字体大小（8～16 sp）", draft.size, number) { draft.size = it }
        field(layout, "左间距（整数 dp）", draft.left, number) { draft.left = it }
        field(layout, "上间距（整数 dp）", draft.top, number) { draft.top = it }
        field(layout, "右间距（整数 dp）", draft.right, number) { draft.right = it }
        field(layout, "下间距（整数 dp）", draft.bottom, number) { draft.bottom = it }
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(activity).apply {
            text = "返回"; setTextColor(accent); setOnClickListener { onBack() }
        }, LinearLayout.LayoutParams(0,-2,1f))
        save.setOnClickListener {
            if (!editable) return@setOnClickListener
            val options = draft.options() ?: return@setOnClickListener
            // Style keys ONLY: toggles are saved separately by setBoolean.
            onSave(Bundle().also { options.writeTimeOptionsTo(it) })
        }
        actions.addView(save, LinearLayout.LayoutParams(0,-2,1f))
        root.addView(actions)
        refreshPreview()
    }

    /** Pure value helpers shared by the picker and its JVM boundary tests. */
    internal fun saturationValueAt(x: Float, y: Float, width: Float, height: Float): Pair<Float, Float> {
        fun fraction(value: Float, extent: Float): Float =
            if (!value.isFinite() || !extent.isFinite() || extent <= 0f) 0f else (value / extent).coerceIn(0f, 1f)
        return fraction(x, width) to (1f - fraction(y, height))
    }
    internal fun argbHex(color: Int): String = String.format(Locale.ROOT, "#%08X", color)

    internal fun showColorPicker(activity: Activity, owner: View, title: String,
                                initial: String, fallback: String, ink: Int, secondary: Int, accent: Int,
                                onConfirmed: (String) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || !owner.isAttachedToWindow) return
        fun dp(value: Int) = (value.toDouble() * activity.resources.displayMetrics.density.toDouble())
            .takeIf { it.isFinite() }?.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble())?.toInt() ?: 0
        fun caption(text: String) = TextView(activity).apply {
            this.text = text; setTextColor(secondary); textSize = 14f; setPadding(0, dp(8), 0, dp(4))
        }
        val hsv = FloatArray(3)
        val initialColor = runCatching { Color.parseColor(initial) }.getOrDefault(Color.parseColor(fallback))
        Color.colorToHSV(initialColor, hsv)
        var alpha = Color.alpha(initialColor)
        var updating = false
        var validInput = true
        var dialog: AlertDialog? = null
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(12))
        }
        val preview = ColorSwatch(activity).apply { selectedColor = initialColor }
        panel.addView(preview, LinearLayout.LayoutParams(-1, dp(42)))
        val square = SaturationValueView(activity)
        panel.addView(square, LinearLayout.LayoutParams(-1, dp(208)))
        val hueLabel = caption("色相")
        panel.addView(hueLabel)
        val hue = SeekBar(activity).apply {
            max = 360; contentDescription = "色相，0到360度"
            progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED))
                .apply { cornerRadius = dp(6).toFloat() }
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        panel.addView(hue, LinearLayout.LayoutParams(-1, dp(44)))
        val alphaLabel = caption("")
        panel.addView(alphaLabel)
        val opacity = SeekBar(activity).apply {
            max = 255; contentDescription = "不透明度，0完全透明，255完全不透明"
            thumbTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        panel.addView(opacity, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(caption("HEX（可选辅助，支持 #RRGGBB / #AARRGGBB）"))
        val hex = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); filters = arrayOf(InputFilter.LengthFilter(9))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        panel.addView(hex, LinearLayout.LayoutParams(-1, -2))
        val status = caption("拖动色盘选择颜色；透明背景需调高不透明度才能显示")
        panel.addView(status)

        fun refresh(syncHex: Boolean = true) {
            updating = true
            val color = Color.HSVToColor(alpha, hsv)
            preview.selectedColor = color
            square.setValues(hsv[0], hsv[1], hsv[2])
            hue.progress = hsv[0].toInt().coerceIn(0, 360)
            opacity.progress = alpha
            alphaLabel.text = "不透明度 ${(alpha * 100f / 255f).toInt()}%（0%透明，100%不透明）"
            val text = argbHex(color)
            if (syncHex && hex.text.toString() != text) hex.setText(text)
            status.text = "拖动色盘选择颜色；点击确认后才应用"
            status.setTextColor(secondary)
            validInput = true
            dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            updating = false
        }
        square.changed = { saturation, brightness ->
            hsv[1] = saturation; hsv[2] = brightness; refresh()
        }
        fun slider(action: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(view: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!updating && fromUser) { action(progress); refresh() }
            }
            override fun onStartTrackingTouch(view: SeekBar?) = Unit
            override fun onStopTrackingTouch(view: SeekBar?) = Unit
        }
        hue.setOnSeekBarChangeListener(slider { hsv[0] = if (it == 360) 0f else it.toFloat() })
        opacity.setOnSeekBarChangeListener(slider { alpha = it })
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updating) return
                val text = s?.toString().orEmpty()
                val color = if (Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(text))
                    runCatching { Color.parseColor(text) }.getOrNull() else null
                validInput = color != null
                dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = validInput
                if (color == null) {
                    status.text = "请输入有效的6位RGB或8位ARGB颜色"
                    status.setTextColor(Color.rgb(229, 57, 53))
                } else {
                    alpha = Color.alpha(color); Color.colorToHSV(color, hsv)
                    // Keep six-digit input editable so the user can finish an
                    // eight-digit ARGB value rather than being auto-expanded mid-typing.
                    refresh(syncHex = false)
                }
            }
        }
        hex.addTextChangedListener(watcher)
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        // Keep the square usable on small/landscape windows; its drag handler
        // temporarily prevents this scroll parent from stealing a color gesture.
        val scroll = ScrollView(activity).apply { addView(panel) }
        panel.isFocusableInTouchMode = true
        panel.requestFocus()
        val picker = AlertDialog.Builder(activity, theme).setTitle(title).setView(scroll)
            .setPositiveButton("确认") { _, _ ->
                if (validInput && owner.isAttachedToWindow && !activity.isFinishing && !activity.isDestroyed) {
                    onConfirmed(argbHex(Color.HSVToColor(alpha, hsv)))
                }
            }
            .setNegativeButton("取消", null).create()
        dialog = picker
        val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) { picker.dismiss() }
        }
        owner.addOnAttachStateChangeListener(detach)
        picker.setOnDismissListener {
            owner.removeOnAttachStateChangeListener(detach)
            hex.removeTextChangedListener(watcher)
            square.changed = null
            hue.setOnSeekBarChangeListener(null); opacity.setOnSeekBarChangeListener(null)
            dialog = null
        }
        refresh()
        picker.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        picker.show()
    }

    /** Checkerboard makes transparent text/background selections visible. */
    private class ColorSwatch(context: Context) : View(context) {
        var selectedColor: Int = Color.TRANSPARENT
            set(value) { field = value; invalidate() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cell = (8f * resources.displayMetrics.density).coerceAtLeast(1f)
            var y = 0f; var line = 0
            while (y < height) {
                var x = 0f; var column = 0
                while (x < width) {
                    paint.color = if ((line + column) % 2 == 0) Color.WHITE else 0xFFD8D8D8.toInt()
                    canvas.drawRect(x, y, x + cell, y + cell, paint)
                    x += cell; column++
                }
                y += cell; line++
            }
            paint.color = selectedColor; canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = resources.displayMetrics.density
            paint.color = 0xFF909096.toInt()
            canvas.drawRect(.5f, .5f, width - .5f, height - .5f, paint)
            paint.style = Paint.Style.FILL
        }
    }

    /** Horizontal saturation, vertical value; the hue comes from the separate slider. */
    private class SaturationValueView(context: Context) : View(context) {
        var changed: ((Float, Float) -> Unit)? = null
        private var hue = 0f
        private var saturation = 0f
        private var brightness = 1f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val inset get() = 9f * resources.displayMetrics.density
        fun setValues(h: Float, s: Float, v: Float) {
            hue = h; saturation = s; brightness = v
            contentDescription = "二维色盘，饱和度${(s * 100).toInt()}%，亮度${(v * 100).toInt()}%"
            invalidate()
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            rect.set(inset, inset, (width - inset).coerceAtLeast(inset + 1), (height - inset).coerceAtLeast(inset + 1))
            paint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.top, Color.WHITE,
                Color.HSVToColor(floatArrayOf(hue, 1f, 1f)), Shader.TileMode.CLAMP)
            canvas.drawRect(rect, paint)
            paint.shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            canvas.drawRect(rect, paint); paint.shader = null
            val x = rect.left + saturation * rect.width()
            val y = rect.top + (1f - brightness) * rect.height()
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f * resources.displayMetrics.density
            paint.color = Color.BLACK; canvas.drawCircle(x, y, 7f * resources.displayMetrics.density, paint)
            paint.strokeWidth = 2f * resources.displayMetrics.density
            paint.color = Color.WHITE; canvas.drawCircle(x, y, 7f * resources.displayMetrics.density, paint)
            paint.style = Paint.Style.FILL
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    parent?.requestDisallowInterceptTouchEvent(event.actionMasked != MotionEvent.ACTION_UP)
                    val pair = saturationValueAt(event.x - inset, event.y - inset,
                        width - inset * 2, height - inset * 2)
                    saturation = pair.first; brightness = pair.second
                    changed?.invoke(saturation, brightness)
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false); return true
                }
            }
            return super.onTouchEvent(event)
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }
}
