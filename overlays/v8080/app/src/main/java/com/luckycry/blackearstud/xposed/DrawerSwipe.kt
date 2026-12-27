package com.luckycry.blackearstud.xposed

import kotlin.math.abs
import kotlin.math.roundToInt

/** One pointer, one owner. Reject the remainder of a vertical or opposite-direction swipe. */
internal class DrawerSwipe {
    enum class Result { PASS, TAKE, DRAG }
    private var x0 = 0f
    private var y0 = 0f
    private var lastX = 0f
    private var lastTime = 0L
    private var speed = 0f
    private var ready = false
    private var initial = 0f
    private var width = 1f
    private var slop = 0f
    var dragging = false
        private set
    var fraction = 0f
        private set

    fun start(x: Float, y: Float, time: Long, panelWidth: Int, density: Float, from: Float) {
        x0 = x; y0 = y; lastX = x; lastTime = time; speed = 0f
        ready = true; dragging = false; initial = from; fraction = from
        width = panelWidth.coerceAtLeast(1).toFloat(); slop = 8f * density
    }
    fun stop() { ready = false; dragging = false }
    fun move(x: Float, y: Float, time: Long): Result {
        if (!ready) return Result.PASS
        val dx = x - x0; val dy = y - y0
        val first = !dragging
        if (first) {
            if (maxOf(abs(dx), abs(dy)) < slop) return Result.PASS
            if (abs(dx) < abs(dy) * 1.15f || (initial == 0f && dx <= 0f) || (initial == 1f && dx >= 0f)) {
                stop(); return Result.PASS
            }
            dragging = true
        }
        val delta = (time - lastTime).coerceAtLeast(1)
        val currentSpeed = (x - lastX) / delta
        speed = if (first || delta > 80) currentSpeed else currentSpeed * .65f + speed * .35f
        lastX = x; lastTime = time
        fraction = (initial + dx / width).coerceIn(0f, 1f)
        return if (first) Result.TAKE else Result.DRAG
    }
    fun shouldOpen(time: Long, cancelled: Boolean): Boolean {
        stop()
        if (cancelled) return initial >= .5f
        val projected = if (time - lastTime < 100) speed * 160f / width else 0f
        return fraction + projected >= .38f
    }
    companion object { fun width(screen: Int) = (.84f * screen).roundToInt().coerceAtLeast(1) }
}
