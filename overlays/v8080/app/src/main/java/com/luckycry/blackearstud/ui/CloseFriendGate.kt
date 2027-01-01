package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.luckycry.blackearstud.xposed.CloseFriendRuntime
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optional local PIN for reveal shortcuts, separate from WeChat and device credentials. */
internal object CloseFriendGate {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var showing = false
    private val attempts = mutableMapOf<String, Pair<Int, Long>>()
    private fun prefs(a: Activity) = a.applicationContext.getSharedPreferences("blackearstud.close_friend.pin.v1", Context.MODE_PRIVATE)
    private fun current(a: Activity, tag: String) = !a.isFinishing && !a.isDestroyed &&
        tag.isNotEmpty() && CloseFriendRuntime.accountTag(a.classLoader) == tag
    fun enabled(a: Activity, tag: String): Boolean = prefs(a).contains(tag)
    fun verify(a: Activity, tag: String, ok: () -> Unit) {
        if (!current(a, tag) || showing) return
        if (!enabled(a, tag)) { ok(); return }
        prompt(a, tag, false, ok)
    }
    fun configure(a: Activity, tag: String, done: () -> Unit) {
        verify(a, tag) {
            if (!enabled(a, tag)) prompt(a, tag, true, done)
            else AlertDialog.Builder(a).setTitle("快捷显示 PIN").setItems(arrayOf("修改 PIN", "关闭 PIN")) { _, index ->
                if (!current(a, tag)) return@setItems
                if (index == 0) prompt(a, tag, true, done) else scope.launch {
                    val saved = withContext(Dispatchers.IO) { prefs(a).edit().remove(tag).commit() }
                    if (current(a, tag)) {
                        Toast.makeText(a, if (saved) "快捷显示 PIN 已关闭" else "保存失败，请重试", Toast.LENGTH_SHORT).show()
                        done()
                    }
                }
            }.show()
        }
    }
    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, 210000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    private fun prompt(a: Activity, tag: String, setup: Boolean, ok: () -> Unit) {
        if (showing || !current(a, tag)) return
        val padding = (22f * a.resources.displayMetrics.density).toInt()
        val wrap = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(padding, 0, padding, 0) }
        fun field(label: String) = EditText(a).apply {
            hint = label; isSingleLine = true; isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            filters = arrayOf(InputFilter.LengthFilter(12))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            wrap.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        val input = field(if (setup) "设置 6–12 位独立数字 PIN" else "输入密友快捷显示 PIN")
        val confirm = if (setup) field("再次输入") else null
        val modal = AlertDialog.Builder(a).setTitle(if (setup) "设置快捷显示 PIN" else "密友快捷显示")
            .setMessage("仅用于当前账号的快捷显示和临时查看聊天。请勿使用微信密码、设备密码或验证码。")
            .setView(wrap).setNegativeButton("取消", null).setPositiveButton(if (setup) "保存" else "确认", null).create()
        modal.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        modal.setOnDismissListener { showing = false; input.text.clear(); confirm?.text?.clear() }
        modal.show(); showing = true
        val button = modal.getButton(AlertDialog.BUTTON_POSITIVE)
        button.setOnClickListener {
            if (!current(a, tag)) { modal.dismiss(); return@setOnClickListener }
            val blocked = attempts[tag]?.second ?: 0L
            if (SystemClock.elapsedRealtime() < blocked) { input.error = "尝试次数过多，请稍后再试"; return@setOnClickListener }
            if (input.length() !in 6..12 || input.text.any { it !in '0'..'9' }) { input.error = "请输入 6–12 位数字"; return@setOnClickListener }
            if (confirm != null && !android.text.TextUtils.equals(input.text, confirm.text)) { confirm.error = "两次输入不一致"; return@setOnClickListener }
            val pin = CharArray(input.length()) { input.text[it] }
            input.text.clear(); confirm?.text?.clear(); button.isEnabled = false
            if (setup) { modal.setCancelable(false); modal.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false }
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    try {
                        if (setup) {
                            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                            val record = Base64.getEncoder().encodeToString(salt + derive(pin, salt))
                            CloseFriendRuntime.accountTag(a.classLoader) == tag && prefs(a).edit().putString(tag, record).commit()
                        } else {
                            val record = Base64.getDecoder().decode(prefs(a).getString(tag, "").orEmpty())
                            record.size == 48 && MessageDigest.isEqual(record.copyOfRange(16, 48), derive(pin, record.copyOfRange(0, 16)))
                        }
                    } catch (_: Exception) { false } finally { pin.fill('\u0000') }
                }
                if (!modal.isShowing || !current(a, tag)) { modal.dismiss(); return@launch }
                if (success) {
                    attempts.remove(tag); modal.dismiss(); showing = false
                    if (setup) Toast.makeText(a, "快捷显示 PIN 已保存", Toast.LENGTH_SHORT).show()
                    ok()
                } else {
                    if (!setup) {
                        val n = (attempts[tag]?.first ?: 0) + 1
                        attempts[tag] = if (n >= 5) (0 to SystemClock.elapsedRealtime() + 30000L) else (n to 0L)
                    }
                    input.error = if (setup) "设置失败" else "验证未通过"
                    button.isEnabled = true; modal.setCancelable(true); modal.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                }
            }
        }
    }
}
