package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Native, resource-independent home surface. Routes/data are always supplied by the caller. */
object SettingsHome {
    data class Entry(val title: String, val subtitle: String, val id: String)

    /** dp/sp, not screenshot pixels. The caller owns all system/window insets. */
    object Styles {
        const val ROOT_HORIZONTAL_DP = 12
        const val TITLE_TOP_DP = 48
        const val TITLE_BOTTOM_DP = 22
        const val TITLE_SP = 30
        const val SEARCH_HEIGHT_DP = 50
        const val SEARCH_RADIUS_DP = 25
        const val SEARCH_HINT_SP = 18
        const val HEADING_TOP_DP = 24
        const val HEADING_BOTTOM_DP = 8
        const val HEADING_SP = 16
        const val CARD_RADIUS_DP = 24
        const val CARD_VERTICAL_DP = 4
        const val CARD_INNER_HORIZONTAL_DP = 16
        const val ROW_MIN_HEIGHT_DP = 64
        const val ROW_VERTICAL_DP = 10
        const val ROW_TITLE_SP = 20
        const val ROW_SUBTITLE_SP = 14
        const val NAV_HEIGHT_DP = 64
        const val NAV_MARGIN_HORIZONTAL_DP = 24
        const val NAV_MARGIN_BOTTOM_DP = 12
        const val NAV_RADIUS_DP = 32
        const val NAV_ICON_DP = 28
        const val NAV_LABEL_SP = 13
        const val CONTENT_BOTTOM_DP = 88
        const val LIGHT_BACKGROUND = "#F7F7F7"
        const val LIGHT_SURFACE = "#FFFFFF"
        const val LIGHT_INK = "#101010"
        const val LIGHT_SECONDARY = "#686868"
        const val LIGHT_HEADING = "#8C91A7"
        const val LIGHT_SEARCH = "#EFEFEF"
        const val LIGHT_SELECTED = "#E5E5E5"
        const val LIGHT_ACCENT = "#3979DE"
    }

