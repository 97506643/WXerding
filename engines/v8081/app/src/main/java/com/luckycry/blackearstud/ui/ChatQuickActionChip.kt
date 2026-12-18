package com.luckycry.blackearstud.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextPaint
import android.view.Gravity
import android.widget.Button

/** Visual-only single-line capsule. The caller owns the click, session and native action. */
internal object ChatQuickActionChip {
    /** Four complete cells across the current viewport; extra actions remain horizontally scrollable. */
    fun slotWidth(viewportPx: Int, density: Float): Int {
        val safeDensity = density.takeIf { it.isFinite() && it > 0f } ?: 1f
        fun dp(value: Int) = (value * safeDensity + .5f).toInt()
        // Match the two real row paddings (2×round(8dp)); round(16dp) differs by one pixel at some densities.
        return ((viewportPx.toLong() - 2L * dp(8) - 3L * dp(4)) / 4L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** Single line without ellipsis; only compress an over-wide owned label after actual font measurement. */
    fun labelScale(available: Float, measured: Float): Float =
        if (!available.isFinite() || !measured.isFinite() || available <= 0f || measured <= 0f) 1f
        else minOf(1f, available / measured)

    fun create(activity: Activity, semantic: Int, title: String, night: Boolean): Button {
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
        fun rounded(color: Int) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(24).toFloat()
        }
        val icon = ChatQuickActionIcon(activity, ChatQuickActionIcon.forSemantic(semantic),
            ChatQuickActionIcon.badgeColor(semantic))
        val picture = object : Drawable() {
            override fun draw(canvas: Canvas) {
                if (bounds.width() <= 0 || bounds.height() <= 0) return
                if (icon.width != bounds.width() || icon.height != bounds.height()) {
                    icon.layout(0, 0, bounds.width(), bounds.height())
                }
                val saved = canvas.save()
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                icon.draw(canvas)
                canvas.restoreToCount(saved)
            }
            override fun setAlpha(alpha: Int) { icon.alpha = alpha.coerceIn(0, 255) / 255f }
            override fun setColorFilter(colorFilter: ColorFilter?) = Unit
            @Suppress("DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
        }.apply { setBounds(0, 0, dp(16), dp(16)) }
        return object : Button(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                // Fit BEFORE TextView creates its layout. onSizeChanged is too late, and is
                // not called when the font changes but this four-slot cell keeps its width.
                val unscaled = TextPaint(paint).apply { textScaleX = 1f }
                val measured = kotlin.math.ceil(unscaled.measureText(title))
                val next = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) 1f else {
                    // Reserve rounding/overhang slack; a ratio on the exact edge can lose
                    // the last CJK glyph with fractional density or a replacement font.
                    val available = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight - dp(2)
                    labelScale(available.toFloat(), measured)
                }
                if (next != textScaleX) textScaleX = next
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }.apply {
            text = title; textSize = 12f; isAllCaps = false
            setSingleLine(true); ellipsize = null // maxLines alone still allows a hidden wrapped line.
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = true
            gravity = Gravity.CENTER
            minWidth = 0; minHeight = 0; minimumWidth = 0; minimumHeight = dp(44)
            setPadding(dp(3), dp(6), dp(3), dp(6))
            setTextColor(if (night) 0xFFF1F3F6.toInt() else 0xFF242830.toInt())
            setCompoundDrawablesRelative(picture, null, null, null)
            compoundDrawablePadding = dp(3)
            backgroundTintList = null; backgroundTintMode = null
            stateListAnimator = null; elevation = 0f
            background = RippleDrawable(ColorStateList.valueOf(if (night) 0x28FFFFFF else 0x14000000),
                rounded(if (night) 0xFF30343B.toInt() else 0xFFE9EBEE.toInt()), rounded(Color.WHITE))
            contentDescription = title
        }
    }
}
