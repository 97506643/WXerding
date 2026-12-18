package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.SharedPreferences
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference

/** User-confirmed same-WeChat native profile navigation; never queries contact/network data. */
internal object OpenDetailsDialog {
    private const val KEY = "plus_open_details_enabled"
    private val accent = Color.parseColor("#3480FF")
    private var current = WeakReference<AlertDialog>(null)

    internal data class Target(val page: String, val extra: String, val id: String)
    internal fun target(input: String): Target? {
        // Surrounding ordinary spaces are optional. Control characters are never
        // silently trimmed into a valid ID; no URI/Intent or nickname fallback.
        if (input.any { it.isISOControl() }) return null
        val value = input.trim(' ')
        if (value.length !in 1..512 || value.any {
                !(it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@")
            }) return null
        val room = value.endsWith("@chatroom") || value.endsWith("@im.chatroom")
        if (room && value.substringBefore('@').isEmpty()) return null
        return if (room) Target("com.tencent.mm.chatroom.ui.ChatroomInfoUI", "RoomInfo_Id", value)
        else Target("com.tencent.mm.plugin.profile.ui.ContactInfoUI", "Contact_User", value)
    }

    fun show(activity: Activity, loader: ClassLoader, prefs: SharedPreferences?, report: (String, Throwable?) -> Unit) {
        fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
        if (!enabled() || activity.isFinishing || activity.isDestroyed) return
        current.get()?.takeIf { it.isShowing }?.let { return }
        val weak = WeakReference(activity)
        val app = activity.application
        var closed = false
        var launched = false
        var warned = false
        var callbacks: Application.ActivityLifecycleCallbacks? = null
        var dialog: AlertDialog? = null
        fun fail(stage: String, error: Throwable) {
            if (warned) return
            warned = true
            runCatching { report("plus.details.$stage.failed type=${error.javaClass.name}", null) }
        }
        fun cleanup() {
            if (closed) return
            closed = true
            callbacks?.let { runCatching { app.unregisterActivityLifecycleCallbacks(it) } }
            callbacks = null
            weak.clear()
            if (current.get() === dialog) current.clear()
        }
        try {
            fun dp(value: Int) = (activity.resources.displayMetrics.density * value + .5f).toInt()
            val input = EditText(activity).apply {
                hint = "输入好友 ID 或群 ID"
                setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                filters = arrayOf(InputFilter.LengthFilter(512))
                setTextColor(Color.parseColor("#202024")); setHintTextColor(Color.parseColor("#88888C"))
                textSize = 16f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = GradientDrawable().apply { setColor(Color.parseColor("#F5F5F7")); cornerRadius = dp(12).toFloat() }
            }
            val errorText = TextView(activity).apply {
                textSize = 13f; setTextColor(Color.parseColor("#D32F2F")); visibility = View.GONE
                setPadding(0, dp(8), 0, 0)
            }
            val content = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), dp(4))
                addView(input, LinearLayout.LayoutParams(-1, -2))
                addView(errorText, LinearLayout.LayoutParams(-1, -2))
            }
            val popup = AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("打开详情").setView(content)
                .setPositiveButton("确定", null).setNegativeButton("返回", null).create()
            dialog = popup
            popup.setOnDismissListener { cleanup() }
            callbacks = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStopped(owner: Activity) { if (weak.get() === owner) popup.dismiss() }
                override fun onActivityDestroyed(owner: Activity) { if (weak.get() === owner) popup.dismiss() }
                override fun onActivityCreated(owner: Activity, state: Bundle?) = Unit
                override fun onActivityStarted(owner: Activity) = Unit
                override fun onActivityResumed(owner: Activity) = Unit
                override fun onActivityPaused(owner: Activity) = Unit
                override fun onActivitySaveInstanceState(owner: Activity, state: Bundle) = Unit
            }.also { app.registerActivityLifecycleCallbacks(it) }
            current = WeakReference(popup)
            popup.show()
            popup.window?.setBackgroundDrawable(GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = dp(24).toFloat()
            })
            popup.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent)
            popup.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                setTextColor(accent)
                setOnClickListener {
                    val owner = weak.get()
                    if (closed || launched || !popup.isShowing || owner == null || owner.isFinishing || owner.isDestroyed || !enabled()) {
                        popup.dismiss(); return@setOnClickListener
                    }
                    val destination = target(input.text.toString())
                    if (destination == null) {
                        errorText.text = "请输入有效的好友 ID 或以 @chatroom 结尾的群 ID"
                        errorText.visibility = View.VISIBLE
                        return@setOnClickListener
                    }
                    try {
                        val page = loader.loadClass(destination.page)
                        check(Activity::class.java.isAssignableFrom(page) && page.name == destination.page)
                        // Each target/extra is fixed and verified against 8.0.80's
                        // real consumers. WeChat alone decides existence/access.
                        val intent = Intent(owner, page).putExtra(destination.extra, destination.id)
                        launched = true
                        owner.startActivity(intent)
                        popup.dismiss()
                    } catch (error: Exception) {
                        // No automatic retry or alternative channel after an
                        // uncertain start; close this confirmation attempt.
                        launched = true
                        fail("open", error)
                        popup.dismiss()
                    }
                }
            }
        } catch (error: Exception) {
            fail("dialog", error)
            runCatching { dialog?.dismiss() }
            cleanup()
        }
    }
}
