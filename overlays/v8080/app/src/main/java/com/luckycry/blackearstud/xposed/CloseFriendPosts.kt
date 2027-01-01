package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.Toast
import com.luckycry.blackearstud.ui.CloseFriendGate
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.security.MessageDigest
import java.util.WeakHashMap

/** Observe WeChat's own detail lookup. Never call fixId ourselves: it can finish the page. */
internal class CloseFriendPosts(
    private val api: XposedInterface,
    private val host: Application,
    private val policy: CloseFriendPolicy
) {
    private data class Post(val tag: String, val id: Long, val pageId: String)

    // Main thread only. A null value disables our listener after a failed or stale lookup.
    private val targets = WeakHashMap<View, Post?>()
    private lateinit var header: Field
    private lateinit var pageId: Field

    fun install() {
        livePolicy = policy
        runCatching {
            val detail = host.classLoader.loadClass("com.tencent.mm.plugin.sns.ui.SnsCommentDetailUI")
            val info = host.classLoader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
            val lookup = detail.getDeclaredMethod("m8", java.lang.Boolean.TYPE)
            check(lookup.returnType == info && Activity::class.java.isAssignableFrom(detail))
            header = detail.getDeclaredField("f").apply { check(type == View::class.java); isAccessible = true }
            pageId = detail.getDeclaredField("G").apply { check(type == String::class.java); isAccessible = true }
            val base = info.superclass!!
            val id = base.getDeclaredField("field_snsId").apply { check(type == java.lang.Long.TYPE); isAccessible = true }
            val user = base.getDeclaredField("field_userName").apply { check(type == String::class.java); isAccessible = true }
            val isAd = info.getDeclaredMethod("isAd").apply { check(returnType == java.lang.Boolean.TYPE) }
            val key = info.getDeclaredMethod("getSnsId").apply { check(returnType == String::class.java) }
            api.hook(lookup).setId("blackearstud.close_friends.own_post").intercept { chain ->
                val result = chain.proceed()
                if (Looper.myLooper() === Looper.getMainLooper()) runCatching observe@{
                    if (!policy.options().snsOwn && targets.isEmpty()) return@observe
                    val a = chain.thisObject as? Activity ?: return@observe
                    if (a.javaClass != detail) return@observe
                    val view = header.get(a) as? View ?: return@observe
                    if (view in targets) targets[view] = null
                    if (!policy.options().snsOwn || result?.javaClass != info || !usable(a)) return@observe
                    val postId = id.getLong(result)
                    if (postId == 0L || isAd.invoke(result) != false) return@observe
                    val author = user.get(result) as? String ?: return@observe
                    val tag = policy.account() ?: return@observe
                    if (author.isBlank() || author.length > 128 || ownerTag(author) != tag) return@observe
                    val current = key.invoke(result) as? String ?: return@observe
                    if (current.isBlank() || pageId.get(a) != current) return@observe
                    bind(a, view, Post(tag, postId, current))
                }
                result
            }
        }
    }

    // Only the already-clickable header background, never text/media, comments or the list.
    private fun bind(a: Activity, view: View, post: Post) {
        if (view !in targets) {
            if (!view.isClickable || view.isLongClickable) return
            view.setOnLongClickListener { v ->
                runCatching {
                    val target = targets[v] ?: return@runCatching false
                    if (!a.hasWindowFocus() || !current(a, v, target)) return@runCatching false
                    request(a, v, target)
                    true
                }.getOrDefault(false)
            }
        }
        targets[view] = post
    }

    private fun current(a: Activity, v: View, post: Post) = usable(a) && v.isAttachedToWindow && v.isShown &&
        v.rootView === a.window.peekDecorView() && header.get(a) === v && targets[v] == post &&
        pageId.get(a) == post.pageId && policy.options().snsOwn && policy.hiding() && policy.account() == post.tag

    private fun request(a: Activity, v: View, post: Post) {
        val id = post.id.toString()
        val restore = id in hidden(host, post.tag)
        fun change() {
            runCatching {
                if (!current(a, v, post)) return
                val before = hidden(host, post.tag)
                if ((id in before) != restore) return
                save(host, post.tag, if (restore) before - id else before + id, policy)
                toast(a, if (restore) "已恢复此条朋友圈" else "已在本机时间线隐藏，重新长按可恢复")
            }.onFailure { toast(a, "修改失败，请重试") }
        }
        if (!restore && policy.options().snsSkipPrompt) return change()
        AlertDialog.Builder(a)
            .setTitle(if (restore) "恢复此条朋友圈？" else "隐藏此条朋友圈？")
            .setMessage(if (restore) "此条动态将重新显示在本机朋友圈时间线中。"
                else "仅在本机朋友圈时间线隐藏，不会删除动态，也不影响其他人查看。")
            .setNegativeButton("取消", null)
            .setPositiveButton(if (restore) "恢复" else "隐藏") { _, _ ->
                if (restore) CloseFriendGate.verify(a, post.tag) { change() } else change()
            }.show()
    }

    companion object {
        @Volatile private var livePolicy: CloseFriendPolicy? = null

        // Matches CloseFriendRuntime.accountTag; never save the raw author or post contents.
        private fun ownerTag(user: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(user.toByteArray(Charsets.UTF_8))
            val digits = "0123456789abcdef"
            return buildString(64) {
                for (byte in bytes) {
                    append(digits[(byte.toInt() ushr 4) and 15]); append(digits[byte.toInt() and 15])
                }
            }
        }

        private fun usable(a: Activity) = !a.isFinishing && !a.isDestroyed
        private fun toast(a: Activity, message: String) = Toast.makeText(a, message, Toast.LENGTH_SHORT).show()
        private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
            "blackearstud.close_friend.own_posts.v1", Context.MODE_PRIVATE)
        private fun hidden(context: Context, tag: String): Set<String> = prefs(context).getStringSet(tag, null).orEmpty()

        // Only called by UI callbacks. Never mutate the set returned by SharedPreferences.
        private fun save(context: Context, tag: String, ids: Set<String>, policy: CloseFriendPolicy) {
            val edit = prefs(context).edit()
            if (ids.isEmpty()) edit.remove(tag) else edit.putStringSet(tag, ids)
            edit.apply()
            policy.changed()
        }

        /** Membership only; the caller checks the switch and temporary reveal state. */
        fun isHidden(context: Context, tag: String, postId: Long): Boolean = postId != 0L && tag.length == 64 &&
            runCatching { postId.toString() in hidden(context, tag) }.getOrDefault(false)

        fun clearHidden(activity: Activity, tag: String) {
            val policy = livePolicy ?: return
            if (!usable(activity) || policy.account() != tag) return
            val snapshot = runCatching { hidden(activity, tag) }.getOrNull() ?: return toast(activity, "读取失败，请重试")
            if (snapshot.isEmpty()) return toast(activity, "当前账号没有隐藏的个人动态")
            AlertDialog.Builder(activity).setTitle("恢复全部个人动态？")
                .setMessage("将恢复当前账号在本机隐藏的 ${snapshot.size} 条朋友圈，不影响其他账号。")
                .setNegativeButton("取消", null).setPositiveButton("全部恢复") { _, _ ->
                    CloseFriendGate.verify(activity, tag) {
                        runCatching {
                            if (!usable(activity) || policy.account() != tag) return@runCatching
                            if (hidden(activity, tag) != snapshot) return@runCatching toast(activity, "记录已变更，请重新确认")
                            save(activity, tag, emptySet(), policy)
                            toast(activity, "已恢复当前账号隐藏的个人动态")
                        }.onFailure { toast(activity, "恢复失败，请重试") }
                    }
                }.show()
        }
    }
}
