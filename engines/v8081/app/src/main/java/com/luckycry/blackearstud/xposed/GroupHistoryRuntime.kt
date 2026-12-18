package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.atomic.AtomicBoolean

/** 8.0.80 member profile -> WeChat's own local member-history page. */
internal class GroupHistoryRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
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
                    if (activity != null && enabled() && member(activity) != null) {
                        try {
                            val screen = getScreen.invoke(activity)
                            if (screen != null && adapter.isInstance(screen) && find.invoke(screen, KEY) == null) {
                                val row = construct.newInstance(activity)
                                setKey.invoke(row, KEY)
                                title.invoke(row, "历史发言记录")
                                add.invoke(screen, row, (count.invoke(screen) as Int).coerceAtLeast(0))
                                RuntimeDiagnostics.hit("history.entry")
                            }
                        } catch (error: Exception) { failed(error) }
                    }
                    result
                }
            }
            handles += api.hook(click).setId("blackearstud.group.history.open").intercept { chain ->
                val row = chain.args.getOrNull(1)
                val activity = chain.thisObject as? Activity
                if (!enabled() || activity == null || row == null || !preference.isInstance(row) || key.get(row) != KEY) {
                    return@intercept chain.proceed()
                }
                val member = member(activity) ?: return@intercept chain.proceed()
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
    companion object { private const val KEY = "blackearstud.profile.member_history.v1" }
}
