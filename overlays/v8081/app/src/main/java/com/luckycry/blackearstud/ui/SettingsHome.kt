package com.luckycry.blackearstud.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.animation.Interpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.luckycry.blackearstud.xposed.LiquidGlassMaterial
import com.luckycry.blackearstud.xposed.LiquidGlassMaterials
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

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

/**
 * Native View port of WeKit's FloatingBottomBar:
 * 64dp capsule, 4dp inner padding, 40% surface tint, backdrop vibrancy + blur + lens
 * (via the existing RuntimeShader material where available), a slidable glass pill,
 * a 1dp dual-peak-style highlight and a soft elevation shadow.
 */
private class WekitGlassNavBar(
    activity: Activity,
    backdropSource: View?
) : LinearLayout(activity) {
    private val hostActivity = activity
    private val density = resources.displayMetrics.density
    private val material: LiquidGlassMaterial? = LiquidGlassMaterials.create()
    private var glass = false
    private var dark = false
    private var surfaceColor = Color.WHITE
    private var navFillColor = Color.WHITE
    private var selectedColor = Color.WHITE
    private var selectedIndex = 0
    private var navigationConfigured = false
    private var renderedPosition = 0f
    private var targetPosition = 0f
    private var motionDirection = 1f
    private var externalFraction: Float? = null
    private var externalTransition = false
    private var onSelect: ((Int) -> Unit)? = null
    private var onDragStart: ((Float) -> Unit)? = null
    private var onDragPosition: ((Float) -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var dragOriginX = 0f
    private var trackingTouch = false
    private var dragging = false
    private var dragStartPosition = 0f
    private var dragOriginTab = 0
    private var lastDragSampleX = Float.NaN
    private var lastDragSampleY = Float.NaN
    private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
    private var animator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null
    private var pressProgress = 0f
    private var pressX = 0f
    private var pressY = 0f
    private var pressDownX = 0f
    private var pressDownY = 0f
    private var backdropSource: View? = backdropSource
    private var observedBackdropSource: View? = null
    private var backdropObserver: ViewTreeObserver? = null
    private var backdrop: Bitmap? = null
    private val backdropBuffers = arrayOfNulls<Bitmap>(2)
    private val backdropCanvas = Canvas()
    private var backdropBufferIndex = -1
    private var backdropDirty = true
    private var capturedAt = 0L
    private var backdropCapturePosted = false
    private var materialFailed = false
    private var activeTabColor = Color.WHITE
    private var inactiveTabColor = Color.GRAY
    private var tabPalette: List<Int>? = null
    private var onTabClick: ((Int) -> Unit)? = null
    private val tabActiveIcons = arrayOfNulls<View>(5)
    private val tabInactiveIcons = arrayOfNulls<View>(5)
    private val tabLabels = arrayOfNulls<TextView>(5)
    private val container = Path()
    private val pill = Path()
    private val rect = RectF()
    private val pillRect = RectF()
    private val barLocation = IntArray(2)
    private val sourceLocation = IntArray(2)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val touchGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val springInterpolator = Interpolator { input ->
        // Critical damping follows Wekit's spring(stiffness=1000, dampingRatio=1)
        // without importing Compose into this native View implementation.
        val t = input.coerceIn(0f, 1f) * .30f
        val x = 31.622776f * t
        val endX = 31.622776f * .30f
        val end = 1f - (1f + endX) * exp(-endX.toDouble()).toFloat()
        ((1f - (1f + x) * exp(-x.toDouble()).toFloat()) / end).coerceIn(0f, 1f)
    }
    private val vibrance = Paint().apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.45f) })
    }
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener {
        if (glass) {
            requestBackdropCapture()
        }
    }
    private val sourceLayoutListener = View.OnLayoutChangeListener { _, left, top, right, bottom,
        oldLeft, oldTop, oldRight, oldBottom ->
        if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
            requestBackdropCapture()
        }
    }
    private val backdropCapture = Runnable {
        backdropCapturePosted = false
        captureBackdrop()
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setWillNotDraw(false)
        clipToOutline = false
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        setPadding(dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt())
        minimumHeight = dp(64f).toInt()
    }

    fun configure(
        target: Int,
        previous: Int,
        glass: Boolean,
        dark: Boolean,
        surfaceColor: Int,
        navFillColor: Int,
        selectedColor: Int,
        activeTabColor: Int,
        inactiveTabColor: Int,
        onSelect: (Int) -> Unit
    ) {
        if (target !in 0 until childCount) return
        val targetChanged = target != selectedIndex
        this.glass = glass
        this.dark = dark
        this.surfaceColor = surfaceColor
        this.navFillColor = navFillColor
        this.selectedColor = selectedColor
        this.activeTabColor = activeTabColor
        this.inactiveTabColor = inactiveTabColor
        this.onSelect = onSelect
        selectedIndex = target
        if (!externalTransition && externalFraction == null) {
            if (!navigationConfigured) {
                renderedPosition = target.toFloat()
                targetPosition = renderedPosition
            } else if (targetChanged) {
                animateTo(target.toFloat())
            }
        }
        navigationConfigured = true
        updateTabSelection()
        elevation = if (glass) dp(10f) else 0f
        if (!externalTransition) requestBackdropCapture()
        invalidate()
    }

    fun setExternalFraction(value: Float?) {
        if (value == null) {
            externalFraction = null
            if (externalTransition) {
                cancelPositionAnimation()
                renderedPosition = selectedIndex.toFloat()
                targetPosition = renderedPosition
                updateTabSelection()
                invalidate()
            } else {
                animateTo(selectedIndex.toFloat())
            }
            return
        }
        if (!value.isFinite()) return
        cancelPositionAnimation()
        externalFraction = value.coerceIn(0f, (childCount - 1).coerceAtLeast(0).toFloat())
        val delta = (externalFraction ?: renderedPosition) - renderedPosition
        if (abs(delta) > .0001f) motionDirection = if (delta > 0f) 1f else -1f
        renderedPosition = externalFraction ?: renderedPosition
        targetPosition = renderedPosition
        updateTabSelection()
        invalidate()
    }

    fun navigationPosition(): Float = renderedPosition

    fun setExternalTransition(active: Boolean) {
        if (externalTransition == active) return
        externalTransition = active
        cancelPositionAnimation()
        if (active) {
            removeCallbacks(backdropCapture)
            backdropCapturePosted = false
        }
        if (!active) {
            if (externalFraction != null) {
                externalFraction = null
                renderedPosition = selectedIndex.toFloat()
                targetPosition = renderedPosition
            }
            backdropDirty = true
            requestBackdropCapture()
        }
        updateTabSelection()
        invalidate()
    }

    fun setBackdropSource(source: View?) {
        if (backdropSource === source) return
        backdropSource = source
        bindBackdropObserver()
        backdropDirty = true
        if (!externalTransition) requestBackdropCapture()
    }

    fun setDragStartListener(listener: ((Float) -> Unit)?) {
        onDragStart = listener
    }

    fun setDragPositionListener(listener: ((Float) -> Unit)?) {
        onDragPosition = listener
    }

    fun selectNavigation(target: Int) {
        if (target !in 0 until childCount) return
        val changed = selectedIndex != target
        selectedIndex = target
        updateTabSelection()
        if (changed && !externalTransition && externalFraction == null) {
            animateTo(target.toFloat())
        } else if (externalTransition || externalFraction != null) {
            targetPosition = target.toFloat()
        }
        invalidate()
    }

    private fun animateTo(target: Float) {
        val bounded = target.coerceIn(0f, (childCount - 1).coerceAtLeast(0).toFloat())
        if (animator != null && targetPosition == bounded) return
        targetPosition = bounded
        cancelPositionAnimation()
        if (externalTransition || abs(renderedPosition - bounded) < .001f) {
            renderedPosition = bounded
            updateTabSelection()
            invalidate()
            return
        }
        val start = renderedPosition
        motionDirection = if (bounded > start) 1f else -1f
        val animation = ValueAnimator.ofFloat(0f, 1f)
        animation.duration = (300f * abs(bounded - start).coerceAtMost(1f)).toLong().coerceAtLeast(100L)
        animation.interpolator = springInterpolator
        animation.addUpdateListener { value ->
            if (animator !== animation) return@addUpdateListener
            val progress = value.animatedValue as Float
            renderedPosition = start + (bounded - start) * progress
            updateTabSelection()
            invalidate()
        }
        animation.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (animator === animation) {
                    renderedPosition = bounded
                    animator = null
                    updateTabSelection()
                    invalidate()
                }
            }
        })
        animator = animation
        animation.start()
    }

    private fun cancelPositionAnimation() {
        val previous = animator
        animator = null
        previous?.cancel()
    }

    fun bindTabs(active: Int, inactive: Int, ripple: Int, radiusDp: Int, marginPx: Int,
        onTab: (Int) -> Unit) {
        onTabClick = onTab
        activeTabColor = active
        inactiveTabColor = inactive
        val palette = listOf(active, inactive, ripple, radiusDp, marginPx)
        if (tabPalette == palette && childCount == 5) return
        tabPalette = palette
        removeAllViews()
        val names = arrayOf("主页", "功能", "插件", "日志", "设置")
        for (index in names.indices) {
            val tab = LinearLayout(hostActivity).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                isFocusable = true
                contentDescription = names[index]
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                val mask = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(radiusDp.toFloat())
                }
                background = RippleDrawable(ColorStateList.valueOf(ripple), null, mask)
                setOnClickListener { onTabClick?.invoke(index) }
            }
            val activeIcon = createTabIcon(index, active)
            val inactiveIcon = createTabIcon(index, inactive)
            tabActiveIcons[index] = activeIcon
            tabInactiveIcons[index] = inactiveIcon
            val icons = FrameLayout(hostActivity).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                addView(inactiveIcon, FrameLayout.LayoutParams(-1, -1))
                addView(activeIcon, FrameLayout.LayoutParams(-1, -1))
            }
            val label = TextView(hostActivity).apply {
                text = names[index]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsHome.Styles.NAV_LABEL_SP.toFloat())
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                includeFontPadding = false
                setPadding(0, 0, 0, 0)
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            tabLabels[index] = label
            tab.addView(icons, LinearLayout.LayoutParams(dp(24f).toInt(), dp(24f).toInt()))
            tab.addView(label, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(1f).toInt() })
            addView(tab, LinearLayout.LayoutParams(0, -1, 1f).apply {
                marginStart = marginPx
                marginEnd = marginPx
            })
        }
        updateTabSelection()
    }

    private fun updateTabSelection() {
        for (index in 0 until minOf(childCount, 5)) {
            val tab = getChildAt(index) as? LinearLayout ?: continue
            tab.isSelected = index == selectedIndex
            val weight = (1f - abs(renderedPosition - index)).coerceIn(0f, 1f)
            tabActiveIcons[index]?.alpha = weight
            tabInactiveIcons[index]?.alpha = 1f - weight
            fun channel(shift: Int): Int {
                val a = (inactiveTabColor ushr shift) and 255
                val b = (activeTabColor ushr shift) and 255
                return (a + (b - a) * weight).roundToInt().coerceIn(0, 255)
            }
            val color = (channel(24) shl 24) or (channel(16) shl 16) or
                (channel(8) shl 8) or channel(0)
            tabLabels[index]?.setTextColor(color)
        }
    }

    private fun createTabIcon(index: Int, color: Int): View = when (index) {
        SettingsHome.TAB_HOME -> WekitTabIcon(hostActivity, WekitTabIcon.Kind.HOME, color)
        SettingsHome.TAB_FEATURES -> WekitTabIcon(hostActivity, WekitTabIcon.Kind.TUNE, color)
        SettingsHome.TAB_PLUGINS -> SettingsIcon(hostActivity, SettingsIcon.Kind.PUZZLE, color)
        SettingsHome.TAB_LOGS -> WekitTabIcon(hostActivity, WekitTabIcon.Kind.ARTICLE, color)
        else -> SettingsIcon(hostActivity, SettingsIcon.Kind.SETTINGS, color)
    }

    private fun animatePress(pressed: Boolean) {
        val previous = pressAnimator
        pressAnimator = null
        previous?.cancel()
        val startProgress = pressProgress
        val endProgress = if (pressed) 1f else 0f
        val startX = pressX
        val startY = pressY
        val endX = if (pressed) pressX else pressDownX
        val endY = if (pressed) pressY else pressDownY
        if (abs(startProgress - endProgress) < .001f && abs(startX - endX) < .5f && abs(startY - endY) < .5f) {
            pressProgress = endProgress
            pressX = endX
            pressY = endY
            invalidate()
            return
        }
        val animation = ValueAnimator.ofFloat(0f, 1f)
        pressAnimator = animation
        animation.duration = if (pressed) 130L else 190L
        animation.interpolator = springInterpolator
        animation.addUpdateListener { value ->
            if (pressAnimator !== animation) return@addUpdateListener
            val progress = value.animatedValue as Float
            pressProgress = startProgress + (endProgress - startProgress) * progress
            pressX = startX + (endX - startX) * progress
            pressY = startY + (endY - startY) * progress
            invalidate()
        }
        animation.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (pressAnimator === animation) {
                    pressProgress = endProgress
                    pressX = endX
                    pressY = endY
                    pressAnimator = null
                    invalidate()
                }
            }
        })
        animation.start()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (childCount < 2) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> beginTouch(ev)
            MotionEvent.ACTION_MOVE -> {
                pressX = ev.x
                pressY = ev.y
                invalidate()
                if (startDrag(ev)) return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) {
                trackingTouch = false
                animatePress(false)
            }
        }
        return dragging
    }

    private fun beginTouch(ev: MotionEvent) {
        trackingTouch = true
        downX = ev.x
        downY = ev.y
        dragOriginX = downX
        pressDownX = ev.x
        pressDownY = ev.y
        pressX = ev.x
        pressY = ev.y
        dragging = false
        dragStartPosition = renderedPosition
        lastDragSampleX = Float.NaN
        lastDragSampleY = Float.NaN
        animatePress(true)
    }

    private fun startDrag(ev: MotionEvent): Boolean {
        if (dragging || !trackingTouch) return dragging
        val dx = ev.x - downX
        val dy = ev.y - downY
        if (abs(dx) <= touchSlop || abs(dx) <= abs(dy)) return false
        cancelPositionAnimation()
        dragOriginTab = selectedIndex
        dragStartPosition = renderedPosition
        onDragStart?.invoke(dragStartPosition)
        dragOriginX = downX + if (dx > 0f) touchSlop.toFloat() else -touchSlop.toFloat()
        dragging = true
        parent?.requestDisallowInterceptTouchEvent(true)
        // The intercepting MOVE is not guaranteed to be delivered to onTouchEvent again.
        updateTouchPosition(ev)
        return true
    }

    private fun updateTouchPosition(ev: MotionEvent) {
        if (lastDragSampleX == ev.x && lastDragSampleY == ev.y) return
        lastDragSampleX = ev.x
        lastDragSampleY = ev.y
        pressX = ev.x
        pressY = ev.y
        val tabWidth = ((width - paddingLeft - paddingRight).toFloat() / childCount).coerceAtLeast(1f)
        val value = (dragStartPosition + (ev.x - dragOriginX) / tabWidth)
            .coerceIn(0f, (childCount - 1).toFloat())
        setExternalFraction(value)
        onDragPosition?.invoke(value)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (childCount < 2) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!trackingTouch) beginTouch(ev)
                // Padding/gaps must not leak a partially owned sequence to the page underneath.
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) updateTouchPosition(ev) else startDrag(ev)
                return trackingTouch
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    trackingTouch = false
                    animatePress(false)
                    performClick()
                    return true
                }
                updateTouchPosition(ev)
                dragging = false
                trackingTouch = false
                animatePress(false)
                val value = externalFraction ?: selectedIndex.toFloat()
                val target = value.roundToInt().coerceIn(0, childCount - 1)
                if (onSelect != null) {
                    // Keep the last sample visible while the page owner takes over settling.
                    onSelect?.invoke(target)
                    if (!externalTransition) {
                        selectNavigation(target)
                        setExternalFraction(null)
                    }
                } else {
                    setExternalFraction(null)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasDragging = dragging
                dragging = false
                trackingTouch = false
                animatePress(false)
                if (wasDragging) {
                    if (onDragStart != null && onSelect != null) onSelect?.invoke(dragOriginTab)
                    if (!externalTransition) setExternalFraction(null)
                }
                return true
            }
        }
        return dragging
    }

    private fun dp(value: Float) = value * density

    private fun colorWithAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f + .5f).toInt()
        return (a shl 24) or (color and 0x00ffffff)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bindBackdropObserver()
        requestBackdropCapture()
    }

    override fun onDetachedFromWindow() {
        cancelPositionAnimation()
        val previousPress = pressAnimator
        pressAnimator = null
        previousPress?.cancel()
        pressProgress = 0f
        trackingTouch = false
        dragging = false
        backdropObserver?.let { observer ->
            if (observer.isAlive) observer.removeOnScrollChangedListener(scrollListener)
        }
        observedBackdropSource?.removeOnLayoutChangeListener(sourceLayoutListener)
        observedBackdropSource = null
        backdropObserver = null
        removeCallbacks(backdropCapture)
        backdropCapturePosted = false
        material?.setBackdrop(null, 0f, 0f)
        backdrop = null
        // Dropping references is safe for RenderThread; never erase/recycle a displayed input.
        backdropBuffers.fill(null)
        backdropBufferIndex = -1
        backdropDirty = true
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        requestBackdropCapture()
    }

    private fun bindBackdropObserver() {
        backdropObserver?.let { observer ->
            if (observer.isAlive) observer.removeOnScrollChangedListener(scrollListener)
        }
        observedBackdropSource?.removeOnLayoutChangeListener(sourceLayoutListener)
        observedBackdropSource = null
        backdropObserver = null
        if (!isAttachedToWindow) return
        backdropSource?.let { source ->
            source.addOnLayoutChangeListener(sourceLayoutListener)
            observedBackdropSource = source
            source.viewTreeObserver.let { observer ->
                if (observer.isAlive) {
                    observer.addOnScrollChangedListener(scrollListener)
                    backdropObserver = observer
                }
            }
        }
    }

    private fun requestBackdropCapture() {
        backdropDirty = true
        if (externalTransition || !glass || material == null || materialFailed ||
            !isAttachedToWindow || backdropCapturePosted) return
        backdropCapturePosted = true
        postOnAnimation(backdropCapture)
    }

    private fun rounded(path: Path, left: Float, top: Float, right: Float, bottom: Float) {
        val radius = (bottom - top) * .5f
        path.reset()
        path.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW)
    }

    /**
     * WeKit blurs the live content beneath the bar (4dp) and applies vibrancy.
     * We play the same page strip into a low-resolution ARGB bitmap (bilinear
     * upscaling supplies the blur), saturate it, then hand it to LiquidGlassMaterial33.
     */
    private fun captureBackdrop() {
        if (externalTransition || !glass) return
        val source = backdropSource ?: return
        val lens = material ?: return
        if (materialFailed || !source.isAttachedToWindow || width <= 0 || height <= 0) return
        if (!backdropDirty && backdrop != null) return
        val now = SystemClock.uptimeMillis()
        if (backdrop != null && now - capturedAt < 28L) {
            requestBackdropCapture()
            return
        }
        getLocationInWindow(barLocation)
        source.getLocationInWindow(sourceLocation)
        val left = barLocation[0] - sourceLocation[0]
        val top = barLocation[1] - sourceLocation[1]
        if (left < 0 || top < 0 || left + width > source.width || top + height > source.height) return
        val bitmapWidth = (width / 4f).roundToInt().coerceAtLeast(1)
        val bitmapHeight = (height / 4f).roundToInt().coerceAtLeast(1)
        val nextIndex = (backdropBufferIndex + 1) % 2
        val bitmap = try {
            val cached = backdropBuffers[nextIndex]
            if (cached != null && !cached.isRecycled && cached.width == bitmapWidth &&
                cached.height == bitmapHeight) cached
            else Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888).also {
                backdropBuffers[nextIndex] = it
            }
        } catch (_: Throwable) {
            materialFailed = true
            return
        }
        try {
            // Only the inactive buffer is mutable. The material keeps the other one untouched.
            bitmap.eraseColor(Color.TRANSPARENT)
            backdropCanvas.setBitmap(bitmap)
            val save = backdropCanvas.save()
            try {
                backdropCanvas.scale(bitmapWidth.toFloat() / width, bitmapHeight.toFloat() / height)
                backdropCanvas.translate(-left.toFloat(), -top.toFloat())
                backdropCanvas.clipRect(left.toFloat(), top.toFloat(),
                    (left + width).toFloat(), (top + height).toFloat())
                backdropCanvas.saveLayer(null, vibrance)
                source.draw(backdropCanvas)
            } finally {
                backdropCanvas.restoreToCount(save)
                backdropCanvas.setBitmap(null)
            }
            lens.setBackdrop(bitmap, width.toFloat(), height.toFloat())
            backdrop = bitmap
            backdropBufferIndex = nextIndex
            backdropDirty = false
            capturedAt = now
            invalidate()
        } catch (_: Throwable) {
            materialFailed = true
        }
    }

    private fun drawFallbackGlass(canvas: Canvas) {
        fill.style = Paint.Style.FILL
        fill.shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
            if (dark) intArrayOf(0x26FFFFFF, 0x10FFFFFF, 0x00FFFFFF)
            else intArrayOf(0x33FFFFFF, 0x1AFFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        canvas.drawPath(container, fill)
        fill.shader = null
    }

    override fun dispatchDraw(canvas: Canvas) {
        val widthF = width.toFloat()
        val heightF = height.toFloat()
        if (widthF <= 0f || heightF <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        rect.set(0f, 0f, widthF, heightF)
        rounded(container, 0f, 0f, widthF, heightF)
        val save = canvas.save()
        val stretch = (dp(16f) / widthF).coerceIn(0f, .06f) * pressProgress
        if (stretch > 0f) canvas.scale(1f + stretch, 1f + stretch, widthF * .5f, heightF * .5f)
        if (!glass) {
            fill.style = Paint.Style.FILL
            fill.color = navFillColor
            canvas.drawPath(container, fill)
        } else {
            val lens = material
            if (lens != null && !materialFailed && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
                val bitmap = backdrop
                if (bitmap != null) {
                    try {
                        lens.draw(canvas, container, rect, 0f, dark)
                    } catch (_: Throwable) {
                        materialFailed = true
                        backdrop = null
                        backdropDirty = true
                        drawFallbackGlass(canvas)
                    }
                } else {
                    drawFallbackGlass(canvas)
                }
            } else {
                drawFallbackGlass(canvas)
            }
            tint.color = colorWithAlpha(surfaceColor, 0.40f)
            canvas.drawPath(container, tint)
            border.strokeWidth = dp(1f)
            border.color = colorWithAlpha(Color.WHITE, 0.12f)
            canvas.drawPath(container, border)
            if (pressProgress > .001f) {
                touchGlow.shader = RadialGradient(
                    pressX, pressY, maxOf(dp(64f), heightF * 1.15f),
                    intArrayOf(colorWithAlpha(Color.WHITE, .12f * pressProgress), 0x00FFFFFF),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawPath(container, touchGlow)
                touchGlow.shader = null
            }
        }
        drawSelectedPill(canvas)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }

    private fun drawSelectedPill(canvas: Canvas) {
        val widthF = width.toFloat()
        val heightF = height.toFloat()
        if (childCount == 0) return
        val position = renderedPosition.coerceIn(0f, (childCount - 1).toFloat())
        val lo = floor(position).toInt()
        val hi = (lo + 1).coerceAtMost(childCount - 1)
        val a = getChildAt(lo) ?: return
        val b = getChildAt(hi) ?: a
        if (a.right <= a.left || b.right <= b.left) return
        val inset = dp(2f)
        val t = (position - lo).coerceIn(0f, 1f)
        val aCenter = (a.left + a.right) * .5f
        val bCenter = (b.left + b.right) * .5f
        val aWidth = (a.right - a.left - inset * 2f).coerceAtLeast(1f)
        val bWidth = (b.right - b.left - inset * 2f).coerceAtLeast(1f)
        // Position is already spring-eased by the owner, or linear under a finger. Do not
        // ease it a second time: only the bounded width/refraction carry the liquid wave.
        val wave = sin(Math.PI.toFloat() * t)
        val stretch = minOf(abs(bCenter - aCenter) * .15f, maxOf(aWidth, bWidth) * .16f) *
            wave * (1f + .15f * sin(2f * Math.PI.toFloat() * t))
        val pillWidth = (aWidth + (bWidth - aWidth) * t + stretch).coerceAtMost(widthF)
        val center = aCenter + (bCenter - aCenter) * t
        val left = (center - pillWidth * .5f).coerceAtLeast(0f)
        val right = (center + pillWidth * .5f).coerceAtMost(widthF)
        val bend = motionDirection * wave
        val top = dp(4f)
        val bottom = heightF - dp(4f)
        if (bottom <= top || right <= left) return
        rounded(pill, left, top, right, bottom)
        pillRect.set(left, top, right, bottom)
        if (glass) {
            val lens = material
            if (lens != null && !materialFailed && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
                val bitmap = backdrop
                if (bitmap != null) {
                    try {
                        lens.draw(canvas, pill, pillRect, bend, dark)
                    } catch (_: Throwable) {
                        materialFailed = true
                    }
                }
            }
            shade.color = if (dark) colorWithAlpha(Color.WHITE, 0.10f)
            else colorWithAlpha(Color.BLACK, 0.10f)
            canvas.drawPath(pill, shade)
            border.strokeWidth = dp(1f)
            border.color = colorWithAlpha(Color.WHITE, 0.10f)
            canvas.drawPath(pill, border)
        } else {
            shade.color = selectedColor
            canvas.drawPath(pill, shade)
        }
    }
}

/** Material Symbols-style outlined glyphs used by WeKit's four/five-tab bar. */
private class WekitTabIcon(context: android.content.Context, private val kind: Kind, color: Int) : View(context) {
    enum class Kind { HOME, TUNE, ARTICLE }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        if (scale <= 0f) return
        val save = canvas.save()
        canvas.translate((width - scale * 24f) / 2f, (height - scale * 24f) / 2f)
        canvas.scale(scale, scale)
        when (kind) {
            Kind.HOME -> {
                path.reset()
                path.moveTo(3.5f, 10.5f)
                path.lineTo(12f, 3.5f)
                path.lineTo(20.5f, 10.5f)
                path.lineTo(20.5f, 20f)
                path.lineTo(3.5f, 20f)
                path.close()
                canvas.drawPath(path, paint)
            }
            Kind.TUNE -> {
                for ((y, x) in listOf(6f to 14f, 12f to 8f, 18f to 16f)) {
                    paint.style = Paint.Style.STROKE
                    canvas.drawLine(3f, y, x - 3f, y, paint)
                    canvas.drawLine(x + 3f, y, 21f, y, paint)
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(x, y, 2.6f, paint)
                }
            }
            Kind.ARTICLE -> {
                rect.set(5f, 3f, 19f, 21f)
                canvas.drawRoundRect(rect, 2.5f, 2.5f, paint)
                for (y in floatArrayOf(8f, 12f, 16f)) {
                    canvas.drawLine(8.5f, y, 15.5f, y, paint)
                }
            }
        }
        canvas.restoreToCount(save)
    }
}

/** Outlined check-circle matching WeKit's Home status card leading icon. */
private class WekitCheckIcon(context: android.content.Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 1.9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        if (scale <= 0f) return
        val save = canvas.save()
        canvas.translate((width - scale * 24f) / 2f, (height - scale * 24f) / 2f)
        canvas.scale(scale, scale)
        canvas.drawCircle(12f, 12f, 9f, paint)
        path.reset()
        path.moveTo(7.4f, 12.2f)
        path.lineTo(10.7f, 15.4f)
        path.lineTo(16.6f, 8.6f)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)
    }
}

