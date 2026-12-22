package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Rect
import android.graphics.drawable.NinePatchDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.luckycry.blackearstud.xposed.WechatThemeManager
import java.lang.ref.WeakReference

/** Material-only preview; it does not claim to reproduce the host application's screen. */
internal object WechatThemePanel {
    fun preview(activity: Activity, manager: WechatThemeManager, preview: WechatThemeManager.Preview,
                ink: Int, secondary: Int, accent: Int, surface: Int, onApplied: (Boolean) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) { manager.discard(preview); return }
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setBackgroundColor(surface)
        }
        fun text(value: String, color: Int = ink) {
            root.addView(TextView(activity).apply {
                text = value
                textSize = 15f
                setTextColor(color)
                setPadding(0, dp(6), 0, dp(6))
            })
        }

        text("可用效果（本版本识别结果）")
        text(preview.effects.joinToString("、").ifBlank { "无" })
        var nightPreview = false
        val backgroundViews = linkedMapOf<String, ImageView>()
        val bubbleViews = ArrayList<Triple<TextView, Boolean, String>>()
        for ((id, label) in listOf("main" to "聊天主页", "contacts" to "通讯录", "discover" to "发现", "me" to "我")) {
            val bitmap = preview.snapshot.backgrounds[id] ?: continue
            text(label)
            val image = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "$label 背景素材预览"
            }
            backgroundViews[id] = image
            root.addView(image, LinearLayout.LayoutParams(-1, dp(200)))
        }

        val bubbles = listOf(
            Triple("接收示例", preview.snapshot.leftBubble, preview.snapshot.leftBubbleChunk),
            Triple("发送示例", preview.snapshot.rightBubble, preview.snapshot.rightBubbleChunk)
        ).filter { it.second != null && it.third != null }
        if (bubbles.isNotEmpty()) {
            text("聊天气泡九宫格拉伸素材预览")
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            for ((label, _, _) in bubbles) {
                val sample = TextView(activity).apply {
                    text = "$label\n普通文字消息"
                    gravity = Gravity.CENTER
                    textSize = 13f
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                }
                bubbleViews += Triple(sample, label == "发送示例", label)
                row.addView(sample, LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                    setMargins(dp(4), dp(2), dp(4), dp(2))
                })
            }
            root.addView(row)
        }

        val hasNightAssets = preview.snapshot.backgrounds.any { (id, day) ->
            preview.snapshot.backgroundsDark[id]?.let { it !== day } == true
        } || (preview.snapshot.leftBubble != null && preview.snapshot.leftBubbleDark != null &&
            preview.snapshot.leftBubble !== preview.snapshot.leftBubbleDark) ||
            (preview.snapshot.rightBubble != null && preview.snapshot.rightBubbleDark != null &&
                preview.snapshot.rightBubble !== preview.snapshot.rightBubbleDark)
        fun updateMode() {
            for ((id, image) in backgroundViews) {
                val day = preview.snapshot.backgrounds[id] ?: continue
                image.setImageBitmap(if (nightPreview) preview.snapshot.backgroundsDark[id] ?: day else day)
            }
            for ((sample, outgoing, label) in bubbleViews) {
                val dayBitmap = if (outgoing) preview.snapshot.rightBubble else preview.snapshot.leftBubble
                val nightBitmap = if (outgoing) preview.snapshot.rightBubbleDark else preview.snapshot.leftBubbleDark
                val dayChunk = if (outgoing) preview.snapshot.rightBubbleChunk else preview.snapshot.leftBubbleChunk
                val nightChunk = if (outgoing) preview.snapshot.rightBubbleChunkDark else preview.snapshot.leftBubbleChunkDark
                val bitmap = if (nightPreview) nightBitmap ?: dayBitmap else dayBitmap
                val chunk = if (nightPreview) nightChunk ?: dayChunk else dayChunk
                sample.background = if (bitmap != null && chunk != null)
                    NinePatchDrawable(activity.resources, bitmap, chunk, Rect(), label) else null
                val dayColor = if (outgoing) preview.snapshot.rightTextColor else preview.snapshot.leftTextColor
                val nightColor = if (outgoing) preview.snapshot.rightTextColorDark else preview.snapshot.leftTextColorDark
                sample.setTextColor(if (nightPreview) nightColor ?: dayColor ?: ink else dayColor ?: ink)
            }
        }
        if (hasNightAssets) {
            root.addView(Button(activity).apply {
                text = "切换到夜间素材预览"
                setTextColor(accent)
                setOnClickListener {
                    nightPreview = !nightPreview
                    text = if (nightPreview) "切换到日间素材预览" else "切换到夜间素材预览"
                    updateMode()
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        updateMode()

        text("以上仅为从主题包解析出的素材预览，不是微信宿主截图；气泡示例使用九宫格拉伸。实际显示可能受微信布局、遮挡和运行环境影响。", secondary)
        text("未完整适配（本版本识别结果）：\n${preview.unsupported.joinToString("\n").ifBlank { "无" }}", secondary)
        val dialog = AlertDialog.Builder(activity).setTitle(preview.snapshot.name)
            .setView(ScrollView(activity).apply { addView(root) })
            .setNegativeButton("取消", null).setPositiveButton("应用主题", null).create()
        var committed = false
        dialog.setOnDismissListener { if (!committed) manager.discard(preview) }
        dialog.show()
        val weakDialog = WeakReference(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            setTextColor(accent)
            setOnClickListener {
                isEnabled = false
                manager.apply(preview) { ok ->
                    val current = weakDialog.get()
                    if (ok) { committed = true; current?.dismiss() }
                    else current?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                    onApplied(ok)
                }
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent)
    }
}
