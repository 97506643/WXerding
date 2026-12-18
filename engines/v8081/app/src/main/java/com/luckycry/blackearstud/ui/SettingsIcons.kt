package com.luckycry.blackearstud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Resource-free vectors: safe in the module Activity and an injected host Context. */
internal class SettingsIcon(context: Context, private val kind: Kind, color: Int) : View(context) {
    enum class Kind { GRID, PLAY, PUZZLE, SETTINGS, SEARCH, CHEVRON, BACK }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val ink = color

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // All paths share a 24 × 24 logical viewbox; never stretch a glyph/font.
        val scale = min(width, height) / 24f
        if (scale <= 0f) return
        val save = canvas.save()
        canvas.translate((width - scale * 24f) / 2f, (height - scale * 24f) / 2f)
        canvas.scale(scale, scale)
        paint.color = ink
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        when (kind) {
            Kind.GRID -> {
                for (x in floatArrayOf(2.5f, 13f)) for (y in floatArrayOf(2.5f, 13f)) {
                    rect.set(x, y, x + 8.5f, y + 8.5f)
                    canvas.drawRoundRect(rect, 1.8f, 1.8f, paint)
                }
            }
            Kind.PLAY -> {
                canvas.drawCircle(12f, 12f, 10f, paint)
                paint.color = Color.WHITE
                path.moveTo(10f, 7.7f)
                path.lineTo(16.2f, 12f)
                path.lineTo(10f, 16.3f)
                path.close()
                canvas.drawPath(path, paint)
            }
            Kind.PUZZLE -> {
                // A single closed silhouette: top/right convex tabs, left/bottom sockets.
                path.moveTo(3f, 5f)
                path.lineTo(8.5f, 5f)
                path.cubicTo(8f, 4.3f, 8f, 3.8f, 8f, 3.3f)
                path.cubicTo(8f, 0f, 14f, 0f, 14f, 3.3f)
                path.cubicTo(14f, 3.8f, 14f, 4.3f, 13.5f, 5f)
                path.lineTo(19f, 5f)
                path.quadTo(20f, 5f, 20f, 6f)
                path.lineTo(20f, 10.5f)
                path.cubicTo(20.7f, 10f, 21.2f, 10f, 21.7f, 10f)
                path.cubicTo(24f, 10f, 24f, 16f, 21.7f, 16f)
                path.cubicTo(21.2f, 16f, 20.7f, 16f, 20f, 15.5f)
                path.lineTo(20f, 21f)
                path.quadTo(20f, 22f, 19f, 22f)
                path.lineTo(14.5f, 22f)
                path.cubicTo(15f, 21.3f, 15f, 20.8f, 15f, 20.3f)
                path.cubicTo(15f, 17f, 9f, 17f, 9f, 20.3f)
                path.cubicTo(9f, 20.8f, 9f, 21.3f, 9.5f, 22f)
                path.lineTo(3f, 22f)
                path.quadTo(2f, 22f, 2f, 21f)
                path.lineTo(2f, 15.5f)
                path.cubicTo(2.7f, 16f, 3.2f, 16f, 3.7f, 16f)
                path.cubicTo(7f, 16f, 7f, 10f, 3.7f, 10f)
                path.cubicTo(3.2f, 10f, 2.7f, 10f, 2f, 10.5f)
                path.lineTo(2f, 6f)
                path.quadTo(2f, 5f, 3f, 5f)
                path.close()
                canvas.drawPath(path, paint)
            }
            Kind.SETTINGS -> {
                // Eight actual teeth, with an even-odd transparent centre (not a sun glyph).
                path.fillType = Path.FillType.EVEN_ODD
                for (tooth in 0 until 8) {
                    val centre = tooth * Math.PI / 4.0 - Math.PI / 2.0
                    val angles = doubleArrayOf(-0.39, -0.24, -0.21, 0.21, 0.24, 0.39)
                    val radii = floatArrayOf(7.6f, 7.6f, 10.7f, 10.7f, 7.6f, 7.6f)
                    for (i in angles.indices) {
                        val angle = centre + angles[i]
                        val x = 12f + cos(angle).toFloat() * radii[i]
                        val y = 12f + sin(angle).toFloat() * radii[i]
                        if (tooth == 0 && i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                }
                path.close()
                path.addCircle(12f, 12f, 3.7f, Path.Direction.CW)
                canvas.drawPath(path, paint)
            }
            Kind.SEARCH -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.7f
                canvas.drawCircle(10.2f, 10.2f, 6.7f, paint)
                canvas.drawLine(15.1f, 15.1f, 21f, 21f, paint)
            }
            Kind.CHEVRON, Kind.BACK -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.2f
                if (kind == Kind.CHEVRON) {
                    path.moveTo(9.5f, 6.5f)
                    path.lineTo(14.5f, 12f)
                    path.lineTo(9.5f, 17.5f)
                } else {
                    path.moveTo(14.5f, 5f)
                    path.lineTo(7.5f, 12f)
                    path.lineTo(14.5f, 19f)
                }
                canvas.drawPath(path, paint)
            }
        }
        canvas.restoreToCount(save)
    }
}
