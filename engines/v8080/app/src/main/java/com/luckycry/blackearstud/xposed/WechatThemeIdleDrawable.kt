package com.luckycry.blackearstud.xposed

import android.R
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable

/**
 * An idle-transparent copy of a native selector, for explicitly registered content layers only.
 * Active feedback uses the complete native drawable, including its original opaque content.
 * Releasing an interaction hides it immediately; a native ripple's release fade is not preserved.
 */
internal class WechatThemeIdleDrawable(private val delegate: Drawable) : Drawable(), Drawable.Callback {
    private var drawFeedback = hasFeedbackState(delegate.state)

    init {
        delegate.callback = this
    }

    override fun draw(canvas: Canvas) {
        if (isVisible && drawFeedback) delegate.draw(canvas)
    }

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val nativeChanged = delegate.setState(state)
        val next = hasFeedbackState(state)
        val feedbackChanged = drawFeedback != next
        drawFeedback = next
        invalidateSelf()
        return nativeChanged || feedbackChanged
    }

    override fun onBoundsChange(bounds: Rect) = delegate.setBounds(bounds)

    override fun onLevelChange(level: Int): Boolean = delegate.setLevel(level)

    override fun setAlpha(alpha: Int) = delegate.setAlpha(alpha)

    override fun getAlpha(): Int = delegate.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) = delegate.setColorFilter(colorFilter)

    override fun getColorFilter(): ColorFilter? = delegate.colorFilter

    override fun clearColorFilter() = delegate.clearColorFilter()

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val ownChanged = super.setVisible(visible, restart)
        val nativeChanged = delegate.setVisible(visible, restart)
        return ownChanged || nativeChanged
    }

    override fun setHotspot(x: Float, y: Float) = delegate.setHotspot(x, y)

    override fun setHotspotBounds(left: Int, top: Int, right: Int, bottom: Int) =
        delegate.setHotspotBounds(left, top, right, bottom)

    override fun getHotspotBounds(outRect: Rect) = delegate.getHotspotBounds(outRect)

    override fun getPadding(padding: Rect): Boolean = delegate.getPadding(padding)

    override fun getIntrinsicWidth(): Int = delegate.intrinsicWidth

    override fun getIntrinsicHeight(): Int = delegate.intrinsicHeight

    override fun getMinimumWidth(): Int = delegate.minimumWidth

    override fun getMinimumHeight(): Int = delegate.minimumHeight

    override fun onLayoutDirectionChanged(layoutDirection: Int): Boolean =
        delegate.setLayoutDirection(layoutDirection)

    override fun setAutoMirrored(mirrored: Boolean) = delegate.setAutoMirrored(mirrored)

    override fun isAutoMirrored(): Boolean = delegate.isAutoMirrored

    override fun jumpToCurrentState() = delegate.jumpToCurrentState()

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()

    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) =
        scheduleSelf(what, `when`)

    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)

    companion object {
        /** Returns null rather than altering or taking ownership of an unsupported original. */
        fun create(original: Drawable, resources: Resources): Drawable? {
            if (original !is StateListDrawable && original !is RippleDrawable) return null
            val constantState = original.constantState ?: return null
            return try {
                val copy = constantState.newDrawable(resources)
                if (copy === original) return null
                val privateDelegate = copy.mutate()
                if (privateDelegate === original) return null
                WechatThemeIdleDrawable(privateDelegate).apply {
                    setBounds(original.bounds)
                    level = original.level
                    state = original.state.clone()
                    alpha = original.alpha
                    colorFilter = original.colorFilter
                    setVisible(original.isVisible, false)
                    setLayoutDirection(original.layoutDirection)
                    isAutoMirrored = original.isAutoMirrored
                    val hotspotBounds = Rect()
                    original.getHotspotBounds(hotspotBounds)
                    setHotspotBounds(hotspotBounds.left, hotspotBounds.top, hotspotBounds.right, hotspotBounds.bottom)
                }
            } catch (_: Exception) {
                null
            }
        }

        private fun hasFeedbackState(state: IntArray): Boolean = state.any {
            it == R.attr.state_pressed || it == R.attr.state_focused ||
                it == R.attr.state_selected || it == R.attr.state_activated ||
                it == R.attr.state_hovered
        }
    }
}
