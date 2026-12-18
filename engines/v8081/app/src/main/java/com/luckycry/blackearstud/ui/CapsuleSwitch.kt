package com.luckycry.blackearstud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.min
import kotlin.math.roundToInt

/** Resource-independent switch: 50×28dp pill in a >=48dp accessible touch target. */
internal class CapsuleSwitch(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var isChecked: Boolean = false
        private set
    var onColor: Int = ON_COLOR
    var useModuleTrackColor: Boolean = true
    var onToggle: ((Boolean) -> Unit)? = null

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** The owner calls this only from the last confirmed settings snapshot. */
    fun setConfirmedChecked(value: Boolean) {
        if (isChecked == value) return
        isChecked = value
        invalidate()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        setMeasuredDimension(resolveSize((56 * density).roundToInt(), widthMeasureSpec),
            resolveSize((48 * density).roundToInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val shape = CapsuleGeometry.shape(width.toFloat(), height.toFloat(), resources.displayMetrics.density,
            isChecked, layoutDirection == LAYOUT_DIRECTION_RTL)
        paint.style = Paint.Style.FILL
        paint.color = if (isChecked) (if (useModuleTrackColor) moduleTrackColor ?: onColor else onColor) else OFF_COLOR
        paint.alpha = if (isEnabled) 255 else 112
        canvas.drawRoundRect(shape.left, shape.top, shape.right, shape.bottom, shape.radius, shape.radius, paint)
        paint.color = Color.WHITE
        paint.alpha = if (isEnabled) 255 else 180
        canvas.drawCircle(shape.thumbX, shape.thumbY, shape.thumbRadius, paint)
    }

    override fun performClick(): Boolean {
        if (!isEnabled) return false
        super.performClick()
        // Never change local state optimistically. The settings commit owns checked.
        onToggle?.invoke(!isChecked)
        return true
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = isChecked
    }
    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.className = "android.widget.Switch"
        event.isChecked = isChecked
    }

    companion object {
        /** Set only from the confirmed settings UI; shared by module-owned form switches. */
        @Volatile var moduleTrackColor: Int? = null
        const val ON_COLOR: Int = 0xff3480ff.toInt()
        const val OFF_COLOR: Int = 0xffd7d7dc.toInt()
    }
}

/** Pure geometry, independent of host Android framework draw/measure behavior. */
internal object CapsuleGeometry {
    data class Shape(val left: Float, val top: Float, val right: Float, val bottom: Float,
                     val radius: Float, val thumbX: Float, val thumbY: Float, val thumbRadius: Float)
    fun shape(width: Float, height: Float, density: Float, checked: Boolean, rtl: Boolean): Shape {
        val scale = min(density.coerceAtLeast(0f), min(width.coerceAtLeast(0f) / 50f, height.coerceAtLeast(0f) / 28f))
        val w = 50f * scale
        val h = 28f * scale
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        val radius = 14f * scale
        val end = checked.xor(rtl)
        val thumbX = left + if (end) 36f * scale else 14f * scale
        return Shape(left, top, left + w, top + h, radius, thumbX, top + radius, 10f * scale)
    }
}