    /**
     * root: vertical, MATCH_PARENT × WRAP_CONTENT in a ScrollView; horizontal padding 12dp,
     * top padding 0, bottom >=88dp. Do not add another status-bar inset here: the window/main
     * container must consume it exactly once. This function never changes root padding/insets.
     * navigation: positioned by caller, 64dp high / horizontal margin24dp / bottom12dp plus
     * unconsumed navigation inset. Non-home tabs leave space for the caller's real content.
     * onQuery: save state only; results update locally so typing does not recreate the keyboard.
     */
    fun build(
        activity: Activity,
        root: LinearLayout,
        navigation: LinearLayout,
        query: String,
        selectedTab: Int,
        night: Boolean,
        categories: List<Entry>,
        features: List<Entry>,
        onQuery: (String) -> Unit,
        onEntry: (String) -> Unit,
        onTab: (Int) -> Unit,
        accentOverride: Int? = null,
        selectedOverride: Int? = null
    ) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
        fun color(light: String, dark: String) = Color.parseColor(if (night) dark else light)
        val surface = color(Styles.LIGHT_SURFACE, "#242426")
        val ink = color(Styles.LIGHT_INK, "#F3F3F3")
        val secondary = color(Styles.LIGHT_SECONDARY, "#ABABAE")
        val selected = selectedOverride ?: color(Styles.LIGHT_SELECTED, "#424246")
        val heading = color(Styles.LIGHT_HEADING, "#A1A6BA")
        val ripple = color("#14000000", "#24FFFFFF")
        val accent = accentOverride ?: color(Styles.LIGHT_ACCENT, "#8AB4F8")
        fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
        }
        fun feedback(radius: Int) = RippleDrawable(
            ColorStateList.valueOf(ripple), null, rounded(Color.WHITE, radius)
        )
        fun label(value: String, size: Int, textColor: Int) = TextView(activity).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
            setTextColor(textColor)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
        }

        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(color(Styles.LIGHT_BACKGROUND, "#171719"))
        root.addView(label("黑耳钉", Styles.TITLE_SP, ink).apply {
            setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.TITLE_TOP_DP), 0, dp(Styles.TITLE_BOTTOM_DP))
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
        }, LinearLayout.LayoutParams(-1, -2))

        navigation.removeAllViews()
        navigation.orientation = LinearLayout.HORIZONTAL
        navigation.gravity = Gravity.CENTER_VERTICAL
        navigation.elevation = 0f
        navigation.translationZ = 0f
        navigation.background = rounded(surface, Styles.NAV_RADIUS_DP)
        navigation.setPadding(dp(3), dp(3), dp(3), dp(3))
        navigation.minimumHeight = dp(Styles.NAV_HEIGHT_DP)
        val tabNames = listOf("实用", "娱乐", "插件", "设置")
        val tabKinds = listOf(SettingsIcon.Kind.GRID, SettingsIcon.Kind.PLAY, SettingsIcon.Kind.PUZZLE, SettingsIcon.Kind.SETTINGS)
        tabNames.forEachIndexed { index, name ->
            val active = index == selectedTab
            val tabColor = if (active) accent else ink
            val tab = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isSelected = active
                isFocusable = true
                contentDescription = name
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                background = RippleDrawable(
                    ColorStateList.valueOf(ripple),
                    if (active) rounded(selected, Styles.NAV_RADIUS_DP) else null,
                    rounded(Color.WHITE, Styles.NAV_RADIUS_DP)
                )
                setOnClickListener { onTab(index) }
            }
            tab.addView(SettingsIcon(activity, tabKinds[index], tabColor),
                LinearLayout.LayoutParams(dp(Styles.NAV_ICON_DP), dp(Styles.NAV_ICON_DP)))
            tab.addView(label(name, Styles.NAV_LABEL_SP, tabColor).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
            navigation.addView(tab, LinearLayout.LayoutParams(0, -1, 1f))
        }
        if (selectedTab != 0) return

        val searchBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(color(Styles.LIGHT_SEARCH, "#2B2B2E"), Styles.SEARCH_RADIUS_DP)
            setPadding(dp(18), 0, dp(16), 0)
        }
        searchBox.addView(SettingsIcon(activity, SettingsIcon.Kind.SEARCH, secondary),
            LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
        val search = EditText(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, Styles.SEARCH_HINT_SP.toFloat())
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            includeFontPadding = false
            hint = "搜索功能和插件"
            contentDescription = "搜索功能和插件"
            setTextColor(ink)
            setHintTextColor(secondary)
            setSingleLine(true)
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
            background = null // no host/device EditText underline, tint, inset or default padding
            backgroundTintList = null
            setPadding(0, 0, 0, 0)
            minimumHeight = 0
            minimumWidth = 0
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setText(query)
            setSelection(text.length)
        }
        searchBox.addView(search, LinearLayout.LayoutParams(0, -1, 1f))
        // Tapping blank space in the pill is also a reliable way to focus the input.
        searchBox.setOnClickListener {
            search.requestFocus()
            val keyboard = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            keyboard?.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        root.addView(searchBox, LinearLayout.LayoutParams(-1, dp(Styles.SEARCH_HEIGHT_DP)))
        val section = label(if (query.isBlank()) "实用功能" else "搜索结果", Styles.HEADING_SP, heading).apply {
            setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.HEADING_TOP_DP), 0, dp(Styles.HEADING_BOTTOM_DP))
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
        }
        root.addView(section, LinearLayout.LayoutParams(-1, -2))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, Styles.CARD_RADIUS_DP)
            clipToOutline = true
            setPadding(0, dp(Styles.CARD_VERTICAL_DP), 0, dp(Styles.CARD_VERTICAL_DP))
        }
        root.addView(card, LinearLayout.LayoutParams(-1, -2))

        fun addEntry(entry: Entry) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Styles.ROW_MIN_HEIGHT_DP)
                setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.ROW_VERTICAL_DP), dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.ROW_VERTICAL_DP))
                background = feedback(Styles.CARD_RADIUS_DP)
                isFocusable = true
                contentDescription = if (entry.subtitle.isBlank()) entry.title else "${entry.title}，${entry.subtitle}"
                setOnClickListener { onEntry(entry.id) }
            }
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(label(entry.title, Styles.ROW_TITLE_SP, ink).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(-1, -2))
                if (entry.subtitle.isNotBlank()) addView(label(entry.subtitle, Styles.ROW_SUBTITLE_SP, secondary),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1) })
            }
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
            row.addView(SettingsIcon(activity, SettingsIcon.Kind.CHEVRON, secondary),
                LinearLayout.LayoutParams(dp(20), dp(20)))
            card.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        fun results(value: String) {
            val needle = value.trim()
            section.text = if (needle.isEmpty()) "实用功能" else "搜索结果"
            card.removeAllViews()
            val entries = if (needle.isEmpty()) categories else features.filter {
                it.title.contains(needle, ignoreCase = true) || it.subtitle.contains(needle, ignoreCase = true)
            }
            entries.forEach { addEntry(it) }
            if (entries.isEmpty()) card.addView(label(
                if (needle.isEmpty()) "暂无可用功能" else "没有匹配的功能", Styles.ROW_SUBTITLE_SP, secondary
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(Styles.ROW_MIN_HEIGHT_DP)
                setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.ROW_VERTICAL_DP), dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.ROW_VERTICAL_DP))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        results(query)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val value = s?.toString().orEmpty()
                results(value)
                onQuery(value)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        search.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                results(search.text.toString())
                val keyboard = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                keyboard?.hideSoftInputFromWindow(search.windowToken, 0)
                true
            } else false
        }
    }
}