/** Outlined 24dp leading glyphs used by the WeKit-style Device information rows. */
private class WekitInfoIcon(context: android.content.Context, private val kind: Kind, color: Int) : View(context) {
    enum class Kind { CHAT, CUBE, CLOCK, PHONE, ANDROID, LAYERS }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 1.7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 24f
        if (scale <= 0f) return
        val save = canvas.save()
        canvas.translate((width - scale * 24f) / 2f, (height - scale * 24f) / 2f)
        canvas.scale(scale, scale)
        when (kind) {
            Kind.CHAT -> {
                rect.set(3.5f, 4.5f, 20.5f, 16.5f)
                canvas.drawRoundRect(rect, 3f, 3f, paint)
                path.reset()
                path.moveTo(7.5f, 16.5f)
                path.lineTo(7.5f, 21f)
                path.lineTo(12.5f, 16.5f)
                canvas.drawPath(path, paint)
                canvas.drawLine(8f, 9f, 16f, 9f, paint)
                canvas.drawLine(8f, 12.5f, 14f, 12.5f, paint)
            }
            Kind.CUBE -> {
                path.reset()
                path.moveTo(12f, 3.2f)
                path.lineTo(20f, 7.6f)
                path.lineTo(20f, 16.4f)
                path.lineTo(12f, 20.8f)
                path.lineTo(4f, 16.4f)
                path.lineTo(4f, 7.6f)
                path.close()
                canvas.drawPath(path, paint)
                canvas.drawLine(4f, 7.6f, 12f, 12f, paint)
                canvas.drawLine(20f, 7.6f, 12f, 12f, paint)
                canvas.drawLine(12f, 12f, 12f, 20.8f, paint)
            }
            Kind.CLOCK -> {
                canvas.drawCircle(12f, 12f, 8.6f, paint)
                path.reset()
                path.moveTo(12f, 7f)
                path.lineTo(12f, 12f)
                path.lineTo(15.6f, 14f)
                canvas.drawPath(path, paint)
            }
            Kind.PHONE -> {
                rect.set(7f, 2.5f, 17f, 21.5f)
                canvas.drawRoundRect(rect, 2.4f, 2.4f, paint)
                canvas.drawLine(10.5f, 18.4f, 13.5f, 18.4f, paint)
            }
            Kind.ANDROID -> {
                path.reset()
                path.moveTo(5.2f, 11.5f)
                path.arcTo(RectF(5.2f, 5.5f, 18.8f, 17.5f), 180f, 180f, false)
                canvas.drawPath(path, paint)
                canvas.drawLine(8f, 5.2f, 6.4f, 3f, paint)
                canvas.drawLine(16f, 5.2f, 17.6f, 3f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(9.4f, 10.2f, 1f, paint)
                canvas.drawCircle(14.6f, 10.2f, 1f, paint)
                paint.style = Paint.Style.STROKE
                canvas.drawLine(6.2f, 13.2f, 4.2f, 15.6f, paint)
                canvas.drawLine(17.8f, 13.2f, 19.8f, 15.6f, paint)
                canvas.drawLine(9f, 14f, 9f, 17.2f, paint)
                canvas.drawLine(15f, 14f, 15f, 17.2f, paint)
                canvas.drawLine(5.2f, 13.5f, 18.8f, 13.5f, paint)
            }
            Kind.LAYERS -> {
                path.reset()
                path.moveTo(12f, 3.2f)
                path.lineTo(21f, 8f)
                path.lineTo(12f, 12.8f)
                path.lineTo(3f, 8f)
                path.close()
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(3f, 12f)
                path.lineTo(12f, 16.8f)
                path.lineTo(21f, 12f)
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(3f, 16f)
                path.lineTo(12f, 20.8f)
                path.lineTo(21f, 16f)
                canvas.drawPath(path, paint)
            }
        }
        canvas.restoreToCount(save)
    }
}

