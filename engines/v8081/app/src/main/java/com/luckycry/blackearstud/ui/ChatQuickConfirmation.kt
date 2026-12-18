package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

/** Resource-independent confirmation card. Styling is local; it never changes the host font/theme. */
internal object ChatQuickConfirmation {
    fun create(activity: Activity, title: String, warning: String, onConfirm: () -> Unit): AlertDialog {
        val metrics = activity.resources.displayMetrics
        val density = metrics.density.takeIf { it.isFinite() && it > 0f } ?: 1f
        fun dp(value: Int) = (value * density + .5f).toInt()
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        fun color(light: String, dark: String) = Color.parseColor(if (night) dark else light)
        val surface = color("#FFFFFF", "#202329")
        val ink = color("#20252C", "#F3F5F7")
        val secondary = color("#68717C", "#B3BCC8")
        val accent = color("#087A50", "#087A50")
        val accentTint = color("#EAF6F0", "#233D33")
        val neutral = color("#F0F2F4", "#333841")
        val riskTint = color("#FFF7EB", "#342E25")
        val riskInk = color("#76501F", "#E7C89A")
        val emblemInk = color("#A56C1B", "#E8B86C")

        fun rounded(fill: Int, radiusDp: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
        }
        // DEFAULT can resolve to an OEM decorative face. Ask for a named sans family explicitly.
        fun label(value: String, size: Float, textColor: Int, medium: Boolean = false) = TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(textColor)
            typeface = Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
            includeFontPadding = true
            isAllCaps = false
            gravity = Gravity.START
        }

        val message = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val emblem = ConfirmationEmblem(activity, title.contains("通话"), emblemInk).apply {
            background = rounded(riskTint, 24)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(emblem, LinearLayout.LayoutParams(dp(44), dp(44)))
        val identity = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        identity.addView(label("操作确认", 11f, accent, true).apply {
            background = rounded(accentTint, 7)
            setPadding(dp(7), dp(2), dp(7), dp(2))
        }, LinearLayout.LayoutParams(-2, -2))
        identity.addView(label("微信原生功能", 12f, secondary),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        header.addView(identity, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        message.addView(header, LinearLayout.LayoutParams(-1, -2))
        message.addView(label(title, 21f, ink, true).apply {
            setLineSpacing(dp(1).toFloat(), 1.04f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(15) })
        message.addView(label("继续前，请确认当前聊天及操作对象", 13f, secondary),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val risk = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(riskTint, 17)
            setPadding(dp(14), dp(11), dp(14), dp(12))
        }
        risk.addView(label("请留意", 11f, emblemInk, true), LinearLayout.LayoutParams(-1, -2))
        risk.addView(label(warning, 15f, riskInk).apply {
            setLineSpacing(dp(3).toFloat(), 1.12f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        message.addView(risk, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(15) })
        message.addView(label("取消不会执行；继续后由微信原生流程处理。", 12f, secondary).apply {
            setLineSpacing(dp(1).toFloat(), 1.08f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(11) })

        val scroll = CappedScrollView(activity, dp(380)).apply {
            isFillViewport = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(message, ViewGroup.LayoutParams(-1, -2))
        }
        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(17), 0, 0)
        }
        fun actionButton(value: String, fill: Int, textColor: Int) = Button(activity).apply {
            text = value
            textSize = 16f
            setTextColor(textColor)
            isAllCaps = false
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = true
            minWidth = 0
            minimumHeight = dp(49)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            stateListAnimator = null
            elevation = 0f
            backgroundTintList = null
            backgroundTintMode = null
            val ripple = color("#20000000", "#30FFFFFF")
            background = RippleDrawable(ColorStateList.valueOf(ripple), rounded(fill, 15), rounded(Color.WHITE, 15))
        }
        val cancel = actionButton("取消", neutral, ink)
        val confirm = actionButton("继续", accent, Color.WHITE)
        actions.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        actions.addView(confirm, LinearLayout.LayoutParams(0, -2, 1f))
        val card = ConfirmationCard(activity, scroll, actions,
            (metrics.heightPixels - dp(64)).coerceAtLeast(dp(1))).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 27)
            setPadding(dp(20), dp(20), dp(20), dp(18))
            addView(scroll, LinearLayout.LayoutParams(-1, -2))
            addView(actions, LinearLayout.LayoutParams(-1, -2))
        }

        val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
            else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val dialog = AlertDialog.Builder(activity, theme).setView(card).create()
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        var consumed = false
        cancel.setOnClickListener { if (dialog.isShowing) dialog.cancel() }
        confirm.setOnClickListener {
            if (!consumed && dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                consumed = true
                // Preserve the parent's focus handoff: record consent while this window is visible.
                try {
                    onConfirm()
                } finally {
                    if (dialog.isShowing) dialog.dismiss()
                }
            }
        }
        dialog.setOnShowListener {
            dialog.window?.let { window ->
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                val screenWidth = metrics.widthPixels.coerceAtLeast(dp(1))
                val width = min(dp(360), (screenWidth - dp(32)).coerceAtLeast(dp(1)))
                window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
            }
        }
        return dialog
    }
}

/** Measures the persistent action row first, so enlarged labels reduce the scroll budget, not clip. */
internal class ConfirmationCard(
    context: Context,
    private val message: CappedScrollView,
    private val actions: LinearLayout,
    val maxHeightPx: Int
) : LinearLayout(context) {
    private val preferredMessageHeight = message.maxHeightPx
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = View.MeasureSpec.getMode(heightMeasureSpec)
        val parentHeight = if (mode == View.MeasureSpec.UNSPECIFIED) maxHeightPx else View.MeasureSpec.getSize(heightMeasureSpec)
        val limit = min(maxHeightPx, parentHeight).coerceAtLeast(1)
        val childWidth = ViewGroup.getChildMeasureSpec(widthMeasureSpec, paddingLeft + paddingRight, -1)
        actions.measure(childWidth, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        message.maxHeightPx = min(preferredMessageHeight,
            (limit - paddingTop - paddingBottom - actions.measuredHeight).coerceAtLeast(1))
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST))
    }
}

