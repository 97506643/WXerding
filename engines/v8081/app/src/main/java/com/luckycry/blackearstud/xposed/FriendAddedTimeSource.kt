package com.luckycry.blackearstud.xposed

import android.os.Looper
import java.lang.reflect.Modifier

/**
 * Same native contact-time query used by the inspected FreeMoe feature on 8.0.80.
 * Native c(String) reads rcontact.createTime in seconds, matching username or
 * encryptUsername through WeChat's own query builder/current-account database.
 * This is not a separate historical ledger of first friendship or re-additions.
 */
internal class FriendAddedTimeSource(loader: ClassLoader) {
    private val type = loader.loadClass("bn5.d")
    private val construct = type.getConstructor(loader.loadClass("kotlin.jvm.internal.j"))
    private val readTime = type.getDeclaredMethod("c", String::class.java).apply {
        check(returnType == Long::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
    }

    /** IO thread only. No fallback, network, cached repository or native write. */
    fun read(user: String): Long? {
        if (Looper.myLooper() === Looper.getMainLooper() || user.isBlank() || user.length > 256 ||
            user.any { it.code < 0x21 || it.code > 0x7e }) return null
        // Constructor only initializes the helper; the query resolves the current
        // account database on every call. Never load or execute third-party code.
        val helper = construct.newInstance(null)
        return readTime.invoke(helper, user) as? Long
    }
}
