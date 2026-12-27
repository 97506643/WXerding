package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.atomic.AtomicBoolean

/** 8.0.80 member profile -> WeChat's own local member-history page. */
internal class GroupHistoryRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val inviteDetails: (String, String) -> String? = { _, _ -> null },
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val warned = AtomicBoolean(false)
    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val profile = loader.loadClass("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
        val preference = loader.loadClass("com.tencent.mm.ui.base.preference.Preference")
        val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0")
        val screenType = loader.loadClass("com.tencent.mm.ui.base.preference.q")
        val historyPage = loader.loadClass("com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI")
        check(Activity::class.java.isAssignableFrom(historyPage))
        val getScreen = profile.getMethod("getPreferenceScreen")
        check(getScreen.returnType == screenType)
        val find = adapter.getDeclaredMethod("h", String::class.java)
        val add = adapter.getDeclaredMethod("d", preference, Int::class.javaPrimitiveType)
        val count = adapter.getDeclaredMethod("getCount")
        val key = preference.getDeclaredField("q").apply { isAccessible = true }
        val setKey = preference.getDeclaredMethod("E", String::class.java)
        val title = preference.getDeclaredMethod("P", CharSequence::class.java)
        val construct = preference.getConstructor(Context::class.java)
        val click = profile.getDeclaredMethod("onPreferenceTreeClick", screenType, preference)
        check(click.returnType == Boolean::class.javaPrimitiveType)
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            for (name in listOf("initView", "onResume")) {
                val target = profile.getDeclaredMethod(name)
                handles += api.hook(target).setId("blackearstud.group.history.$name").intercept { chain ->
                    val result = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    val currentMember = activity?.let(::member)
                    if (activity != null && currentMember != null && (enabled() || inviteEnabled())) {
                        try {
                            val screen = getScreen.invoke(activity)
                            if (screen != null && adapter.isInstance(screen)) {
                                fun addRow(rowKey: String, rowTitle: String): Boolean {
                                    if (find.invoke(screen, rowKey) != null) return false
                                    val row = construct.newInstance(activity)
                                    setKey.invoke(row, rowKey)
                                    title.invoke(row, rowTitle)
                                    add.invoke(screen, row, (count.invoke(screen) as Int).coerceAtLeast(0))
                                    return true
                                }
                                if (enabled() && addRow(KEY, "历史发言记录")) RuntimeDiagnostics.hit("history.entry")
                                if (inviteEnabled() && addRow(INVITE_KEY, "邀请详情")) RuntimeDiagnostics.hit("invite_details.profile.entry")
                            }
                        } catch (error: Exception) { failed(error) }
                    }
                    result
                }
            }
            handles += api.hook(click).setId("blackearstud.group.history.open").intercept { chain ->
                val row = chain.args.getOrNull(1)
                val activity = chain.thisObject as? Activity
                if (activity == null || row == null || !preference.isInstance(row)) {
                    return@intercept chain.proceed()
                }
                val selectedKey = key.get(row)
                val member = member(activity) ?: return@intercept chain.proceed()
                if (selectedKey == INVITE_KEY) {
                    if (!inviteEnabled()) return@intercept chain.proceed()
                    try {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            val message = inviteDetails(member.first, member.second)
                                ?: "邀请详情仍在初始化，请稍后重试。"
                            showInviteDetails(activity, message)
                            RuntimeDiagnostics.hit("invite_details.profile.opened")
                        }
                    } catch (error: Exception) { failed(error) }
                    return@intercept true
                }
                if (!enabled() || selectedKey != KEY) return@intercept chain.proceed()
                try {
                    activity.startActivity(Intent(activity, historyPage)
                        .putExtra("RoomInfo_Id", member.first).putExtra("room_member", member.second)
                        .putExtra("title", "历史发言记录"))
                    RuntimeDiagnostics.hit("history.opened")
                } catch (error: Exception) { failed(error) }
                true
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
        report("history.installed.profile_and_native_record_page", null)
    }

    private fun enabled() = runCatching { prefs?.getBoolean(FeatureOptions.KEY_GROUP_HISTORY, false) == true }.getOrDefault(false)
    private fun inviteEnabled() = runCatching { prefs?.getBoolean(FeatureOptions.KEY_INVITE_DETAILS, false) == true }.getOrDefault(false)
    private fun showInviteDetails(activity: Activity, message: String) {
        fun dp(value: Int) = (activity.resources.displayMetrics.density * value + .5f).toInt()
        fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(radius).toFloat()
        }
        val ink = Color.rgb(32, 32, 36)
        val secondary = Color.rgb(117, 117, 125)
        val accent = Color.rgb(52, 128, 255)
        val panel = Color.rgb(246, 247, 250)
        val normal = Typeface.create("sans-serif", Typeface.NORMAL)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(6))
            background = rounded(Color.WHITE, 24)
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = TextView(activity).apply {
            text = "邀请"
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = medium
            setTextColor(Color.WHITE)
            background = rounded(accent, 10)
        }
        header.addView(badge, LinearLayout.LayoutParams(dp(46), dp(30)).apply { marginEnd = dp(12) })
        val headings = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        headings.addView(TextView(activity).apply {
            text = "邀请详情"
            textSize = 20f
            typeface = medium
            setTextColor(ink)
            includeFontPadding = false
        }, LinearLayout.LayoutParams(-1, -2))
        headings.addView(TextView(activity).apply {
            text = "本机观察记录 · 仅供参考"
            textSize = 12f
            typeface = normal
            setTextColor(secondary)
            setPadding(0, dp(4), 0, 0)
            includeFontPadding = false
        }, LinearLayout.LayoutParams(-1, -2))
        header.addView(headings, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        val body = TextView(activity).apply {
            text = message
            textSize = 15f
            typeface = normal
            setTextColor(ink)
            includeFontPadding = false
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(panel, 16)
        }
        val scroll = ScrollView(activity).apply {
            setFillViewport(true)
            setClipToPadding(false)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setPadding(0, dp(16), 0, dp(4))
            addView(body, ViewGroup.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(if (message.length > 180) 270 else 158)))
        root.addView(TextView(activity).apply {
            text = "仅展示本机开启功能后识别并保留的记录，不代表完整历史。"
            textSize = 12f
            typeface = normal
            setTextColor(secondary)
            setPadding(0, dp(6), 0, dp(8))
            includeFontPadding = false
        }, LinearLayout.LayoutParams(-1, -2))
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setView(root).setPositiveButton("知道了", null).create()
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(rounded(Color.WHITE, 24))
            setDimAmount(.52f)
            setLayout((activity.resources.displayMetrics.widthPixels * .88f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            textSize = 15f
            typeface = medium
            setTextColor(accent)
        }
    }
    private fun member(activity: Activity): Pair<String, String>? {
        val intent = activity.intent ?: return null
        val room = intent.getStringExtra("Contact_ChatRoomId") ?: return null
        val user = intent.getStringExtra("Contact_User") ?: return null
        if (room.length !in 1..512 || user.length !in 1..512 || user.isBlank() || user == room ||
            !(room.endsWith("@chatroom") || room.endsWith("@im.chatroom")) ||
            user.endsWith("@chatroom") || user.endsWith("@im.chatroom")) return null
        return room to user
    }
    private fun failed(error: Exception) {
        if (warned.compareAndSet(false, true)) report("history.profile_failed", IllegalStateException(error.javaClass.name))
    }
    companion object {
        private const val KEY = "blackearstud.profile.member_history.v1"
        private const val INVITE_KEY = "blackearstud.profile.invite_details.v1"
    }
}
