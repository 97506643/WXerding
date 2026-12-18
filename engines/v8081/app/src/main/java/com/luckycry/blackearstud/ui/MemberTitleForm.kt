package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import com.luckycry.blackearstud.config.MemberTitleOptions
import java.util.Locale

/** Session-owned raw draft. This form never reads storage or changes the main feature toggle. */
internal object MemberTitleForm {
    class Draft(initial: MemberTitleOptions) {
        var showMembers = initial.showMembers
        var ownerName = initial.ownerName
        var adminName = initial.adminName
        var memberName = initial.memberName
        var ownerBackground = initial.ownerBackground
        var ownerText = initial.ownerText
        var adminBackground = initial.adminBackground
        var adminText = initial.adminText
        var memberBackground = initial.memberBackground
        var memberText = initial.memberText
        var customBackground = initial.customBackground
        var customText = initial.customText
        var textSize = initial.textSize.toString()
        var cornerRadius = initial.cornerRadius.toString()
        var paddingHorizontal = initial.paddingHorizontal.toString()
        var paddingVertical = initial.paddingVertical.toString()
        var gap = initial.gap.toString()
        var offsetY = initial.offsetY.toString()
        var customRules = initial.customRules

        fun options(): MemberTitleOptions? {
            val result = MemberTitleOptions(showMembers = showMembers,
                ownerName = ownerName, adminName = adminName, memberName = memberName,
                ownerBackground = ownerBackground, ownerText = ownerText,
                adminBackground = adminBackground, adminText = adminText,
                memberBackground = memberBackground, memberText = memberText,
                customBackground = customBackground, customText = customText,
                textSize = textSize.toFloatOrNull() ?: return null,
                cornerRadius = cornerRadius.toIntOrNull() ?: return null,
                paddingHorizontal = paddingHorizontal.toIntOrNull() ?: return null,
                paddingVertical = paddingVertical.toIntOrNull() ?: return null,
                gap = gap.toIntOrNull() ?: return null, offsetY = offsetY.toIntOrNull() ?: return null,
                customRules = customRules)
            return result.takeIf { it.validated() }
        }
    }

