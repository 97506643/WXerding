package com.luckycry.blackearstud.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pure, finite, bounded motion. No views, time source, preferences or rendering. */
internal object LiquidLensMotion {
    data class Pose(val left: Float, val right: Float) {
        val width get() = right - left
        val center get() = left + (right - left) * .5f
    }
    data class Frame(val pose: Pose, val bend: Float)

    fun safe(pose: Pose, trackWidth: Float): Pose {
        require(trackWidth.isFinite() && trackWidth > 0f)
        require(pose.left.isFinite() && pose.right.isFinite() && pose.width.isFinite() && pose.right > pose.left)
        val width = pose.width.coerceIn(min(1f, trackWidth), trackWidth)
        val center = pose.center.coerceIn(width * .5f, trackWidth - width * .5f)
        return Pose(center - width * .5f, center + width * .5f)
    }

    fun sample(from: Pose, to: Pose, fraction: Float, trackWidth: Float): Frame {
        require(fraction.isFinite())
        val a = safe(from, trackWidth); val b = safe(to, trackWidth)
        val t = fraction.coerceIn(0f, 1f)
        if (t <= 0f) return Frame(a, 0f)
        if (t >= 1f) return Frame(b, 0f)
        // Smooth travel plus a bounded forward/back liquid wave. Both endpoints are exact;
        // the selected capsule keeps moving through the whole transition instead of teleporting.
        val base = t * t * (3f - 2f * t)
        val wave = .035f * sin(2.0 * PI * t).toFloat() * sin(PI * t).toFloat()
        val progress = (base + wave).coerceIn(0f, 1f)
        val travel = b.center - a.center
        val stretch = min(abs(travel) * .15f, max(a.width, b.width) * .16f) * sin(PI * t).toFloat()
        val width = (a.width + (b.width - a.width) * t + stretch).coerceAtMost(trackWidth)
        val center = (a.center + travel * progress).coerceIn(width * .5f, trackWidth - width * .5f)
        val bend = (travel / max(1f, b.width)).coerceIn(-1f, 1f) * sin(PI * t).toFloat()
        return Frame(Pose(center - width * .5f, center + width * .5f), bend)
    }
}
