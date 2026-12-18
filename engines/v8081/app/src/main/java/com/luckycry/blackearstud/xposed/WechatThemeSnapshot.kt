package com.luckycry.blackearstud.xposed

import android.graphics.Bitmap

/** Immutable, predecoded presentation assets. Hook callbacks must never perform file IO. */
internal data class WechatThemeSnapshot(
    val revision: Long,
    val name: String,
    val backgrounds: Map<String, Bitmap>,
    val leftBubble: Bitmap?,
    val rightBubble: Bitmap?,
    val leftTextColor: Int?,
    val rightTextColor: Int?,
    val leftBubbleChunk: ByteArray? = null,
    val rightBubbleChunk: ByteArray? = null
)
