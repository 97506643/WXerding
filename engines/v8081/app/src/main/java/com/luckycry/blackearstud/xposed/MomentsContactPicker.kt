package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.widget.ImageView
import com.luckycry.blackearstud.ui.MomentsContactSelectionDialog
import java.lang.reflect.Modifier
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.luckycry.blackearstud.core.MomentsFakeLikeRules
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded local contact reads; avatars delegate to WeChat's own cache/loading policy, not module HTTP. */
internal object MomentsContactPicker {
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { r -> Thread(r, "BlackEarStud-contact-picker").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    fun show(activity: Activity, loader: ClassLoader, initial: Set<String>, includeNonFriends: Boolean = false,
             onSelected: (Set<String>) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val capturedAccount = account(loader)?.takeIf(MomentsFakeLikeRules::id) ?: return
        fun sameAccount() = account(loader) == capturedAccount
        val owner = WeakReference(activity)
        Toast.makeText(activity, "正在读取本机联系人…", Toast.LENGTH_SHORT).show()
        try { worker.execute {
            if (!sameAccount()) return@execute
            val result = runCatching { load(loader, includeNonFriends) }
            if (!sameAccount()) return@execute
            main.post {
                if (!sameAccount()) return@post
                val current = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@post
                val candidates = result.getOrNull()
                if (candidates == null) {
                    Toast.makeText(current, "读取本机联系人失败，请稍后重试", Toast.LENGTH_SHORT).show(); return@post
                }
                // Official 8.0.80 u.a(ImageView,String) delegates to b(...,0.1f,false).
                // Keep its confirmed boolean contract; only request circular radius for this row.
                val avatar = runCatching {
                    loader.loadClass("com.tencent.mm.pluginsdk.ui.u").getDeclaredMethod("b", ImageView::class.java,
                        String::class.java, Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply {
                        check(Modifier.isStatic(modifiers) && returnType == Void.TYPE); isAccessible = true
                    }
                }.getOrNull()
                try { MomentsContactSelectionDialog.show(current, candidates, initial,
                    bindAvatar = { view, contact ->
                        if (sameAccount()) avatar?.invoke(null, view, contact.id, .5f, false)
                    },
                    isCurrent = ::sameAccount,
                    onSelected = { selected ->
                        if (sameAccount() && !current.isFinishing && !current.isDestroyed && selected.size <= 500) onSelected(selected)
                    }) } catch (_: RuntimeException) {
                    Toast.makeText(current, "联系人选择页面暂时无法打开", Toast.LENGTH_SHORT).show()
                }
            }
        } } catch (_: RuntimeException) { Toast.makeText(activity, "联系人读取任务繁忙，请稍后重试", Toast.LENGTH_SHORT).show() }
    }

    /** Call on IO. Ordinary friend flags match native k4.K(); extra rows are local cached people, not a promised full group roster. */
    fun load(loader: ClassLoader, includeNonFriends: Boolean = false): List<MomentsFakeLikeRules.Like> {
        val storageType = loader.loadClass("com.tencent.mm.storage.l4")
        val service = loader.loadClass("jr0.i1").getDeclaredMethod("v", Class::class.java)
            .invoke(null, loader.loadClass("gt3.c4"))
        val store = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("Sj").invoke(service)
        check(storageType.isInstance(store))
        val db = storageType.getDeclaredField("d").apply { check(type.name == "el5.k0"); isAccessible = true }.get(store)
        val query = loader.loadClass("el5.k0").getMethod("C", String::class.java, Array<String>::class.java)
        check(Cursor::class.java.isAssignableFrom(query.returnType))
        // All identifiers/columns are closed literals, verified in native k4.r/K/f0 bytecode.
        val sql = "SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername FROM rcontact " +
            "WHERE verifyFlag=0 AND (type & 8)=0 AND (type & 32)=0 " +
            (if (includeNonFriends) "" else "AND (type & 1)!=0 AND encryptUsername!='' ") +
            "AND username NOT LIKE '%@chatroom' AND username NOT LIKE '%@im.chatroom' " +
            "ORDER BY username LIMIT 5000"
        val cursor = query.invoke(db, sql, null) as? Cursor ?: return emptyList()
        val result = ArrayList<MomentsFakeLikeRules.Like>()
        try {
            val user = cursor.getColumnIndexOrThrow("username"); val remark = cursor.getColumnIndexOrThrow("conRemark")
            val nick = cursor.getColumnIndexOrThrow("nickname"); val type = cursor.getColumnIndexOrThrow("type")
            val verify = cursor.getColumnIndexOrThrow("verifyFlag"); val encrypted = cursor.getColumnIndexOrThrow("encryptUsername")
            while (result.size < 5000 && cursor.moveToNext()) {
                val id = cursor.getString(user) ?: continue
                val flags = cursor.getInt(type)
                val friend = flags and 1 != 0 && !cursor.getString(encrypted).isNullOrEmpty()
                if (!MomentsFakeLikeRules.id(id) || id in RESERVED || cursor.getInt(verify) != 0 || flags and 40 != 0 || (!includeNonFriends && !friend)) continue
                val name = sequenceOf(cursor.getString(remark), cursor.getString(nick), id)
                    .first { !it.isNullOrBlank() }!!.take(128)
                result.add(MomentsFakeLikeRules.Like(id, name, friend))
            }
        } finally { cursor.close() }
        return result.distinctBy { it.id }
    }
    private fun account(loader: ClassLoader): String? = runCatching {
        val method = loader.loadClass("o61.z1").getDeclaredMethod("u")
        check(method.returnType == String::class.java && java.lang.reflect.Modifier.isStatic(method.modifiers))
        method.invoke(null) as? String
    }.getOrNull()
    private val RESERVED = setOf("filehelper", "fmessage", "tmessage", "qqmail", "weixin", "floatbottle", "medianote", "newsapp", "masssend", "feedsapp", "blogapp")
}
