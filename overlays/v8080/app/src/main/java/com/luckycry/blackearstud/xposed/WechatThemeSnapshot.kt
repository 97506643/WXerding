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
    val rightBubbleChunk: ByteArray? = null,
    val resourcesLight: Map<String, Bitmap> = emptyMap(),
    val resourcesDark: Map<String, Bitmap> = emptyMap(),
    val backgroundsDark: Map<String, Bitmap> = emptyMap(),
    val leftBubbleDark: Bitmap? = null,
    val rightBubbleDark: Bitmap? = null,
    val leftBubbleChunkDark: ByteArray? = null,
    val rightBubbleChunkDark: ByteArray? = null,
    val leftTextColorDark: Int? = null,
    val rightTextColorDark: Int? = null,
    /** Parsed ThemeClub fields retained even where a stable native target is not yet verified. */
    val clubColors: Map<String, Int> = emptyMap(),
    /** Shelby reads these integers as dp before building NinePatch padding rects. */
    val bubbleHorizontalDp: Int? = null,
    val bubbleVerticalDp: Int? = null,
    /** Type-scoped non-text row NinePatch assets, loaded only by exact whitelisted names. */
    val chatAssets: Map<String, Bitmap> = emptyMap(),
    /** Static chat-surface artwork; no layout or interaction semantics are inferred. */
    val surfaceAssets: Map<String, Bitmap> = emptyMap()
)
