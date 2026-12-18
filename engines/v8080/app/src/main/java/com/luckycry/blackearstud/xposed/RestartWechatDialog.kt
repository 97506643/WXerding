package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import java.lang.ref.WeakReference

/** Confirmation-only restart of this WeChat PID; no cross-user or force-stop APIs. */
internal object RestartWechatDialog {
    private const val PACKAGE = "com.tencent.mm"
    private const val REQUEST_CODE = 0x42455303
    private var current = WeakReference<AlertDialog>(null)
    private var pendingRestart = false // Main-thread callbacks; never replay a scheduled attempt.

    fun show(activity: Activity, report: (String, Throwable?) -> Unit) {
        if (pendingRestart || activity.isFinishing || activity.isDestroyed || activity.packageName != PACKAGE) return
        current.get()?.takeIf { it.isShowing }?.let { return }
        val weak = WeakReference(activity)
        val app = activity.application
        var closed = false
        var confirmed = false
        var warned = false
        var lifecycle: Application.ActivityLifecycleCallbacks? = null
        var dialog: AlertDialog? = null
        fun fail(stage: String, error: Throwable) {
            if (warned) return
            warned = true
            runCatching { report("plus.restart.$stage.failed type=${error.javaClass.name}", null) }
        }
        fun cleanup() {
            if (closed) return
            closed = true
            lifecycle?.let { runCatching { app.unregisterActivityLifecycleCallbacks(it) } }
            lifecycle = null
            weak.clear()
            if (current.get() === dialog) current.clear()
        }
        try {
            val popup = AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("重启微信")
                .setMessage("可能丢失未发送内容。仅重启当前微信实例，系统可能阻止自动拉起。普通闹钟也可能被省电策略延迟；若未重开，请手动打开微信。")
                .setPositiveButton("确认重启", null).setNegativeButton("取消", null).create()
            dialog = popup
            popup.setOnDismissListener { cleanup() }
            lifecycle = object : Application.ActivityLifecycleCallbacks {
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
            val radius = activity.resources.displayMetrics.density * 24
            popup.window?.setBackgroundDrawable(GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = radius })
            val accent = Color.parseColor("#3480FF")
            popup.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent)
            popup.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                setTextColor(accent)
                setOnClickListener {
                    val owner = weak.get()
                    val decor = popup.window?.decorView
                    if (closed || confirmed || pendingRestart || !popup.isShowing || owner == null ||
                        owner.isFinishing || owner.isDestroyed || decor?.isAttachedToWindow != true ||
                        !decor.hasWindowFocus()) {
                        popup.dismiss(); return@setOnClickListener
                    }
                    // One explicit confirmation permits one scheduling attempt only.
                    confirmed = true
                    var scheduled = false
                    try {
                        val context = owner.applicationContext
                        check(owner.packageName == PACKAGE && context.packageName == PACKAGE)
                        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE)
                            ?: error("No host launcher")
                        val component = launch.component ?: error("Host launch must be explicit")
                        check(component.packageName == PACKAGE &&
                            (launch.`package` == null || launch.`package` == PACKAGE))
                        // Strip any selector, extras, data, grants or caller flags from
                        // the PM result. Only its checked same-package component is used.
                        val cleanLaunch = Intent().setComponent(component)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                            ?: error("No host alarm service")
                        val operation = PendingIntent.getActivity(context, REQUEST_CODE, cleanLaunch,
                            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        val pid = Process.myPid()
                        check(pid > 0)
                        // Set before the binder call: an uncertain/throwing result must
                        // never be replayed by a later tap. No exact-alarm permission.
                        pendingRestart = true
                        alarm.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 1_200L, operation)
                        scheduled = true
                        popup.dismiss()
                        Process.killProcess(pid)
                    } catch (error: Exception) {
                        // Alarm failure/unknown result never kills the process; a
                        // successful schedule cannot guarantee a later OEM launch.
                        fail(if (scheduled) "kill" else "schedule", error)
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