/** Native, resource-independent home surface. Routes/data are always supplied by the caller. */
object SettingsHome {
    const val TAB_HOME = 0
    const val TAB_FEATURES = 1
    const val TAB_PLUGINS = 2
    const val TAB_LOGS = 3
    const val TAB_SETTINGS = 4
    private const val TAB_COUNT = 5

    @Volatile private var lastSelectedTab = -1

    fun createNavigation(activity: Activity, backdropSource: View?): LinearLayout =
        WekitGlassNavBar(activity, backdropSource)

    fun resetNavigation() {
        lastSelectedTab = -1
    }

    fun setNavigationDrag(navigation: LinearLayout?, fraction: Float?) {
        (navigation as? WekitGlassNavBar)?.setExternalFraction(fraction)
    }

    /** The actual displayed position, including an interrupted local spring. */
    fun navigationPosition(navigation: LinearLayout?): Float? =
        (navigation as? WekitGlassNavBar)?.navigationPosition()

    fun setNavigationBackdrop(navigation: LinearLayout?, source: View?) {
        (navigation as? WekitGlassNavBar)?.setBackdropSource(source)
    }

    /** While active the host alone supplies progress and the glass strip remains frozen. */
    fun setNavigationTransition(navigation: LinearLayout?, active: Boolean) {
        (navigation as? WekitGlassNavBar)?.setExternalTransition(active)
    }

