package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/** Official 8.0.80/3220 ABI only. No contact lookup, nickname fallback or global talker. */
internal class ProfileIdRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = HashSet<String>()
    private val warned = ConcurrentHashMap.newKeySet<String>()

    @Synchronized
    fun install(loader: ClassLoader) {
        // Independent stages: a missing/changed room page cannot remove the contact hooks.
        for (kind in Kind.entries) {
            if (kind.stage in installed) continue
            val handles = ArrayList<XposedInterface.HookHandle>()
            try {
                val page = loader.loadClass(kind.page)
                check(Activity::class.java.isAssignableFrom(page))
                val preference = loader.loadClass("com.tencent.mm.ui.base.preference.Preference")
                val adapter = loader.loadClass("com.tencent.mm.ui.base.preference.g0")
                val screenType = loader.loadClass("com.tencent.mm.ui.base.preference.q")
                check(screenType.isAssignableFrom(adapter))
                val getScreen = page.getMethod("getPreferenceScreen").also {
                    check(it.returnType == screenType && !Modifier.isStatic(it.modifiers))
                }
                val find = adapter.getDeclaredMethod("h", String::class.java).also {
                    check(it.returnType == preference && !Modifier.isStatic(it.modifiers))
                }
                val add = adapter.getDeclaredMethod("d", preference, Int::class.javaPrimitiveType).voidInstance()
                val refresh = adapter.getDeclaredMethod("notifyDataSetChanged").voidInstance()
                val count = adapter.getDeclaredMethod("getCount").also {
                    check(it.returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers))
                }
                val key = preference.getDeclaredField("q").apply {
                    check(type == String::class.java && !Modifier.isStatic(modifiers)); isAccessible = true
                }
                val setKey = preference.getDeclaredMethod("H", String::class.java).voidInstance()
                val title = preference.getDeclaredMethod("R", CharSequence::class.java).voidInstance()
                // APK classes9.dex: N writes m; p() returns m; x(View) binds p() to android.R.id.summary.
                // R/N call u(), but base Preference.u() is a no-op; existing rows need adapter refresh.
                val summary = preference.getDeclaredMethod("N", CharSequence::class.java).voidInstance()
                val construct = preference.getConstructor(Context::class.java)
                val click = page.getDeclaredMethod("onPreferenceTreeClick", screenType, preference).also {
                    check(it.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers))
                }
                for (name in listOf("initView", "onResume")) {
                    val target = page.getDeclaredMethod(name).voidInstance()
                    handles += api.hook(target).setId("blackearstud.profile.id.${kind.stage}.$name").intercept { chain ->
                        // Deliberately outside our catch: native exceptions propagate, without a second call.
                        val result = chain.proceed()
                        try {
                            val activity = chain.thisObject as? Activity
                            if (activity != null && activity.javaClass == page && enabled()) {
                                val value = resolve(activity, kind)
                                val screen = getScreen.invoke(activity)
                                if (value != null && screen != null && adapter.isInstance(screen)) {
                                    val existing = find.invoke(screen, KEY)
                                    val row = existing ?: construct.newInstance(activity).also { setKey.invoke(it, KEY) }
                                    title.invoke(row, kind.label)
                                    summary.invoke(row, value)
                                    if (existing == null) add.invoke(screen, row, (count.invoke(screen) as Int).coerceAtLeast(0))
                                    else refresh.invoke(screen)
                                }
                            }
                        } catch (error: Throwable) { failed("${kind.stage}.bind", error) }
                        result
                    }
                }
                handles += api.hook(click).setId("blackearstud.profile.id.${kind.stage}.copy").intercept { chain ->
                    val activity = chain.thisObject as? Activity
                    val row = chain.args.getOrNull(1)
                    val value = try {
                        if (!enabled() || activity == null || activity.javaClass != page || row == null ||
                            !preference.isInstance(row) || key.get(row) != KEY) null
                        else {
                            val screen = getScreen.invoke(activity)
                            if (screen == null || !adapter.isInstance(screen) || chain.args.getOrNull(0) !== screen ||
                                find.invoke(screen, KEY) !== row) null else resolve(activity, kind)
                        }
                    } catch (error: Throwable) { failed("${kind.stage}.click", error); null }
                    if (value == null || activity == null) return@intercept chain.proceed()
                    // The sole clipboard write is reachable only from an explicit click on our own native row.
                    try {
                        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText(kind.label, value))
                            Toast.makeText(activity, "已复制 ID", Toast.LENGTH_SHORT).show()
                        }
                    } catch (error: Throwable) { failed("${kind.stage}.copy", error) }
                    true
                }
                installed += kind.stage
                safeReport("profile_id.${kind.stage}.installed", null)
            } catch (error: Throwable) {
                handles.asReversed().forEach { handle ->
                    try { handle.unhook() } catch (cleanup: Throwable) { failed("${kind.stage}.rollback", cleanup) }
                }
                failed("${kind.stage}.install", error)
            }
        }
    }

    private fun enabled() = runCatching { prefs?.getBoolean(FeatureOptions.KEY_PROFILE_ID, false) == true }.getOrDefault(false)

    private fun resolve(activity: Activity, kind: Kind): String? {
        val value = activity.intent?.getStringExtra(kind.extra) ?: return null
        // Preserve the exact username, never trim/scan extras or turn a display name into an ID.
        if (value.length !in 1..512 || value.isBlank() || value.any {
                it.isISOControl() || !(it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@")
            }) return null
        val room = value.endsWith("@chatroom") || value.endsWith("@im.chatroom")
        return value.takeIf { if (kind == Kind.ROOM) room else !room }
    }

    private fun Method.voidInstance() = apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
    private fun failed(stage: String, error: Throwable) {
        if (!warned.add(stage)) return
        val cause = if (error is InvocationTargetException) error.targetException ?: error else error
        // Never forward host messages, causes, stack traces, IDs or intent URIs to the reporter.
        safeReport("profile_id.$stage.failed", IllegalStateException(cause.javaClass.name))
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }

    private enum class Kind(val stage: String, val page: String, val extra: String, val label: String) {
        CONTACT("contact", "com.tencent.mm.plugin.profile.ui.ContactInfoUI", "Contact_User", "微信 ID"),
        // APK classes11.dex onCreate reads RoomInfo_Id into C, supplied by biz.a.E0's ordinary-room branch.
        // BizChatroomInfoUI/key_biz_chat_id and other unverified enterprise pages are intentionally out of scope.
        ROOM("room", "com.tencent.mm.chatroom.ui.ChatroomInfoUI", "RoomInfo_Id", "群聊 ID")
    }
    companion object { private const val KEY = "blackearstud.profile.real_id.v1" }
}