    fun build(activity: Activity, root: LinearLayout, draft: Draft, editable: Boolean,
              ink: Int, secondary: Int, accent: Int, surface: Int,
              onSave: (Bundle) -> Unit, onBack: () -> Unit) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        fun label(value: String, size: Float = 14f, color: Int = secondary) = TextView(activity).apply {
            text = value; textSize = size; setTextColor(color); includeFontPadding = false
        }
        fun rounded(fill: Int, radius: Int = 20) = GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(radius).toFloat()
        }
        fun card(title: String): LinearLayout {
            root.addView(label(title, 16f).apply { setTextColor(0xff8c91a7.toInt()); setPadding(dp(16), dp(20), 0, dp(8)) })
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12))
                background = rounded(surface, 24)
            }
            root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            return box
        }
        fun action(value: String, blue: Boolean, click: () -> Unit) = Button(activity).apply {
            text = value; textSize = 16f; isAllCaps = false; stateListAnimator = null; elevation = 0f
            setTextColor(if (blue) Color.WHITE else ink)
            background = rounded(if (blue) accent else 0xffeeeeee.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10)); minimumHeight = dp(48)
            setOnClickListener { click() }
        }
        val status = label("")
        val previews = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val preview = card("效果预览")
        preview.addView(previews); preview.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val save = action("保存设置", true) {
            if (editable) draft.options()?.let { options -> onSave(Bundle().also { options.writeTo(it) }) }
        }
        fun refresh() {
            val options = draft.options()
            save.isEnabled = editable && options != null
            status.text = if (options == null) "请检查：名称最多8个字符、颜色格式、布局范围和自定义规则" else "只预览本机显示样式；保存后再按主页面提示验证"
            status.setTextColor(if (options == null) 0xffd32f2f.toInt() else secondary)
            previews.removeAllViews()
            val size = draft.textSize.toFloatOrNull()?.takeIf { it.isFinite() && it in 8f..16f } ?: 10f
            val radius = draft.cornerRadius.toIntOrNull()?.coerceIn(0, 12) ?: 4
            val horizontal = draft.paddingHorizontal.toIntOrNull()?.coerceIn(0, 12) ?: 4
            val vertical = draft.paddingVertical.toIntOrNull()?.coerceIn(0, 6) ?: 1
            val gap = draft.gap.toIntOrNull()?.coerceIn(0, 16) ?: 4
            val offset = draft.offsetY.toIntOrNull()?.coerceIn(-8, 8) ?: 0
            val badges = mutableListOf(Triple(draft.ownerName, draft.ownerBackground, draft.ownerText),
                Triple(draft.adminName, draft.adminBackground, draft.adminText))
            if (draft.showMembers) badges.add(Triple(draft.memberName, draft.memberBackground, draft.memberText))
            badges.add(Triple("自定义", draft.customBackground, draft.customText))
            for ((title, background, foreground) in badges) {
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val badge = GradientLabel(activity).apply {
                    text = title.ifBlank { "头衔" }; textSize = size; includeFontPadding = false
                    colorSpec = foreground
                    setPadding(dp(horizontal), dp(vertical), dp(horizontal), dp(vertical))
                    this.background = backgroundDrawable(background, dp(radius).toFloat())
                    translationY = dp(kotlin.math.abs(offset)).toFloat() * if (offset < 0) -1 else 1
                }
                row.addView(badge)
                row.addView(label("成员昵称", 15f, ink), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(gap) })
                previews.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(6) })
            }
        }
        fun field(box: LinearLayout, title: String, hint: String, value: String,
                  number: Boolean = false, multiline: Boolean = false, changed: (String) -> Unit) {
            box.addView(label(title, 17f, ink).apply { setPadding(0, dp(10), 0, dp(3)) })
            box.addView(label(hint).apply { setPadding(0, 0, 0, dp(6)) })
            val input = EditText(activity).apply {
                setText(value); setTextColor(ink); textSize = 16f; includeFontPadding = false
                setSingleLine(!multiline); isEnabled = editable
                inputType = if (number) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    else InputType.TYPE_CLASS_TEXT or if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
                if (multiline) { minLines = 4; gravity = Gravity.TOP or Gravity.START }
                filters = arrayOf(InputFilter.LengthFilter(if (multiline) 16_384 else 128))
                background = rounded(0xffefefef.toInt(), 12); setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { changed(s?.toString().orEmpty()); refresh() }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            box.addView(input, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }
        val basics = card("基础")
        val members = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val memberInfo = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label("显示普通群员", 18f, ink))
            addView(label("关闭后只显示群主、管理员和自定义头衔").apply { setPadding(0, dp(3), 0, 0) })
        }
        members.addView(memberInfo, LinearLayout.LayoutParams(0, -2, 1f))
        val control = CapsuleSwitch(activity).apply {
            onColor = accent
            contentDescription = "显示普通群员"; isEnabled = editable; setConfirmedChecked(draft.showMembers)
            onToggle = { value -> draft.showMembers = value; setConfirmedChecked(value); refresh() }
        }
        members.addView(control, LinearLayout.LayoutParams(dp(56), dp(48)))
        members.setOnClickListener { if (editable) control.performClick() }; basics.addView(members)
        basics.addView(label("此处为待保存的样式草稿，总功能开关在上一级。").apply { setPadding(0, dp(8), 0, 0) })
        val names = card("名称")
        field(names, "群主名称", "最多 8 个字符", draft.ownerName) { draft.ownerName = it }
        field(names, "管理员名称", "最多 8 个字符", draft.adminName) { draft.adminName = it }
        field(names, "群员名称", "最多 8 个字符", draft.memberName) { draft.memberName = it }
        val colors = card("颜色 · 点击色块选择")
        val defaults = MemberTitleOptions()
        fun colorRow(title: String, value: String, default: String, changed: (String) -> Unit) {
            var current = value
            val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, dp(12)) }
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            line.addView(label(title, 17f, ink), LinearLayout.LayoutParams(0, -2, 1f))
            val mode = Spinner(activity).apply {
                adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, arrayOf("单色", "渐变"))
                setSelection(if (value.contains(',')) 1 else 0); isEnabled = editable
            }
            line.addView(mode, LinearLayout.LayoutParams(dp(100), dp(48))); box.addView(line)
            val hex = label(current, 13f).apply { setPadding(0, 0, 0, dp(4)) }; box.addView(hex)
            val picks = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val first = ColorChip(activity); val second = ColorChip(activity)
            fun update(spec: String) {
                current = spec; changed(spec); hex.text = spec
                val ends = colorEnds(spec)
                first.spec = ends.first; second.spec = ends.second ?: ends.first
                second.visibility = if (ends.second == null) View.GONE else View.VISIBLE
                first.contentDescription = "$title，第一个颜色，点击选色"
                second.contentDescription = "$title，第二个颜色，点击选色"
                refresh()
            }
            first.isEnabled = editable; second.isEnabled = editable
            first.setOnClickListener {
                if (editable) pickColor(activity, first, title, colorEnds(current).first, ink, secondary, accent) { color ->
                    val end = colorEnds(current).second; update(if (end == null) color else "$color,$end")
                }
            }
            second.setOnClickListener {
                if (editable) pickColor(activity, second, "$title · 第二色", colorEnds(current).second ?: colorEnds(current).first,
                    ink, secondary, accent) { color -> update("${colorEnds(current).first},$color") }
            }
            picks.addView(first, LinearLayout.LayoutParams(dp(56), dp(48)).apply { marginEnd = dp(10) })
            picks.addView(second, LinearLayout.LayoutParams(dp(56), dp(48)).apply { marginEnd = dp(10) })
            picks.addView(action("重置", false) {
                if (editable) { update(default); mode.setSelection(if (default.contains(',')) 1 else 0) }
            }.apply { isEnabled = editable }, LinearLayout.LayoutParams(-2, dp(48)))
            box.addView(picks); colors.addView(box)
            mode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    (view as? TextView)?.setTextColor(ink)
                    val parts = colorEnds(current)
                    if (editable && position == 1 && parts.second == null) update("${parts.first},${parts.first}")
                    else if (editable && position == 0 && parts.second != null) update(parts.first)
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
            // Initial paint must not mutate a draft supplied by a parent read/refresh.
            val parts = colorEnds(current); first.spec = parts.first; second.spec = parts.second ?: parts.first
            second.visibility = if (parts.second == null) View.GONE else View.VISIBLE
        }
        colorRow("群主颜色", draft.ownerBackground, defaults.ownerBackground) { draft.ownerBackground = it }
        colorRow("群主文字颜色", draft.ownerText, defaults.ownerText) { draft.ownerText = it }
        colorRow("管理员颜色", draft.adminBackground, defaults.adminBackground) { draft.adminBackground = it }
        colorRow("管理员文字颜色", draft.adminText, defaults.adminText) { draft.adminText = it }
        colorRow("群员颜色", draft.memberBackground, defaults.memberBackground) { draft.memberBackground = it }
        colorRow("群员文字颜色", draft.memberText, defaults.memberText) { draft.memberText = it }
        colorRow("自定义头衔颜色", draft.customBackground, defaults.customBackground) { draft.customBackground = it }
        colorRow("自定义头衔文字颜色", draft.customText, defaults.customText) { draft.customText = it }
        val layout = card("布局")
        field(layout, "字号", "8～16 sp", draft.textSize, true) { draft.textSize = it }
        field(layout, "圆角", "0～12 dp", draft.cornerRadius, true) { draft.cornerRadius = it }
        field(layout, "水平内边距", "0～12 dp", draft.paddingHorizontal, true) { draft.paddingHorizontal = it }
        field(layout, "竖直内边距", "0～6 dp", draft.paddingVertical, true) { draft.paddingVertical = it }
        field(layout, "与昵称间距", "0～16 dp", draft.gap, true) { draft.gap = it }
        field(layout, "纵向偏移", "−8～8 dp", draft.offsetY, true) { draft.offsetY = it }
        val custom = card("自定义")
        field(custom, "按群与成员设置头衔", "每行：群ID|成员wxid=头衔；最多256条/16K，每个头衔最多8字符，不支持通配符。示例：123456@chatroom|wxid_example=朋友",
            draft.customRules, multiline = true) { draft.customRules = it }
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, dp(12)) }
        actions.addView(action("返回", false, onBack), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        actions.addView(save, LinearLayout.LayoutParams(0, -2, 1f)); root.addView(actions)
        refresh()
    }

    internal fun colorEnds(spec: String): Pair<String, String?> {
        val values = spec.split(',')
        return values.firstOrNull().orEmpty() to values.getOrNull(1)
    }
    internal fun argbHex(color: Int): String = String.format(Locale.ROOT, "#%08X", color)
    private fun colors(spec: String): IntArray? = runCatching {
        spec.split(',').takeIf { it.size in 1..2 }?.map { Color.parseColor(it) }?.toIntArray()
    }.getOrNull()
    private fun backgroundDrawable(spec: String, radius: Float): GradientDrawable {
        val c = colors(spec) ?: intArrayOf(Color.GRAY)
        return (if (c.size == 2) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, c)
            else GradientDrawable().apply { setColor(c[0]) }).apply { cornerRadius = radius }
    }
    private class GradientLabel(context: Context) : TextView(context) {
        var colorSpec = "#FFFFFF"
            set(value) {
                field = value
                val c = colors(value) ?: intArrayOf(Color.WHITE)
                // White/opaque paint preserves each shader endpoint's own alpha.
                setTextColor(if (c.size == 2) Color.WHITE else c[0]); invalidate()
            }
        override fun onDraw(canvas: Canvas) {
            val c = colors(colorSpec) ?: intArrayOf(Color.WHITE)
            paint.shader = if (c.size == 2 && width > 0) LinearGradient(0f, 0f, width.toFloat(), 0f, c[0], c[1], Shader.TileMode.CLAMP) else null
            super.onDraw(canvas)
        }
    }
    private class ColorChip(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var spec = "#FFFFFF"
            set(value) { field = value; invalidate() }
        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val radius = kotlin.math.min(width, height) * .38f
            val cx = width / 2f; val cy = height / 2f
            val save = canvas.save()
            val clip = android.graphics.Path().apply { addCircle(cx, cy, radius, android.graphics.Path.Direction.CW) }
            canvas.clipPath(clip)
            val cell = (6 * d).coerceAtLeast(1f)
            var y = 0f; var row = 0
            while (y < height) {
                var x = 0f; var column = 0
                while (x < width) { paint.color = if ((row + column) % 2 == 0) 0xffdddddd.toInt() else Color.WHITE
                    canvas.drawRect(x, y, x + cell, y + cell, paint); x += cell; column++ }
                y += cell; row++
            }
            val c = colors(spec) ?: intArrayOf(Color.GRAY)
            paint.shader = if (c.size == 2) LinearGradient(cx - radius, 0f, cx + radius, 0f, c[0], c[1], Shader.TileMode.CLAMP) else null
            paint.color = if (c.size == 2) Color.WHITE else c[0]
            canvas.drawCircle(cx, cy, radius, paint); paint.shader = null
            canvas.restoreToCount(save)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = 0xffdddddd.toInt()
            canvas.drawCircle(cx, cy, radius, paint); paint.style = Paint.Style.FILL
        }
    }

    /** Confirm/cancel dialog; page detachment closes it and rejects late callbacks. */
    private fun pickColor(activity: Activity, owner: View, title: String, initial: String,
                          ink: Int, secondary: Int, accent: Int, confirmed: (String) -> Unit) {
        if (!owner.isAttachedToWindow || activity.isFinishing || activity.isDestroyed) return
        fun dp(v: Int) = (v * activity.resources.displayMetrics.density + .5f).toInt()
        val hsv = FloatArray(3)
        val first = runCatching { Color.parseColor(initial) }.getOrDefault(Color.WHITE)
        Color.colorToHSV(first, hsv)
        var alpha = Color.alpha(first)
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(10), dp(18), dp(12)) }
        val chip = ColorChip(activity)
        box.addView(chip, LinearLayout.LayoutParams(-1, dp(60)))
        val hex = EditText(activity).apply {
            setSingleLine(true); setTextColor(ink); textSize = 16f
            hint = "可选：#RRGGBB 或 #AARRGGBB"; setHintTextColor(secondary)
            filters = arrayOf(InputFilter.LengthFilter(9)); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        box.addView(hex)
        val sliders = mutableListOf<SeekBar>()
        val captions = mutableListOf<TextView>()
        var syncing = false
        var valid = true
        var dialog: AlertDialog? = null
        fun rendered() = argbHex(Color.HSVToColor(alpha, hsv))
        fun update() {
            if (syncing) return
            syncing = true
            val color = rendered(); chip.spec = color; hex.setText(color); valid = true
            val values = intArrayOf(hsv[0].toInt(), (hsv[1] * 100).toInt(), (hsv[2] * 100).toInt(), alpha)
            sliders.forEachIndexed { index, slider -> slider.progress = values[index] }
            val names = arrayOf("色相", "饱和度", "亮度", "不透明度")
            captions.forEachIndexed { index, caption -> caption.text = "${names[index]}  ${values[index]}" }
            dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            syncing = false
        }
        for (index in 0..3) {
            val caption = TextView(activity).apply { setTextColor(secondary); textSize = 14f; setPadding(0, dp(8), 0, 0) }
            captions.add(caption); box.addView(caption)
            val slider = SeekBar(activity).apply { max = if (index == 0) 360 else if (index == 3) 255 else 100
                progressTintList = ColorStateList.valueOf(accent); thumbTintList = ColorStateList.valueOf(accent) }
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (syncing || !fromUser) return
                    when (index) { 0 -> hsv[0] = progress.toFloat(); 1 -> hsv[1] = progress / 100f; 2 -> hsv[2] = progress / 100f; 3 -> alpha = progress }
                    update()
                }
                override fun onStartTrackingTouch(view: SeekBar?) = Unit
                override fun onStopTrackingTouch(view: SeekBar?) = Unit
            })
            sliders.add(slider); box.addView(slider, LinearLayout.LayoutParams(-1, dp(48)))
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (syncing) return
                val raw = s?.toString().orEmpty()
                val parsed = if (raw.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) runCatching { Color.parseColor(raw) }.getOrNull() else null
                valid = parsed != null
                dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = valid
                if (parsed != null) {
                    Color.colorToHSV(parsed, hsv); alpha = Color.alpha(parsed)
                    syncing = true; chip.spec = argbHex(parsed)
                    val values = intArrayOf(hsv[0].toInt(), (hsv[1] * 100).toInt(), (hsv[2] * 100).toInt(), alpha)
                    sliders.forEachIndexed { index, slider -> slider.progress = values[index] }; syncing = false
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }
        hex.addTextChangedListener(watcher)
        val theme = if (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES)
            android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val popup = AlertDialog.Builder(activity, theme).setTitle(title)
            .setView(ScrollView(activity).apply { addView(box) }).setNegativeButton("取消", null).setPositiveButton("确定", null).create()
        dialog = popup
        val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) { popup.dismiss() }
        }
        owner.addOnAttachStateChangeListener(detach)
        popup.setOnDismissListener {
            owner.removeOnAttachStateChangeListener(detach); hex.removeTextChangedListener(watcher)
            sliders.forEach { it.setOnSeekBarChangeListener(null) }; dialog = null
        }
        popup.show(); popup.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        popup.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (valid && owner.isAttachedToWindow && !activity.isFinishing && !activity.isDestroyed) {
                confirmed(rendered()); popup.dismiss()
            }
        }
        update()
    }
}