    fun selectNavigation(navigation: LinearLayout?, target: Int) {
        (navigation as? WekitGlassNavBar)?.selectNavigation(target)
    }

    fun setNavigationDragStartListener(navigation: LinearLayout?, listener: ((Float) -> Unit)?) {
        (navigation as? WekitGlassNavBar)?.setDragStartListener(listener)
    }

    fun setNavigationDragListener(navigation: LinearLayout?, listener: ((Float) -> Unit)?) {
        (navigation as? WekitGlassNavBar)?.setDragPositionListener(listener)
    }

    data class Entry(val title: String, val subtitle: String, val id: String)

    /** Set by the owner from confirmed UI-only preferences before rendering. */
    @Volatile var moduleStyle: ModuleUiStyle.Kind = ModuleUiStyle.DEFAULT

    /** dp/sp, not screenshot pixels. The caller owns all system/window insets. */
    object Styles {
        const val ROOT_HORIZONTAL_DP = 12
        const val TITLE_TOP_DP = 28
        const val TITLE_BOTTOM_DP = 16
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
        const val NAV_LABEL_SP = 11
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
        bottomGlass: Boolean = false,
        versionLabel: String = "",
        buildTimeLabel: String = "",
        onLearnMore: (() -> Unit)? = null
    ) {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
        fun color(light: String, dark: String) = Color.parseColor(if (night) dark else light)
        val kind = moduleStyle
        val tokens = ModuleUiStyle.tokens(kind, night)
        val wekit = kind == ModuleUiStyle.Kind.MATERIAL3
        val surface = tokens.surface
        val ink = tokens.ink
        val secondary = tokens.secondary
        val ripple = color("#14000000", "#24FFFFFF")
        val accent = if (wekit) color("#336940", "#99D4A2") else accentOverride ?: when (kind) {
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
        val primaryText = if (wekit) ink else blend(accent, ink, 0.15f)
        val secondaryText = if (wekit) secondary else blend(accent, secondary, 0.38f)
        val inactiveTab = if (wekit) secondary else blend(ink, accent, 0.50f)
        val selected = if (wekit) tokens.selected else selectedOverride ?: blend(tokens.selected, accent, 0.25f)
        val searchFill = if (wekit) tokens.search else blend(tokens.search, accent, 0.15f)
        val cardFill = if (wekit) surface else blend(surface, accent, 0.035f)
        val navFill = if (wekit) surface else blend(surface, accent, 0.06f)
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
        val titleText = when (selectedTab) {
            TAB_HOME -> "黑耳钉"
            TAB_FEATURES -> "功能"
            TAB_PLUGINS -> "插件"
            TAB_LOGS -> "日志"
            TAB_SETTINGS -> "设置"
            else -> "黑耳钉"
        }
        val title = label(titleText, tokens.titleSp, primaryText).apply {
            if (outlined) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
        }
        titleRow.addView(title, LinearLayout.LayoutParams(-2, -2))
        root.addView(titleRow, LinearLayout.LayoutParams(-1, -2))

        navigation.orientation = LinearLayout.HORIZONTAL
        navigation.gravity = Gravity.CENTER_VERTICAL
        navigation.translationZ = 0f
        val customBar = navigation is WekitGlassNavBar
        if (!customBar) {
            navigation.elevation = if (bottomGlass) dp(4).toFloat() else 0f
            navigation.background = rounded(navFill, tokens.navRadiusDp, stroke = outlined)
        }
        navigation.setPadding(dp(4), dp(4), dp(4), dp(4))
        navigation.minimumHeight = dp(Styles.NAV_HEIGHT_DP)
        val tabNames = listOf("主页", "功能", "插件", "日志", "设置")
        val previousTab = lastSelectedTab
        if (navigation is WekitGlassNavBar) {
            navigation.bindTabs(accent, inactiveTab, ripple, tokens.navRadiusDp,
                if (expressive || outlined) dp(1) else 0, onTab)
        } else {
            navigation.removeAllViews()
            for (index in 0 until TAB_COUNT) {
                val name = tabNames[index]
                val active = index == selectedTab
                val tabColor = if (active) accent else inactiveTab
                val tab = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isSelected = active
                    isFocusable = true
                    contentDescription = name
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    val activeBackground: Drawable? =
                        if (!customBar && active) rounded(selected, tokens.navRadiusDp) else null
                    background = RippleDrawable(
                        ColorStateList.valueOf(ripple), activeBackground,
                        rounded(Color.WHITE, tokens.navRadiusDp)
                    )
                    setOnClickListener { onTab(index) }
                }
                val icon: View = when (index) {
                    TAB_HOME -> WekitTabIcon(activity, WekitTabIcon.Kind.HOME, tabColor)
                    TAB_FEATURES -> WekitTabIcon(activity, WekitTabIcon.Kind.TUNE, tabColor)
                    TAB_PLUGINS -> SettingsIcon(activity, SettingsIcon.Kind.PUZZLE, tabColor)
                    TAB_LOGS -> WekitTabIcon(activity, WekitTabIcon.Kind.ARTICLE, tabColor)
                    else -> SettingsIcon(activity, SettingsIcon.Kind.SETTINGS, tabColor)
                }
                tab.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
                tab.addView(label(name, Styles.NAV_LABEL_SP, tabColor).apply {
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(1) })
                navigation.addView(tab, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (expressive || outlined) { marginStart = dp(1); marginEnd = dp(1) }
                })
            }
        }
        if (navigation is WekitGlassNavBar) {
            navigation.configure(
                target = selectedTab,
                previous = previousTab,
                glass = bottomGlass,
                dark = night,
                surfaceColor = if (wekit) searchFill else surface,
                navFillColor = navFill,
                selectedColor = selected,
                activeTabColor = accent,
                inactiveTabColor = inactiveTab,
                onSelect = onTab
            )
        }
        lastSelectedTab = selectedTab

