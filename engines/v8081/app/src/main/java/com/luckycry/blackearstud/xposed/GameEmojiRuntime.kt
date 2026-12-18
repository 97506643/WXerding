package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.luckycry.blackearstud.config.BlackEarStudSettings
import com.luckycry.blackearstud.core.GameEmojiRules
import com.luckycry.blackearstud.core.GameSequenceState
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** Only the already verified native game send method is intercepted. */
internal class GameEmojiRuntime(
    private val api: XposedInterface,
    private val app: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val sequenceState = GameSequenceState()
    private val dialogPending = AtomicBoolean(false)
    private val errorReported = AtomicBoolean(false)
    @Volatile private var resumedActivity = WeakReference<Activity>(null)
    @Volatile private var activityGeneration = 0L
    private var dialogOwner = WeakReference<Activity>(null)
    private var activeDialog: AlertDialog? = null
    private lateinit var sendMethod: Method

    fun install(loader: ClassLoader) {
        val owner = loader.loadClass("db2.h")
        sendMethod = owner.declaredMethods.singleOrNull { method ->
            val types = method.parameterTypes
            method.name == "a0" && method.returnType == Void.TYPE && types.size == 5 &&
                types[0] == String::class.java && types[1].name == "com.tencent.mm.storage.emotion.EmojiInfo" &&
                types[2].name == "com.tencent.mm.storage.i9" && types[3].name == "af5.d" && types[4] == Integer.TYPE
        }?.apply { isAccessible = true } ?: error("8.0.80 db2.h.Z 五参入口未匹配")

        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                activityGeneration++
                resumedActivity = WeakReference(activity)
            }
            override fun onActivityPaused(activity: Activity) {
                if (resumedActivity.get() === activity) { activityGeneration++; resumedActivity.clear() }
                // Dialog.context may be a ContextThemeWrapper; compare the saved owner.
                if (dialogOwner.get() === activity) activeDialog?.dismiss()
            }
            override fun onActivityDestroyed(activity: Activity) {
                if (resumedActivity.get() === activity) { activityGeneration++; resumedActivity.clear() }
                if (dialogOwner.get() === activity) activeDialog?.dismiss()
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })

        api.hook(sendMethod).setId("blackearstud.other.game").intercept { chain ->
            if (!enabled()) return@intercept chain.proceed()
            val args = chain.args.toTypedArray()
            val emoji = args.getOrNull(1) ?: return@intercept chain.proceed()
            val game = detect(emoji) ?: return@intercept chain.proceed()
            val mode = prefs?.getString(BlackEarStudSettings.KEY_GAME_MODE, BlackEarStudSettings.MODE_FIXED)
            if (mode == BlackEarStudSettings.MODE_MANUAL) {
                queueChoice(chain.thisObject, args, emoji, game)
                return@intercept null
            }
            if (mode == BlackEarStudSettings.MODE_SEQUENCE) {
                val sequence = if (game == GameEmojiRules.Game.DICE) {
                    prefs?.getString(BlackEarStudSettings.KEY_DICE_SEQUENCE, "123456") ?: "123456"
                } else {
                    prefs?.getString(BlackEarStudSettings.KEY_RPS_SEQUENCE, "123") ?: "123"
                }
                // Consume a preset only after a copied object was fully written and verified.
                // Never retain or invoke a Chain after this synchronous callback exits.
                val rewritten = try {
                    sequenceState.useNext(game, sequence,
                        prefs?.getLong(BlackEarStudSettings.KEY_SEQUENCE_REVISION, 0L) ?: 0L
                    ) { choice -> if (choice == 0) null else customize(emoji, game, choice) }
                } catch (error: Exception) {
                    failed(error)
                    return@intercept null
                }
                if (rewritten == null) return@intercept chain.proceed()
                args[1] = rewritten
                return@intercept chain.proceed(args)
            }
            if (mode != BlackEarStudSettings.MODE_FIXED) return@intercept chain.proceed()
            val choice = if (game == GameEmojiRules.Game.DICE) {
                prefs?.getInt(BlackEarStudSettings.KEY_DICE_RESULT, 1) ?: 1
            } else {
                prefs?.getInt(BlackEarStudSettings.KEY_RPS_RESULT, 1) ?: 1
            }
            try { args[1] = customize(emoji, game, choice) }
            catch (error: Exception) { failed(error); return@intercept null }
            chain.proceed(args)
        }
    }

    private fun queueChoice(receiver: Any?, args: Array<Any?>, emoji: Any, game: GameEmojiRules.Game) {
        // One outstanding dialog at a time. Extra clicks are cancelled, not sent randomly.
        if (!dialogPending.compareAndSet(false, true)) return
        val owner = resumedActivity.get()
        val generation = activityGeneration
        val scheduled = main.post {
            var shown = false
            try {
                if (!enabled()) return@post
                val activity = owner
                if (activity == null || activity.isFinishing || activity.isDestroyed ||
                    resumedActivity.get() !== activity || activityGeneration != generation) {
                    Toast.makeText(app, "未找到前台聊天页面，本次游戏表情已取消", Toast.LENGTH_SHORT).show()
                    return@post
                }
                val max = if (game == GameEmojiRules.Game.DICE) 6 else 3
                val choices = (1..max).map { GameEmojiRules.label(game, it) } + "微信随机"
                val accepted = AtomicBoolean(false)
                val dialog = AlertDialog.Builder(activity)
                    .setTitle(if (game == GameEmojiRules.Game.DICE) "选择骰子结果" else "选择猜拳结果")
                    .setItems(choices.toTypedArray()) { _, index ->
                        if (!accepted.compareAndSet(false, true)) return@setItems
                        if (!enabled() || activity.isFinishing || activity.isDestroyed ||
                            resumedActivity.get() !== activity || activityGeneration != generation) return@setItems
                        try {
                            val replayArgs = args.copyOf()
                            if (index < max) replayArgs[1] = customize(emoji, game, index + 1)
                            // Bypass only our hook and the other hooks intentionally: do not
                            // recurse into this interceptor or re-open the selection dialog.
                            api.getInvoker(sendMethod).setType(XposedInterface.Invoker.Type.ORIGIN)
                                .invoke(receiver, *replayArgs)
                        } catch (error: Exception) { failed(error) }
                    }
                    .setNegativeButton("取消", null)
                    .create()
                dialog.setOnDismissListener {
                    activeDialog = null
                    dialogOwner.clear()
                    dialogPending.set(false)
                }
                dialogOwner = WeakReference(activity)
                activeDialog = dialog
                dialog.show()
                shown = true
            } catch (error: Exception) { failed(error) }
            finally { if (!shown) { activeDialog = null; dialogOwner.clear(); dialogPending.set(false) } }
        }
        if (!scheduled) dialogPending.set(false)
    }

    private fun enabled(): Boolean = runCatching {
        prefs?.getBoolean(BlackEarStudSettings.KEY_GAME_EMOJI_ENABLED, false) == true
    }.getOrDefault(false)

    private fun failed(error: Throwable) {
        if (errorReported.compareAndSet(false, true)) report("游戏表情定制失败，本次取消（不发送随机替代）", error)
        main.post { Toast.makeText(app, "游戏表情改写失败，本次已取消，请查看模块日志", Toast.LENGTH_SHORT).show() }
    }

    private fun detect(emoji: Any): GameEmojiRules.Game? = runCatching {
        fun text(name: String) = field(emoji.javaClass, name).get(emoji) as? String ?: ""
        GameEmojiRules.detect(text("field_name"), text("field_md5"), text("field_content"))
    }.getOrNull()

    private fun customize(original: Any, game: GameEmojiRules.Game, choice: Int): Any {
        val values = GameEmojiRules.fields(GameEmojiRules.result(game, choice))
        val copy = original.javaClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        var owner: Class<*>? = original.javaClass
        while (owner != null && owner != Any::class.java) {
            for (member in owner.declaredFields) {
                if (Modifier.isStatic(member.modifiers) || member.isSynthetic) continue
                member.isAccessible = true
                member.set(copy, member.get(original))
            }
            owner = owner.superclass
        }
        for ((name, value) in values) {
            val member = field(copy.javaClass, name)
            member.set(copy, value)
            check(member.get(copy) == value) { "字段回读失败：$name" }
        }
        return copy
    }

    private fun field(type: Class<*>, name: String): Field {
        var owner: Class<*>? = type
        while (owner != null) {
            try { return owner.getDeclaredField(name).apply { isAccessible = true } }
            catch (_: NoSuchFieldException) { owner = owner.superclass }
        }
        error("缺少表情字段：$name")
    }
}
