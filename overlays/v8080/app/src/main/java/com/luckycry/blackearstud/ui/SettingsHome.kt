package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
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

/** Translucent floating capsule used by the module home navigation. */
private class LiquidGlassNavDrawable(
    private val density: Float,
    private val dark: Boolean,
    private val tint: Int,
    private val accent: Int
) : Drawable() {
    // Layered frosted material adapted from WeChat_LiquidGlass v0.2.8:
    // translucent surface, tint wash, top gloss, specular edge and soft ambient shadow.
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nearShadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val shadowRect = RectF()
    private var alphaValue = 255
    private var filter: ColorFilter? = null
    private fun dp(value: Float) = value * density
    private fun palette(height: Float) {
        body.color = if (dark) 0x66121212 else 0x66FAFAFA.toInt()
        wash.color = if (dark) 0x33000000 else 0x33FFFFFF
        gloss.shader = LinearGradient(0f, 0f, 0f, height * .45f,
            if (dark) intArrayOf(0x14FFFFFF, 0x00FFFFFF) else intArrayOf(0x40FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        highlight.shader = LinearGradient(0f, 0f, 0f, height,
            if (dark) intArrayOf(0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF)
            else intArrayOf(0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        rim.color = if (dark) 0x1FFFFFFF else 0x2EFFFFFF
        rim.strokeWidth = if (dp(.8f) > .75f) dp(.8f) else .75f
        innerRim.color = if (dark) 0x14FFFFFF else 0x24FFFFFF
        innerRim.strokeWidth = dp(.75f)
        shadow.color = if (dark) 0x33000000 else 0x1A000000
        nearShadow.color = if (dark) 0x22000000 else 0x14000000
    }
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val height = b.height().toFloat()
        val width = b.width().toFloat()
        palette(height)
        val save = canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.clipRect(0f, 0f, width, height)
        val unit = dp(1f)
        rect.set(unit * 1.5f, unit * 1.5f, width - unit * 1.5f, height - unit * 1.5f)
        val radius = rect.height() * .5f
        rim.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            if (dark) intArrayOf(0x55FFFFFF, 0x14FFFFFF, 0x33FFFFFF, 0x22FFFFFF)
            else intArrayOf(0xB8FFFFFF.toInt(), 0x44FFFFFF, 0x88FFFFFF.toInt(), 0x22FFFFFF), null, Shader.TileMode.CLAMP)
        shadowRect.set(rect); shadowRect.inset(-dp(2.5f), -dp(1.5f)); shadowRect.offset(0f, dp(3.5f))
        canvas.drawRoundRect(shadowRect, radius + dp(2.5f), radius + dp(2.5f), shadow)
        shadowRect.set(rect); shadowRect.inset(-dp(1f), -dp(.5f)); shadowRect.offset(0f, dp(1.5f))
        canvas.drawRoundRect(shadowRect, radius + dp(1f), radius + dp(1f), nearShadow)
        canvas.drawRoundRect(rect, radius, radius, body)
        canvas.drawRoundRect(rect, radius, radius, wash)
        canvas.drawRoundRect(rect, radius, radius, gloss)
        val inner = RectF(); inner.set(rect); inner.inset(dp(1f), dp(1f))
        canvas.drawRoundRect(inner, inner.height() * .5f, inner.height() * .5f, highlight)
        canvas.drawRoundRect(rect, radius, radius, rim)
        inner.set(rect); inner.inset(dp(1.5f), dp(1.5f))
        canvas.drawRoundRect(inner, inner.height() * .5f, inner.height() * .5f, innerRim)
        canvas.restoreToCount(save)
    }
    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        listOf(body, wash, gloss, highlight, rim, innerRim, shadow, nearShadow).forEach { it.alpha = alphaValue }
        invalidateSelf()
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        filter = colorFilter
        listOf(body, wash, gloss, highlight, rim, innerRim, shadow, nearShadow).forEach { it.colorFilter = filter }
        invalidateSelf()
    }
    @Deprecated("Deprecated by Android Drawable API") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Glass selected-tab pill that shares the capsule tint and accent. */
private class LiquidGlassPillDrawable(
    private val density: Float,
    private val dark: Boolean,
    private val tint: Int,
    private val accent: Int
) : Drawable() {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val shadowRect = RectF()
    private var alphaValue = 255
    private var filter: ColorFilter? = null
    private fun dp(value: Float) = value * density
    private fun palette(height: Float) {
        body.color = if (dark) 0x99121212.toInt() else 0x99FAFAFA.toInt()
        wash.color = if (dark) 0x40000000 else 0x40FFFFFF
        gloss.shader = LinearGradient(0f, 0f, 0f, height * .45f,
            if (dark) intArrayOf(0x24FFFFFF, 0x00FFFFFF) else intArrayOf(0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        highlight.shader = LinearGradient(0f, 0f, 0f, height,
            if (dark) intArrayOf(0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF)
            else intArrayOf(0x00FFFFFF, 0x52FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        rim.color = if (dark) 0x55FFFFFF else 0x80FFFFFF.toInt()
        rim.strokeWidth = if (dp(.8f) > .75f) dp(.8f) else .75f
        innerRim.color = if (dark) 0x24FFFFFF else 0x3CFFFFFF
        innerRim.strokeWidth = dp(.75f)
        shadow.color = if (dark) 0x40000000 else 0x26000000
        glow.color = if (dark) 0x22000000 else 0x18000000
    }
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val height = b.height().toFloat()
        val width = b.width().toFloat()
        palette(height)
        val save = canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.clipRect(0f, 0f, width, height)
        val unit = dp(1f)
        rect.set(unit * .8f, unit * .8f, width - unit * .8f, height - unit * 1.4f)
        val radius = rect.height() * .5f
        rim.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            if (dark) intArrayOf(0x66FFFFFF, 0x18FFFFFF, 0x3CFFFFFF, 0x22FFFFFF)
            else intArrayOf(0xD0FFFFFF.toInt(), 0x55FFFFFF, 0xA0FFFFFF.toInt(), 0x33FFFFFF), null, Shader.TileMode.CLAMP)
        shadowRect.set(rect); shadowRect.inset(-dp(1.2f), -dp(.8f)); shadowRect.offset(0f, dp(2.2f))
        canvas.drawRoundRect(shadowRect, radius + dp(1.2f), radius + dp(1.2f), shadow)
        shadowRect.set(rect); shadowRect.inset(-dp(.4f), -dp(.2f)); shadowRect.offset(0f, dp(1f))
        canvas.drawRoundRect(shadowRect, radius + dp(.4f), radius + dp(.4f), glow)
        canvas.drawRoundRect(rect, radius, radius, body)
        canvas.drawRoundRect(rect, radius, radius, wash)
        canvas.drawRoundRect(rect, radius, radius, gloss)
        val inner = RectF(); inner.set(rect); inner.inset(dp(1f), dp(1f))
        canvas.drawRoundRect(inner, inner.height() * .5f, inner.height() * .5f, highlight)
        canvas.drawRoundRect(rect, radius, radius, rim)
        inner.set(rect); inner.inset(dp(1.5f), dp(1.5f))
        canvas.drawRoundRect(inner, inner.height() * .5f, inner.height() * .5f, innerRim)
        canvas.restoreToCount(save)
    }
    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        listOf(body, wash, gloss, highlight, rim, innerRim, shadow, glow).forEach { it.alpha = alphaValue }
        invalidateSelf()
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        filter = colorFilter
        listOf(body, wash, gloss, highlight, rim, innerRim, shadow, glow).forEach { it.colorFilter = filter }
        invalidateSelf()
    }
    @Deprecated("Deprecated by Android Drawable API") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Native, resource-independent home surface. Routes/data are always supplied by the caller. */
object SettingsHome {
    data class Entry(val title: String, val subtitle: String, val id: String)

    /** Set by the owner from confirmed UI-only preferences before rendering. */
    @Volatile var moduleStyle: ModuleUiStyle.Kind = ModuleUiStyle.DEFAULT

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
        selectedOverride: Int? = null,
        versionLabel: String = "",
        bottomGlass: Boolean = false
    ) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
        fun color(light: String, dark: String) = Color.parseColor(if (night) dark else light)
        val kind = moduleStyle
        val tokens = ModuleUiStyle.tokens(kind, night)
        val surface = tokens.surface
        val ink = tokens.ink
        val secondary = tokens.secondary
        val ripple = color("#14000000", "#24FFFFFF")
        val accent = accentOverride ?: when (kind) {
            ModuleUiStyle.Kind.WEUI -> color("#07C160", "#5FD98E")
            ModuleUiStyle.Kind.MATERIAL3 -> color("#6750A4", "#D0BCFF")
            ModuleUiStyle.Kind.COUI -> color("#2F6FE6", "#9DBFFF")
            ModuleUiStyle.Kind.MIUIX -> color(Styles.LIGHT_ACCENT, "#8AB4F8")
            ModuleUiStyle.Kind.SHADCN -> ink
        }
        fun blend(base: Int, tint: Int, amount: Float): Int {
            fun channel(value: Int, shift: Int) = (value ushr shift) and 0xff
            fun mix(a: Int, b: Int) = (a * (1f - amount) + b * amount + .5f).toInt().coerceIn(0, 255)
            return (0xff shl 24) or (mix(channel(base, 16), channel(tint, 16)) shl 16) or
                (mix(channel(base, 8), channel(tint, 8)) shl 8) or mix(channel(base, 0), channel(tint, 0))
        }
        val border = tokens.border
        // Keep the selected module theme color on every foreground and tinted surface of the home page.
        val primaryText = blend(accent, ink, 0.15f)
        val secondaryText = blend(accent, secondary, 0.38f)
        val inactiveTab = blend(ink, accent, 0.50f)
        val selected = selectedOverride ?: blend(tokens.selected, accent, 0.25f)
        val searchFill = blend(tokens.search, accent, 0.15f)
        val cardFill = blend(surface, accent, 0.035f)
        val navFill = blend(surface, accent, 0.06f)
        val outlined = kind == ModuleUiStyle.Kind.SHADCN
        val expressive = kind == ModuleUiStyle.Kind.MATERIAL3
        val glassDark = night
        val glassTint = tokens.background
        fun rounded(fill: Int, radius: Int, stroke: Boolean = false,
                    asymmetric: Boolean = false, reverse: Boolean = false) = GradientDrawable().apply {
            setColor(fill)
            if (asymmetric) {
                val large = dp(radius).toFloat()
                val small = dp(10).toFloat()
                cornerRadii = if (reverse) floatArrayOf(small, small, large, large, small, small, large, large)
                    else floatArrayOf(large, large, small, small, large, large, small, small)
            } else cornerRadius = dp(radius).toFloat()
            if (stroke) setStroke(dp(1).coerceAtLeast(1), border)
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
        root.setBackgroundColor(tokens.background)
        val compactHeader = kind == ModuleUiStyle.Kind.WEUI || outlined || expressive
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(if (compactHeader) 32 else Styles.TITLE_TOP_DP),
                0, dp(Styles.TITLE_BOTTOM_DP))
        }
        val title = label("黑耳钉", tokens.titleSp, primaryText).apply {
            if (outlined) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
        }
        titleRow.addView(title, LinearLayout.LayoutParams(-2, -2))
        if (versionLabel.isNotBlank()) {
            titleRow.addView(label(versionLabel, 13, secondaryText).apply {
                setPadding(dp(8), dp(4), 0, 0)
            }, LinearLayout.LayoutParams(-2, -2))
        }
        root.addView(titleRow, LinearLayout.LayoutParams(-1, -2))

        navigation.removeAllViews()
        navigation.orientation = LinearLayout.HORIZONTAL
        navigation.gravity = Gravity.CENTER_VERTICAL
        navigation.elevation = if (bottomGlass) dp(4).toFloat() else 0f
        navigation.translationZ = 0f
        navigation.background = if (bottomGlass)
            LiquidGlassNavDrawable(activity.resources.displayMetrics.density, glassDark, glassTint, accent)
        else rounded(navFill, tokens.navRadiusDp, stroke = outlined)
        navigation.setPadding(dp(3), dp(3), dp(3), dp(3))
        navigation.minimumHeight = dp(Styles.NAV_HEIGHT_DP)
        val tabNames = listOf("实用", "插件", "设置")
        val tabKinds = listOf(SettingsIcon.Kind.GRID, SettingsIcon.Kind.PUZZLE, SettingsIcon.Kind.SETTINGS)
        tabNames.forEachIndexed { index, name ->
            val active = index == selectedTab
            val tabColor = if (active) accent else inactiveTab
            val tab = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isSelected = active
                isFocusable = true
                contentDescription = name
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                val activeBackground: Drawable? = when {
                    !active -> null
                    bottomGlass -> LiquidGlassPillDrawable(
                        activity.resources.displayMetrics.density, glassDark, glassTint, accent)
                    else -> rounded(selected, tokens.navRadiusDp)
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(ripple), activeBackground,
                    rounded(Color.WHITE, tokens.navRadiusDp)
                )
                setOnClickListener { onTab(index) }
            }
            val iconSize = if (kind == ModuleUiStyle.Kind.MIUIX) Styles.NAV_ICON_DP else 24
            tab.addView(SettingsIcon(activity, tabKinds[index], tabColor),
                LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)))
            tab.addView(label(name, Styles.NAV_LABEL_SP, tabColor).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
            navigation.addView(tab, LinearLayout.LayoutParams(0, -1, 1f).apply {
                if (expressive || outlined) { marginStart = dp(2); marginEnd = dp(2) }
            })
        }
        if (selectedTab != 0) return

        val searchBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(searchFill, tokens.searchRadiusDp, stroke = outlined)
            setPadding(dp(18), 0, dp(16), 0)
        }
        searchBox.addView(SettingsIcon(activity, SettingsIcon.Kind.SEARCH, accent),
            LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
        val search = EditText(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP,
                if (kind == ModuleUiStyle.Kind.MIUIX) Styles.SEARCH_HINT_SP.toFloat() else 16f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            includeFontPadding = false
            hint = "搜索功能和插件"
            contentDescription = "搜索功能和插件"
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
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
        root.addView(searchBox, LinearLayout.LayoutParams(-1, dp(if (expressive) 56 else Styles.SEARCH_HEIGHT_DP)))
        val section = label(if (query.isBlank()) "实用功能" else "搜索结果", Styles.HEADING_SP, primaryText).apply {
            setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(Styles.HEADING_TOP_DP), 0, dp(Styles.HEADING_BOTTOM_DP))
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
        }
        root.addView(section, LinearLayout.LayoutParams(-1, -2))
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            // Expressive uses separated, alternating asymmetric cards instead of a grouped slab.
            background = if (expressive) null else rounded(cardFill, tokens.cardRadiusDp, stroke = outlined)
            clipToOutline = !expressive
            val inset = if (tokens.divider || expressive) 0 else Styles.CARD_VERTICAL_DP
            setPadding(0, dp(inset), 0, dp(inset))
        }
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(tokens.cardGapDp) })

        fun addEntry(entry: Entry, index: Int) {
            if (index > 0 && tokens.divider) {
                card.addView(View(activity).apply {
                    setBackgroundColor(tokens.border)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(-1, dp(1).coerceAtLeast(1)).apply {
                    if (!outlined) { marginStart = dp(Styles.CARD_INNER_HORIZONTAL_DP); marginEnd = marginStart }
                })
            } else if (index > 0 && tokens.cardGapDp > 0) {
                card.addView(View(activity).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(-1, dp(tokens.cardGapDp)))
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(tokens.rowHeightDp)
                setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(tokens.rowVerticalDp),
                    dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(tokens.rowVerticalDp))
                background = if (expressive) RippleDrawable(
                    ColorStateList.valueOf(ripple),
                    rounded(cardFill, tokens.cardRadiusDp, asymmetric = true, reverse = index % 2 != 0),
                    rounded(Color.WHITE, tokens.cardRadiusDp, asymmetric = true, reverse = index % 2 != 0)
                ) else feedback(if (tokens.divider) 0 else tokens.cardRadiusDp)
                isFocusable = true
                contentDescription = if (entry.subtitle.isBlank()) entry.title else "${entry.title}，${entry.subtitle}"
                setOnClickListener { onEntry(entry.id) }
            }
            if (expressive) row.addView(label((index + 1).toString(), 14, accent).apply {
                gravity = Gravity.CENTER
                background = rounded(selected, 18)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) })
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(label(entry.title, tokens.rowTitleSp, primaryText).apply {
                    if (outlined || expressive) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(-1, -2))
                if (entry.subtitle.isNotBlank()) addView(label(entry.subtitle, Styles.ROW_SUBTITLE_SP, secondaryText),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1) })
            }
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
            row.addView(SettingsIcon(activity, SettingsIcon.Kind.CHEVRON, secondaryText).apply {
                if (kind == ModuleUiStyle.Kind.COUI) {
                    background = rounded(tokens.search, 14)
                    setPadding(dp(5), dp(5), dp(5), dp(5))
                }
            }, LinearLayout.LayoutParams(dp(if (kind == ModuleUiStyle.Kind.COUI) 28 else 20),
                dp(if (kind == ModuleUiStyle.Kind.COUI) 28 else 20)))
            card.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        fun results(value: String) {
            val needle = value.trim()
            section.text = if (needle.isEmpty()) "实用功能" else "搜索结果"
            card.removeAllViews()
            val entries = if (needle.isEmpty()) categories else features.filter {
                it.title.contains(needle, ignoreCase = true) || it.subtitle.contains(needle, ignoreCase = true)
            }
            entries.forEachIndexed { index, entry -> addEntry(entry, index) }
            if (entries.isEmpty()) card.addView(label(
                if (needle.isEmpty()) "暂无可用功能" else "没有匹配的功能", Styles.ROW_SUBTITLE_SP, secondaryText
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(tokens.rowHeightDp)
                if (expressive) background = rounded(cardFill, tokens.cardRadiusDp, asymmetric = true)
                setPadding(dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(tokens.rowVerticalDp),
                    dp(Styles.CARD_INNER_HORIZONTAL_DP), dp(tokens.rowVerticalDp))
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
