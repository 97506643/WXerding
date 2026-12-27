package com.luckycry.blackearstud.xposed

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Resolution-independent line art. Deliberately avoids font emoji and host resource identifiers. */
internal class DrawerSymbol(context: Context, var kind: String, color: Int) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.85f; this.color = color
    }
    override fun onDraw(c: Canvas) {
        val k = min(width, height) / 24f
        c.save(); c.translate((width - k*24)/2, (height - k*24)/2); c.scale(k,k)
        fun line(x: Int,y: Int,x2: Int,y2: Int) = c.drawLine(x.toFloat(),y.toFloat(),x2.toFloat(),y2.toFloat(),pen)
        fun ring(x: Int,y: Int,r: Float) = c.drawCircle(x.toFloat(),y.toFloat(),r,pen)
        fun box(x: Int,y: Int,x2: Int,y2: Int,r: Float=2f) = c.drawRoundRect(x.toFloat(),y.toFloat(),x2.toFloat(),y2.toFloat(),r,r,pen)
        fun path(block: Path.()->Unit) = c.drawPath(Path().apply(block),pen)
        fun rays() { repeat(8) { line(12,1,12,3); c.rotate(45f,12f,12f) } }
        fun cloud() = path {
            moveTo(6f,18f); cubicTo(0f,18f,0f,10f,5.7f,10f); cubicTo(7.5f,3f,16.5f,3f,18f,10f)
            cubicTo(23.5f,10f,24f,18f,18f,18f); close()
        }
        when(kind) {
            "gear", "wechat" -> {
                path {
                    for (i in 0 until 24) {
                        val a = Math.toRadians(15.0*i-7.5); val r = if (i%4 < 2) 10.5 else 8.1
                        val x = (12 + r*sin(a)).toFloat(); val y = (12 - r*cos(a)).toFloat()
                        if (i==0) moveTo(x,y) else lineTo(x,y)
                    }; close()
                }; ring(12,12,3.3f)
            }
            "next" -> { line(9,6,15,12); line(15,12,9,18) }
            "back" -> { line(15,6,9,12); line(9,12,15,18) }
            "up" -> { line(6,15,12,9); line(12,9,18,15) }
            "down" -> { line(6,9,12,15); line(12,15,18,9) }
            "pin" -> {
                path { moveTo(12f,22f); cubicTo(10f,20f,4f,15f,4f,10f); cubicTo(4f,0f,20f,0f,20f,10f); cubicTo(20f,15f,14f,20f,12f,22f); close() }; ring(12,10,2.5f)
            }
            "wallet", "pay" -> { box(2,4,22,20,2.6f); line(3,9,21,9); line(16,14,18,14) }
            "scan" -> {
                repeat(4) { line(2,7,2,2); line(2,2,7,2); c.rotate(90f,12f,12f) }
                box(6,6,10,10,0f); box(14,6,18,10,0f); box(6,14,10,18,0f); line(14,14,14,16); line(17,18,18,18); line(18,14,18,14)
            }
            "temp" -> {
                path { moveTo(9f,13f); lineTo(9f,5f); cubicTo(9f,1f,15f,1f,15f,5f); lineTo(15f,13f); cubicTo(22f,23f,2f,23f,9f,13f); close() }
                line(12,9,12,17); ring(12,17,1.2f)
            }
            "drop" -> {
                path { moveTo(12f,2f); cubicTo(-14f,28f,38f,28f,12f,2f); close() }; line(9,16,15,10); ring(9,10,.55f); ring(15,16,.55f)
            }
            "wind" -> path {
                moveTo(3f,8f); lineTo(11f,8f); cubicTo(16f,8f,13f,1f,10f,4f)
                moveTo(2f,12f); lineTo(19f,12f); cubicTo(23f,12f,22f,6f,18f,8f)
                moveTo(5f,16f); lineTo(14f,16f); cubicTo(19f,16f,16f,23f,12f,20f)
            }
            "sun" -> { ring(12,12,5.6f); rays() }
            "cloud" -> cloud()
            "partly" -> { c.save(); c.translate(9f,0f); c.scale(.6f,.6f); ring(12,12,5f); rays(); c.restore(); c.translate(0f,3f); cloud() }
            "rain", "snow", "storm" -> {
                c.translate(0f,-3f); cloud(); c.translate(0f,3f)
                if (kind=="storm") { line(13,15,10,19); line(10,19,14,19); line(14,19,12,22) }
                else for (x in 7..17 step 5) { line(x,18,x-1,21); if(kind=="snow") line(x-2,19,x+1,20) }
            }
            "friend" -> { ring(9,8,3.8f); path { moveTo(2f,20f); quadTo(2f,12f,9f,14f); quadTo(16f,14f,16f,20f); close() }; line(19,6,19,12); line(16,9,22,9) }
            "moments" -> { ring(12,12,9.7f); repeat(6) { line(12,2,16,12); c.rotate(60f,12f,12f) } }
            "channels" -> { box(2,5,16,19,3f); line(16,10,22,6); line(22,6,22,18); line(22,18,16,14) }
            "favorites" -> path {
                for (i in 0 until 10) {
                    val a = i * Math.PI/5; val r = if (i%2==0) 10 else 5
                    val x = (12+sin(a)*r).toFloat(); val y = (12-cos(a)*r).toFloat()
                    if(i==0) moveTo(x,y) else lineTo(x,y)
                }; close()
            }
            "read", "save" -> { line(3,12,9,18); line(9,18,21,6); if(kind=="read") line(3,6,9,6) }
            "plus" -> { line(4,12,20,12); line(12,4,12,20) }
            "close" -> { line(6,6,18,18); line(18,6,6,18) }
            "drag" -> for (y in 6..18 step 6) { ring(9,y,.8f); ring(15,y,.8f) }
            "image" -> { box(3,3,21,21); ring(15,8,1.5f); line(4,17,10,11); line(10,11,18,19) }
            "quote" -> { box(3,6,9,13); box(14,6,20,13); line(9,13,6,18); line(20,13,17,18) }
            else -> { ring(12,12,9f); ring(12,12,3f) }
        }
        c.restore()
    }
}
