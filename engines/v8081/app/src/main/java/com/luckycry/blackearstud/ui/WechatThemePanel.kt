package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.luckycry.blackearstud.xposed.WechatThemeManager
import java.lang.ref.WeakReference

/** User preview never applies assets until the explicit confirmation button is pressed. */
internal object WechatThemePanel {
    fun preview(activity: Activity, manager: WechatThemeManager, preview: WechatThemeManager.Preview,
                ink: Int, secondary: Int, accent: Int, surface: Int, onApplied: (Boolean) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) { manager.discard(preview); return }
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18),dp(12),dp(18),dp(12)); setBackgroundColor(surface) }
        fun text(value: String, color: Int = ink) { root.addView(TextView(activity).apply { text = value; textSize = 15f; setTextColor(color); setPadding(0,dp(6),0,dp(6)) }) }
        text("可用素材：${preview.effects.joinToString("、")}")
        for ((id, label) in listOf("main" to "聊天主页", "contacts" to "通讯录", "discover" to "发现", "me" to "我")) {
            val bitmap = preview.snapshot.backgrounds[id] ?: continue
            text(label)
            root.addView(ImageView(activity).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "$label 背景素材预览" },
                LinearLayout.LayoutParams(-1, dp(200)))
        }
        if (preview.snapshot.leftBubble != null || preview.snapshot.rightBubble != null) {
            text("聊天气泡素材（实际使用九宫格拉伸）")
            val row = LinearLayout(activity)
            for (bitmap in listOf(preview.snapshot.leftBubble, preview.snapshot.rightBubble)) if (bitmap != null)
                row.addView(ImageView(activity).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(0,dp(90),1f))
            root.addView(row)
        }
        text("这是素材预览，不是微信实际效果截图。仅适配普通文字，不更改红包、支付卡片、二维码。", secondary)
        text("未完整适配：\n${preview.unsupported.joinToString("\n")}", secondary)
        val dialog = AlertDialog.Builder(activity).setTitle(preview.snapshot.name).setView(ScrollView(activity).apply { addView(root) })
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