        if (selectedTab == TAB_HOME) {
            val onAccent = if ((Color.red(accent) * 0.299f + Color.green(accent) * 0.587f +
                    Color.blue(accent) * 0.114f) / 255f > 0.58f) Color.BLACK else Color.WHITE
            val sideMargin = dp(4)

            fun addSectionTitle(value: String) {
                root.addView(label(value, 14, if (wekit) accent else secondaryText).apply {
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(4), dp(24), 0, dp(8))
                    if (Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
                }, LinearLayout.LayoutParams(-1, -2))
            }

            fun addInfoRow(
                title: String,
                description: String,
                icon: WekitInfoIcon.Kind? = null,
                action: (() -> Unit)? = null
            ) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(tokens.rowHeightDp)
                    val base = rounded(surface, tokens.cardRadiusDp, stroke = outlined)
                    background = if (action != null) RippleDrawable(
                        ColorStateList.valueOf(ripple), base, rounded(Color.WHITE, tokens.cardRadiusDp)
                    ) else base
                    clipToOutline = !outlined
                    if (action != null) {
                        isFocusable = true
                        setOnClickListener { action() }
                    }
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                }
                if (icon != null) {
                    row.addView(WekitInfoIcon(activity, icon, secondaryText),
                        LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) })
                }
                val texts = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label(title, 16, primaryText).apply {
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    }, LinearLayout.LayoutParams(-1, -2))
                    if (description.isNotBlank()) addView(label(description, 14, secondaryText).apply {
                        setPadding(0, dp(2), 0, 0)
                    }, LinearLayout.LayoutParams(-1, -2))
                }
                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                root.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                    marginStart = sideMargin; marginEnd = sideMargin
                    bottomMargin = dp(tokens.cardGapDp.coerceAtLeast(2))
                })
            }

            val statusCard = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(surface, tokens.cardRadiusDp)
                setPadding(dp(16), dp(16), dp(16), dp(16))
            }
            statusCard.addView(WekitCheckIcon(activity, primaryText),
                LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) })
            val statusLabels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("模块已激活", 16, primaryText).apply {
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }, LinearLayout.LayoutParams(-1, -2))
                if (versionLabel.isNotBlank()) addView(label(versionLabel, 14, secondaryText).apply {
                    setPadding(0, dp(2), 0, 0)
                }, LinearLayout.LayoutParams(-1, -2))
            }
            statusCard.addView(statusLabels, LinearLayout.LayoutParams(0, -2, 1f))
            statusCard.addView(label("libxposed", 11, onAccent).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = rounded(accent, 24)
                setPadding(dp(6), dp(3), dp(6), dp(3))
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
            root.addView(statusCard, LinearLayout.LayoutParams(-1, -2).apply {
                marginStart = sideMargin; marginEnd = sideMargin
                topMargin = dp(12); bottomMargin = dp(12)
            })

            addSectionTitle("设备信息")
            val wechatVersion = runCatching {
                val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
                val version = info.versionName?.takeIf { it.isNotBlank() } ?: return@runCatching "未知"
                @Suppress("DEPRECATION")
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                "$version ($code)"
            }.getOrDefault("未知")
            val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "未知" }
            val androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            addInfoRow("微信版本", wechatVersion, WekitInfoIcon.Kind.CHAT)
            addInfoRow("模块版本", versionLabel, WekitInfoIcon.Kind.CUBE)
            addInfoRow("构建时间", buildTimeLabel, WekitInfoIcon.Kind.CLOCK)
            addInfoRow("设备型号", deviceModel, WekitInfoIcon.Kind.PHONE)
            addInfoRow("Android 版本", androidVersion, WekitInfoIcon.Kind.ANDROID)
            addInfoRow("加载环境", "当前加载器: libxposed API 102\n当前 Hook 桥: libxposed", WekitInfoIcon.Kind.LAYERS)

            addSectionTitle("了解更多")
            addInfoRow("黑耳钉使用说明", "查看当前运行状态与模块说明", action = onLearnMore)

            return
        }
        if (selectedTab != TAB_FEATURES) return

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
