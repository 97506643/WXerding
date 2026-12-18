package com.luckycry.blackearstud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Local vector artwork; never looks up WeChat resources or relies on an emoji font. */
internal class ChatQuickActionIcon(context: Context, val kind: Kind, private val ink: Int) : View(context) {
    enum class Kind { ALBUM, CAMERA, VIDEO, GROUP_VOICE, VOICE, LOCATION, FAVORITE, CONTACT, FILE, MUSIC, UP, DOWN, REMOVE, ADD, CHECK }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = min(width, height) / 24f
        if (scale <= 0f) return
        val saved = canvas.save()
        canvas.translate((width - 24f * scale) / 2f, (height - 24f * scale) / 2f)
        canvas.scale(scale, scale)
        paint.color = ink
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.9f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        when (kind) {
            Kind.ALBUM -> {
                rect.set(3f, 4f, 21f, 20f)
                canvas.drawRoundRect(rect, 2.7f, 2.7f, paint)
                canvas.drawCircle(8f, 9f, 1.3f, paint)
                path.moveTo(4f, 17f); path.lineTo(10f, 11.5f); path.lineTo(14f, 15f)
                path.lineTo(17f, 12f); path.lineTo(20f, 15.5f)
                canvas.drawPath(path, paint)
            }
            Kind.CAMERA -> {
                rect.set(2.5f, 6.5f, 21.5f, 20f)
                canvas.drawRoundRect(rect, 3f, 3f, paint)
                path.moveTo(7f, 6.5f); path.lineTo(8.8f, 3.5f); path.lineTo(15.2f, 3.5f); path.lineTo(17f, 6.5f)
                canvas.drawPath(path, paint)
                canvas.drawCircle(12f, 13.2f, 3.6f, paint)
                canvas.drawCircle(18.1f, 9.4f, .5f, paint)
            }
            Kind.VIDEO -> {
                rect.set(2.3f, 5.8f, 16.4f, 18.2f)
                canvas.drawRoundRect(rect, 2.8f, 2.8f, paint)
                path.moveTo(16.6f, 10f); path.lineTo(21.7f, 7.1f); path.lineTo(21.7f, 16.9f); path.lineTo(16.6f, 14f)
                canvas.drawPath(path, paint)
            }
            Kind.GROUP_VOICE -> {
                canvas.drawCircle(8.8f, 8f, 3.1f, paint)
                canvas.drawCircle(16.8f, 9f, 2.4f, paint)
                path.moveTo(2.6f, 19f); path.cubicTo(2.6f, 12.6f, 15f, 12.6f, 15f, 19f)
                path.moveTo(16.8f, 14.2f); path.cubicTo(19.4f, 14.2f, 21.4f, 15.8f, 21.4f, 19f)
                canvas.drawPath(path, paint)
            }
            Kind.VOICE -> {
                path.moveTo(6.7f, 3.3f); path.lineTo(9.2f, 7.2f); path.lineTo(7.3f, 9.3f)
                path.cubicTo(8.9f, 12.7f, 11.4f, 15.2f, 14.8f, 16.7f)
                path.lineTo(17f, 14.8f); path.lineTo(20.8f, 17.3f)
                path.cubicTo(21.2f, 17.7f, 20.6f, 21f, 18f, 21f)
                path.cubicTo(10.2f, 20.2f, 3.8f, 13.7f, 3f, 6f)
                path.cubicTo(3f, 3.4f, 6.2f, 2.8f, 6.7f, 3.3f)
                path.close(); canvas.drawPath(path, paint)
            }
            Kind.LOCATION -> {
                path.moveTo(12f, 21.5f)
                path.cubicTo(9.3f, 18.2f, 5f, 13.7f, 5f, 9f)
                path.cubicTo(5f, .9f, 19f, .9f, 19f, 9f)
                path.cubicTo(19f, 13.7f, 14.7f, 18.2f, 12f, 21.5f)
                path.close(); canvas.drawPath(path, paint)
                canvas.drawCircle(12f, 9f, 2.5f, paint)
            }
            Kind.FAVORITE -> {
                paint.style = Paint.Style.FILL
                for (i in 0 until 10) {
                    val angle = -Math.PI / 2 + i * Math.PI / 5
                    val radius = if (i % 2 == 0) 9.4f else 4.5f
                    val x = 12f + cos(angle).toFloat() * radius
                    val y = 12f + sin(angle).toFloat() * radius
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close(); canvas.drawPath(path, paint)
            }
            Kind.CONTACT -> {
                rect.set(2.4f, 3.8f, 21.6f, 20.2f)
                canvas.drawRoundRect(rect, 2.8f, 2.8f, paint)
                canvas.drawCircle(8.4f, 9.6f, 2.1f, paint)
                path.moveTo(4.8f, 16.7f); path.cubicTo(4.8f, 12.4f, 12f, 12.4f, 12f, 16.7f)
                canvas.drawPath(path, paint)
                canvas.drawLine(15f, 9f, 18.5f, 9f, paint)
                canvas.drawLine(15f, 13f, 18.5f, 13f, paint)
            }
            Kind.FILE -> {
                path.moveTo(5f, 2.5f); path.lineTo(14f, 2.5f); path.lineTo(20f, 8.5f)
                path.lineTo(20f, 21.5f); path.lineTo(5f, 21.5f); path.close()
                path.moveTo(14f, 2.5f); path.lineTo(14f, 8.5f); path.lineTo(20f, 8.5f)
                canvas.drawPath(path, paint)
                canvas.drawLine(8.3f, 12.5f, 16.5f, 12.5f, paint)
                canvas.drawLine(8.3f, 16.6f, 14.1f, 16.6f, paint)
            }
            Kind.MUSIC -> {
                path.moveTo(9.5f, 17.3f); path.lineTo(9.5f, 5.4f); path.lineTo(20f, 3.3f); path.lineTo(20f, 15.2f)
                path.moveTo(9.5f, 8.7f); path.lineTo(20f, 6.6f)
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.FILL
                canvas.drawOval(3.5f, 15.1f, 10.4f, 20.5f, paint)
                canvas.drawOval(14f, 13f, 20.9f, 18.4f, paint)
            }
            Kind.UP, Kind.DOWN -> {
                val tip = if (kind == Kind.UP) 5.5f else 18.5f
                val tail = if (kind == Kind.UP) 18.5f else 5.5f
                val wing = if (kind == Kind.UP) 11.5f else 12.5f
                canvas.drawLine(12f, tail, 12f, tip, paint)
                path.moveTo(6.2f, wing); path.lineTo(12f, tip); path.lineTo(17.8f, wing)
                canvas.drawPath(path, paint)
            }
            Kind.REMOVE -> {
                canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, paint)
                canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, paint)
            }
            Kind.ADD -> {
                canvas.drawLine(12f, 5f, 12f, 19f, paint)
                canvas.drawLine(5f, 12f, 19f, 12f, paint)
            }
            Kind.CHECK -> {
                path.moveTo(4.5f, 12f); path.lineTo(9.5f, 17f); path.lineTo(19.5f, 6.5f)
                canvas.drawPath(path, paint)
            }
        }
        canvas.restoreToCount(saved)
    }

    companion object {
        fun forSemantic(id: Int): Kind = when (id) {
            0 -> Kind.ALBUM
            1 -> Kind.CAMERA
            2 -> Kind.VIDEO
            3 -> Kind.GROUP_VOICE
            4 -> Kind.VOICE
            6 -> Kind.LOCATION
            12 -> Kind.FAVORITE
            16 -> Kind.CONTACT
            20 -> Kind.FILE
            22 -> Kind.MUSIC
            else -> error("Unsupported quick-action artwork")
        }

        fun badgeColor(id: Int): Int = when (id) {
            0 -> 0xFF3C83F6.toInt()
            1 -> 0xFF9465DB.toInt()
            2 -> 0xFF20A56C.toInt()
            3, 4 -> 0xFF139D96.toInt()
            6 -> 0xFFEF9435.toInt()
            12 -> 0xFFDCAE29.toInt()
            16 -> 0xFF428ACD.toInt()
            20 -> 0xFF7D6ADD.toInt()
            22 -> 0xFFE46795.toInt()
            else -> error("Unsupported quick-action badge")
        }
    }
}
