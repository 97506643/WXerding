package com.luckycry.blackearstud.xposed

import android.content.SharedPreferences
import android.view.MenuItem
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Optional chat-list long-press behavior: when enabled, the native "删除该聊天"
 * menu action is routed through WeChat's own "不显示该聊天" action so the session
 * leaves the conversation list while its message history is preserved.
 *
 * Both supported hosts (8.0.80/3220 and 8.0.81/3240) expose the same
 * com.tencent.mm.ui.conversation.v3#onMMMenuItemSelected(MenuItem, int) menu
 * dispatcher and the same item ids (delete=4, hide=11).
 */
internal class ConversationDeleteRuntime(
    private val api: XposedInterface,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        try {
            val owner = loader.loadClass("com.tencent.mm.ui.conversation.v3")
            val target = owner.getDeclaredMethod(
                "onMMMenuItemSelected",
                MenuItem::class.java,
                Int::class.javaPrimitiveType
            )
            check(target.returnType == Void.TYPE &&
                !Modifier.isStatic(target.modifiers) &&
                !Modifier.isAbstract(target.modifiers)) { "unexpected conversation menu signature" }
            target.isAccessible = true
            api.hook(target).setId("blackearstud.conversation.delete_session_keep_history").intercept { chain ->
                val item = chain.args.getOrNull(0) as? MenuItem
                val enabled = runCatching {
                    prefs?.getBoolean(KEY, false) == true
                }.getOrDefault(false)
                if (!enabled || item == null || item.itemId != DELETE_ITEM_ID) {
                    chain.proceed()
                } else {
                    val hide = Proxy.newProxyInstance(
                        owner.classLoader,
                        arrayOf<Class<*>>(MenuItem::class.java)
                    ) { _, method, args ->
                        when {
                            method.name == "getItemId" && method.parameterCount == 0 -> HIDE_ITEM_ID
                            method.name == "toString" && method.parameterCount == 0 -> "BlackEarStudConversationDeleteOnly"
                            method.name == "hashCode" && method.parameterCount == 0 -> System.identityHashCode(item)
                            method.name == "equals" && method.parameterCount == 1 -> item === args?.getOrNull(0)
                            else -> try {
                                method.invoke(item, *(args ?: emptyArray<Any?>()))
                            } catch (error: Throwable) {
                                val cause = (error as? InvocationTargetException)?.targetException ?: error
                                fallback(method.returnType, cause)
                            }
                        }
                    }
                    chain.proceed(arrayOf<Any?>(hide, chain.args.getOrNull(1)))
                }
            }
            report("conversation.delete_session_keep_history.installed", null)
        } catch (error: Throwable) {
            installed.set(false)
            throw error
        }
    }

    private fun fallback(type: Class<*>, error: Throwable): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        CharSequence::class.java -> ""
        else -> throw IllegalStateException("conversation menu item method failed", error)
    }

    companion object {
        private const val KEY = "delete_conversation_keep_history_enabled"
        private const val DELETE_ITEM_ID = 4
        private const val HIDE_ITEM_ID = 11
    }
}