/** Entire title and warning remain scrollable at narrow widths and accessibility font scales. */
internal class CappedScrollView(context: Context, var maxHeightPx: Int) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = View.MeasureSpec.getMode(heightMeasureSpec)
        val parentLimit = if (mode == View.MeasureSpec.UNSPECIFIED) maxHeightPx else View.MeasureSpec.getSize(heightMeasureSpec)
        val cap = min(maxHeightPx.coerceAtLeast(1), parentLimit.coerceAtLeast(1))
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST))
    }
}

/** Small native path emblem, never an emoji/font glyph or a dependency on another editor widget. */
internal class ConfirmationEmblem(context: Context, val call: Boolean, private val ink: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height) * .55f
        if (size <= 0f) return
        val save = canvas.save()
        canvas.translate((width - size) / 2f, (height - size) / 2f)
        canvas.scale(size / 24f, size / 24f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            strokeWidth = 1.9f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path()
        if (call) {
            paint.style = Paint.Style.FILL
            path.moveTo(6.6f, 10.8f)
            path.cubicTo(8f, 13.6f, 10.4f, 16f, 13.2f, 17.4f)
            path.lineTo(15.4f, 15.2f)
            path.cubicTo(15.7f, 14.9f, 16.1f, 14.8f, 16.4f, 14.9f)
            path.cubicTo(17.5f, 15.3f, 18.7f, 15.5f, 20f, 15.5f)
            path.cubicTo(20.6f, 15.5f, 21f, 15.9f, 21f, 16.5f)
            path.lineTo(21f, 20f)
            path.cubicTo(21f, 20.6f, 20.6f, 21f, 20f, 21f)
            path.cubicTo(10.6f, 21f, 3f, 13.4f, 3f, 4f)
            path.cubicTo(3f, 3.4f, 3.4f, 3f, 4f, 3f)
            path.lineTo(7.5f, 3f)
            path.cubicTo(8.1f, 3f, 8.5f, 3.4f, 8.5f, 4f)
            path.cubicTo(8.5f, 5.3f, 8.7f, 6.5f, 9.1f, 7.6f)
            path.cubicTo(9.2f, 7.9f, 9.1f, 8.3f, 8.8f, 8.6f)
            path.lineTo(6.6f, 10.8f)
            path.close()
            canvas.drawPath(path, paint)
        } else {
            paint.style = Paint.Style.STROKE
            path.moveTo(12f, 3f)
            path.lineTo(20f, 6f)
            path.lineTo(20f, 11f)
            path.cubicTo(20f, 16f, 16f, 20f, 12f, 22f)
            path.cubicTo(8f, 20f, 4f, 16f, 4f, 11f)
            path.lineTo(4f, 6f)
            path.close()
            canvas.drawPath(path, paint)
            canvas.drawLine(12f, 8f, 12f, 13f, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(12f, 17f, 1f, paint)
        }
        canvas.restoreToCount(save)
    }
}
